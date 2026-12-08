package calendar

import (
	"bytes"
	"context"
	"database/sql"
	"errors"
	"fmt"
	"io"
	"log/slog"
	"net"
	"net/http"
	"net/url"
	"regexp"
	"strings"
	"sync"
	"time"

	"github.com/rudnam/thirty/internal/account"
	"github.com/rudnam/thirty/internal/days"
	"github.com/rudnam/thirty/internal/db"
	"github.com/rudnam/thirty/internal/httpx"
)

const (
	maxFeedURLBytes = 2048
	maxICSBytes     = 5 << 20 // 5 MiB
	cacheTTL        = 5 * time.Minute
	fetchTimeout    = 10 * time.Second
	maxFreeSlots    = 6
)

var hhmmPattern = regexp.MustCompile(`^([01][0-9]|2[0-3]):[0-5][0-9]$`)

// Feed is the stored calendar feed metadata for a user.
type Feed struct {
	URL  string
	Name string
}

// Config controls calendar fetching behavior.
type Config struct {
	// AllowPrivateURLs allows fetching from loopback/private IPs; used only in tests.
	AllowPrivateURLs bool
}

// ---------- Store: all of this feature's SQL ----------

// Store scopes every query by user ID.
type Store struct{ db *sql.DB }

func NewStore(conn *sql.DB) *Store { return &Store{db: conn} }

// Get returns the user's connected calendar feed, or db.ErrNotFound.
func (s *Store) Get(ctx context.Context, userID int64) (Feed, error) {
	var f Feed
	err := s.db.QueryRowContext(ctx,
		`SELECT url, name FROM calendar_feeds WHERE user_id = $1`, userID).
		Scan(&f.URL, &f.Name)
	if errors.Is(err, sql.ErrNoRows) {
		return Feed{}, db.ErrNotFound
	}
	return f, err
}

// Upsert saves or replaces the user's connected calendar feed.
func (s *Store) Upsert(ctx context.Context, userID int64, feedURL, name string) error {
	_, err := s.db.ExecContext(ctx, `
		INSERT INTO calendar_feeds (user_id, url, name)
		VALUES ($1, $2, $3)
		ON CONFLICT (user_id) DO UPDATE SET
			url = EXCLUDED.url,
			name = EXCLUDED.name,
			updated_at = now()`,
		userID, feedURL, name)
	return err
}

// Delete removes the user's connected calendar feed (idempotent).
func (s *Store) Delete(ctx context.Context, userID int64) error {
	_, err := s.db.ExecContext(ctx, `DELETE FROM calendar_feeds WHERE user_id = $1`, userID)
	return err
}

// ---------- Cache & HTTP ----------

type cachedFeed struct {
	body      []byte
	fetchedAt time.Time
}

type Handler struct {
	store  *Store
	cfg    Config
	client *http.Client
	mu     sync.Mutex
	cache  map[int64]cachedFeed
}

func NewHandler(store *Store, cfg Config) *Handler {
	h := &Handler{
		store: store,
		cfg:   cfg,
		cache: make(map[int64]cachedFeed),
	}
	dialer := &net.Dialer{Timeout: 5 * time.Second}
	transport := &http.Transport{
		DialContext: func(ctx context.Context, network, addr string) (net.Conn, error) {
			if cfg.AllowPrivateURLs {
				return dialer.DialContext(ctx, network, addr)
			}
			host, port, err := net.SplitHostPort(addr)
			if err != nil {
				return nil, err
			}
			ips, err := net.DefaultResolver.LookupIPAddr(ctx, host)
			if err != nil {
				return nil, err
			}
			for _, ip := range ips {
				if isBlockedIP(ip.IP) {
					return nil, fmt.Errorf("blocked calendar host IP")
				}
			}
			for _, ip := range ips {
				conn, err := dialer.DialContext(ctx, network, net.JoinHostPort(ip.IP.String(), port))
				if err == nil {
					return conn, nil
				}
			}
			return nil, fmt.Errorf("could not connect to %s", host)
		},
	}
	h.client = &http.Client{
		Timeout:   fetchTimeout,
		Transport: transport,
		CheckRedirect: func(req *http.Request, via []*http.Request) error {
			if len(via) >= 5 {
				return errors.New("too many redirects")
			}
			if req.URL.Scheme != "http" && req.URL.Scheme != "https" {
				return errors.New("unsupported redirect scheme")
			}
			return nil
		},
	}
	return h
}

func isBlockedIP(ip net.IP) bool {
	return ip == nil ||
		ip.IsLoopback() ||
		ip.IsPrivate() ||
		ip.IsLinkLocalUnicast() ||
		ip.IsLinkLocalMulticast() ||
		ip.IsMulticast() ||
		ip.IsUnspecified()
}

// Register adds the calendar routes; requireUser guards them all.
func (h *Handler) Register(mux *http.ServeMux, requireUser func(http.Handler) http.Handler) {
	mux.Handle("GET /api/calendar", requireUser(httpx.HandlerFunc(h.get)))
	mux.Handle("PUT /api/calendar", requireUser(httpx.HandlerFunc(h.put)))
	mux.Handle("DELETE /api/calendar", requireUser(httpx.HandlerFunc(h.del)))
	mux.Handle("GET /api/calendar/free", requireUser(httpx.HandlerFunc(h.free)))
}

type statusResponse struct {
	Connected bool   `json:"connected"`
	Name      string `json:"name,omitempty"`
	Host      string `json:"host,omitempty"`
}

func (h *Handler) get(w http.ResponseWriter, r *http.Request) error {
	u := account.UserFrom(r)
	if u.Demo {
		httpx.WriteJSON(w, http.StatusOK, statusResponse{Connected: false})
		return nil
	}
	feed, err := h.store.Get(r.Context(), u.ID)
	if errors.Is(err, db.ErrNotFound) {
		httpx.WriteJSON(w, http.StatusOK, statusResponse{Connected: false})
		return nil
	}
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, statusResponse{
		Connected: true,
		Name:      feed.Name,
		Host:      hostOf(feed.URL),
	})
	return nil
}

func (h *Handler) put(w http.ResponseWriter, r *http.Request) error {
	if err := account.NotInDemo(r); err != nil {
		return err
	}
	var in struct {
		URL string `json:"url"`
	}
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	normURL, host, err := normalizeURL(in.URL)
	if err != nil {
		return httpx.Errorf(http.StatusBadRequest, "enter a valid calendar link (.ics)")
	}
	raw, err := h.fetchICS(r.Context(), normURL)
	if err != nil {
		return httpx.Errorf(http.StatusBadRequest, "couldn't load that calendar link")
	}
	cal, err := ParseICS(bytes.NewReader(raw), time.UTC)
	if err != nil {
		return httpx.Errorf(http.StatusBadRequest, "that link doesn't look like a calendar (.ics)")
	}
	name := strings.TrimSpace(cal.Name)
	if name == "" {
		name = host
	}
	u := account.UserFrom(r)
	if err := h.store.Upsert(r.Context(), u.ID, normURL, name); err != nil {
		return err
	}
	h.setCache(u.ID, raw)
	httpx.WriteJSON(w, http.StatusOK, statusResponse{
		Connected: true,
		Name:      name,
		Host:      host,
	})
	return nil
}

func (h *Handler) del(w http.ResponseWriter, r *http.Request) error {
	if err := account.NotInDemo(r); err != nil {
		return err
	}
	u := account.UserFrom(r)
	if err := h.store.Delete(r.Context(), u.ID); err != nil {
		return err
	}
	h.clearCache(u.ID)
	w.WriteHeader(http.StatusNoContent)
	return nil
}

type freeResponse struct {
	Connected   bool       `json:"connected"`
	Busy        []Interval `json:"busy"`
	Free        []Interval `json:"free"`
	Unavailable bool       `json:"unavailable,omitempty"`
}

func (h *Handler) free(w http.ResponseWriter, r *http.Request) error {
	q := r.URL.Query()
	dateStr := q.Get("date")
	if !days.IsDate(dateStr) {
		return httpx.Errorf(http.StatusBadRequest, "the date must be YYYY-MM-DD")
	}
	tzName := q.Get("tz")
	if tzName == "" {
		tzName = "UTC"
	}
	loc, err := time.LoadLocation(tzName)
	if err != nil {
		return httpx.Errorf(http.StatusBadRequest, "invalid time zone")
	}
	fromStr := q.Get("from")
	if fromStr == "" {
		fromStr = "07:00"
	}
	if !hhmmPattern.MatchString(fromStr) {
		return httpx.Errorf(http.StatusBadRequest, "from must be a time like 07:30")
	}

	u := account.UserFrom(r)
	if u.Demo {
		httpx.WriteJSON(w, http.StatusOK, freeResponse{Connected: false, Busy: []Interval{}, Free: []Interval{}})
		return nil
	}
	feed, err := h.store.Get(r.Context(), u.ID)
	if errors.Is(err, db.ErrNotFound) {
		httpx.WriteJSON(w, http.StatusOK, freeResponse{Connected: false, Busy: []Interval{}, Free: []Interval{}})
		return nil
	}
	if err != nil {
		return err
	}

	raw, ok := h.getCache(u.ID)
	if !ok {
		raw, err = h.fetchICS(r.Context(), feed.URL)
		if err != nil {
			slog.WarnContext(r.Context(), "calendar fetch failed", "err", err)
			httpx.WriteJSON(w, http.StatusOK, freeResponse{
				Connected:   true,
				Busy:        []Interval{},
				Free:        []Interval{},
				Unavailable: true,
			})
			return nil
		}
		h.setCache(u.ID, raw)
	}

	cal, err := ParseICS(bytes.NewReader(raw), loc)
	if err != nil {
		slog.WarnContext(r.Context(), "calendar parse failed", "err", err)
		httpx.WriteJSON(w, http.StatusOK, freeResponse{
			Connected:   true,
			Busy:        []Interval{},
			Free:        []Interval{},
			Unavailable: true,
		})
		return nil
	}

	dayDate, _ := time.ParseInLocation(time.DateOnly, dateStr, loc)
	dayStart := dayDate
	dayEnd := dayDate.Add(24 * time.Hour)
	busyTimes := BusyBlocks(cal.Events, dayStart, dayEnd)

	busyOut := make([]Interval, 0, len(busyTimes))
	for _, b := range busyTimes {
		busyOut = append(busyOut, Interval{
			Start: formatHHMM(b[0].In(loc), dayStart),
			End:   formatHHMM(b[1].In(loc), dayStart),
		})
	}

	fromParsed, _ := time.ParseInLocation("15:04", fromStr, loc)
	fromTime := time.Date(dayStart.Year(), dayStart.Month(), dayStart.Day(), fromParsed.Hour(), fromParsed.Minute(), 0, 0, loc)
	// Round up to next 15-minute mark.
	if rem := fromTime.Minute() % 15; rem != 0 {
		fromTime = fromTime.Add(time.Duration(15-rem) * time.Minute)
	}
	minStart := time.Date(dayStart.Year(), dayStart.Month(), dayStart.Day(), 7, 0, 0, 0, loc)
	winEnd := time.Date(dayStart.Year(), dayStart.Month(), dayStart.Day(), 22, 30, 0, 0, loc)
	if fromTime.Before(minStart) {
		fromTime = minStart
	}
	if fromTime.After(winEnd) {
		fromTime = winEnd
	}

	freeOut := FreeSlots(busyTimes, fromTime, winEnd, 30*time.Minute)
	if len(freeOut) > maxFreeSlots {
		freeOut = freeOut[:maxFreeSlots]
	}

	httpx.WriteJSON(w, http.StatusOK, freeResponse{
		Connected: true,
		Busy:      busyOut,
		Free:      freeOut,
	})
	return nil
}

func (h *Handler) fetchICS(ctx context.Context, rawURL string) ([]byte, error) {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, rawURL, nil)
	if err != nil {
		return nil, err
	}
	req.Header.Set("Accept", "text/calendar, */*;q=0.8")
	resp, err := h.client.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return nil, fmt.Errorf("status %d", resp.StatusCode)
	}
	return io.ReadAll(io.LimitReader(resp.Body, maxICSBytes))
}

func (h *Handler) getCache(userID int64) ([]byte, bool) {
	h.mu.Lock()
	defer h.mu.Unlock()
	c, ok := h.cache[userID]
	if !ok || time.Since(c.fetchedAt) > cacheTTL {
		return nil, false
	}
	return c.body, true
}

func (h *Handler) setCache(userID int64, body []byte) {
	h.mu.Lock()
	defer h.mu.Unlock()
	h.cache[userID] = cachedFeed{body: body, fetchedAt: time.Now()}
}

func (h *Handler) clearCache(userID int64) {
	h.mu.Lock()
	defer h.mu.Unlock()
	delete(h.cache, userID)
}

func normalizeURL(raw string) (string, string, error) {
	s := strings.TrimSpace(raw)
	if s == "" || len(s) > maxFeedURLBytes {
		return "", "", errors.New("invalid url length")
	}
	lower := strings.ToLower(s)
	switch {
	case strings.HasPrefix(lower, "webcals://"):
		s = "https://" + s[len("webcals://"):]
	case strings.HasPrefix(lower, "webcal://"):
		s = "https://" + s[len("webcal://"):]
	}
	u, err := url.Parse(s)
	if err != nil {
		return "", "", err
	}
	if u.Scheme != "http" && u.Scheme != "https" {
		return "", "", errors.New("unsupported scheme")
	}
	if u.Host == "" {
		return "", "", errors.New("missing host")
	}
	return u.String(), u.Hostname(), nil
}

func hostOf(rawURL string) string {
	u, err := url.Parse(rawURL)
	if err != nil {
		return ""
	}
	return u.Hostname()
}
