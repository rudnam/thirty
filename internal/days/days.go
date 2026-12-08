// Package days keeps each user's days: the one thing they chose to do on
// purpose, optionally when, and how their half hour went. Every client
// (web, Android) keeps its own copy, works offline, and sends whole days
// back; the edit with the newest updated_at wins.
package days

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"net/http"
	"regexp"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/rudnam/thirty/internal/account"
	"github.com/rudnam/thirty/internal/db"
	"github.com/rudnam/thirty/internal/httpx"
)

const (
	MaxTargetLen = 140
	MaxLineLen   = 280
	// SessionDuration is the thirty-minute floor for a session.
	SessionDuration = 30 * time.Minute
	// MaxElapsed bounds elapsed_ms: a session can run past 30 minutes, not
	// past a day.
	MaxElapsed = 24 * time.Hour

	maxTargetLen = MaxTargetLen
	maxLineLen   = MaxLineLen
	maxElapsed   = MaxElapsed
)

// Statuses a day can be in. "rolled" means it was moved to the next day.
var statuses = map[string]bool{
	"set": true, "running": true, "paused": true, "timeup": true, "done": true, "rolled": true,
}

// at is when the user means to do it: empty, a named moment, or a time.
var atPattern = regexp.MustCompile(`^(|before_work|lunch|after_work|before_bed|([01][0-9]|2[0-3]):[0-5][0-9])$`)

// Day is one user's day. Date and RolledFrom are local calendar dates
// (YYYY-MM-DD) on the user's phone.
type Day struct {
	Date         string     `json:"date"`
	Target       string     `json:"target"`
	At           string     `json:"at"`
	Status       string     `json:"status"`
	ElapsedMs    int64      `json:"elapsed_ms"`
	RunStartedAt *time.Time `json:"run_started_at"`
	RolledFrom   *string    `json:"rolled_from"`
	CompletedAt  *time.Time `json:"completed_at"`
	Line         string     `json:"line"`
	UpdatedAt    time.Time  `json:"updated_at"`
}

// Page is a sync answer: the days changed after the cursor the client sent,
// and the cursor to send next time.
type Page struct {
	Days   []Day `json:"days"`
	Cursor int64 `json:"cursor"`
}

// ---------- Store: all of this feature's SQL ----------

// Store scopes every query by user ID.
type Store struct{ db *sql.DB }

func NewStore(conn *sql.DB) *Store { return &Store{db: conn} }

const columns = `to_char(date, 'YYYY-MM-DD'), target, at, status, elapsed_ms, run_started_at,
	to_char(rolled_from, 'YYYY-MM-DD'), completed_at, line, updated_at, seq`

func scan(row interface{ Scan(...any) error }) (Day, int64, error) {
	var d Day
	var rolled sql.NullString
	var seq int64
	err := row.Scan(&d.Date, &d.Target, &d.At, &d.Status, &d.ElapsedMs, &d.RunStartedAt,
		&rolled, &d.CompletedAt, &d.Line, &d.UpdatedAt, &seq)
	if rolled.Valid {
		d.RolledFrom = &rolled.String
	}
	return d, seq, err
}

// Get returns the user's day for date, or db.ErrNotFound if none exists.
func (s *Store) Get(ctx context.Context, userID int64, date string) (Day, error) {
	d, _, err := scan(s.db.QueryRowContext(ctx,
		`SELECT `+columns+` FROM days WHERE user_id = $1 AND date = $2`, userID, date))
	if errors.Is(err, sql.ErrNoRows) {
		return Day{}, db.ErrNotFound
	}
	return d, err
}

// List returns the user's days matching optional from/to date bounds (YYYY-MM-DD),
// newest date first, optionally capped at limit.
func (s *Store) List(ctx context.Context, userID int64, from, to string, limit int) ([]Day, error) {
	query := `SELECT ` + columns + ` FROM days WHERE user_id = $1`
	args := []any{userID}
	if from != "" {
		args = append(args, from)
		query += fmt.Sprintf(` AND date >= $%d`, len(args))
	}
	if to != "" {
		args = append(args, to)
		query += fmt.Sprintf(` AND date <= $%d`, len(args))
	}
	query += ` ORDER BY date DESC`
	if limit > 0 {
		args = append(args, limit)
		query += fmt.Sprintf(` LIMIT $%d`, len(args))
	}
	rows, err := s.db.QueryContext(ctx, query, args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []Day{}
	for rows.Next() {
		d, _, err := scan(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, d)
	}
	return out, rows.Err()
}

// Since returns the user's days changed after cursor (0 for all), oldest
// change first, and the cursor for the next call.
func (s *Store) Since(ctx context.Context, userID, cursor int64) (Page, error) {
	rows, err := s.db.QueryContext(ctx,
		`SELECT `+columns+` FROM days WHERE user_id = $1 AND seq > $2 ORDER BY seq`, userID, cursor)
	if err != nil {
		return Page{}, err
	}
	defer rows.Close()
	page := Page{Days: []Day{}, Cursor: cursor}
	for rows.Next() {
		d, seq, err := scan(rows)
		if err != nil {
			return Page{}, err
		}
		page.Days = append(page.Days, d)
		page.Cursor = seq
	}
	return page, rows.Err()
}

// Put stores d unless the stored day was edited later, and returns the day
// as stored, which is the one the client should keep.
func (s *Store) Put(ctx context.Context, userID int64, d Day) (Day, error) {
	stored, _, err := scan(s.db.QueryRowContext(ctx, `
		INSERT INTO days (user_id, date, target, at, status, elapsed_ms, run_started_at,
		                  rolled_from, completed_at, line, updated_at)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11)
		ON CONFLICT (user_id, date) DO UPDATE SET
			target = EXCLUDED.target, at = EXCLUDED.at, status = EXCLUDED.status,
			elapsed_ms = EXCLUDED.elapsed_ms, run_started_at = EXCLUDED.run_started_at,
			rolled_from = EXCLUDED.rolled_from, completed_at = EXCLUDED.completed_at,
			line = EXCLUDED.line, updated_at = EXCLUDED.updated_at, seq = nextval('days_seq')
		WHERE days.updated_at < EXCLUDED.updated_at
		RETURNING `+columns,
		userID, d.Date, d.Target, d.At, d.Status, d.ElapsedMs, d.RunStartedAt,
		d.RolledFrom, d.CompletedAt, d.Line, d.UpdatedAt))
	if errors.Is(err, sql.ErrNoRows) {
		// The stored day is as new or newer: keep it.
		stored, _, err = scan(s.db.QueryRowContext(ctx,
			`SELECT `+columns+` FROM days WHERE user_id = $1 AND date = $2`, userID, d.Date))
	}
	return stored, err
}

// ---------- HTTP ----------

type Handler struct{ store *Store }

func NewHandler(st *Store) *Handler { return &Handler{store: st} }

// Register adds the routes; requireUser guards them all.
func (h *Handler) Register(mux *http.ServeMux, requireUser func(http.Handler) http.Handler) {
	mux.Handle("GET /api/days", requireUser(httpx.HandlerFunc(h.list)))
	mux.Handle("PUT /api/days/{date}", requireUser(httpx.HandlerFunc(h.put)))
}

func (h *Handler) list(w http.ResponseWriter, r *http.Request) error {
	var cursor int64
	if s := r.URL.Query().Get("since"); s != "" {
		c, err := strconv.ParseInt(s, 10, 64)
		if err != nil || c < 0 {
			return httpx.Errorf(http.StatusBadRequest, "since must be a cursor from an earlier answer")
		}
		cursor = c
	}
	page, err := h.store.Since(r.Context(), account.UserFrom(r).ID, cursor)
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, page)
	return nil
}

func (h *Handler) put(w http.ResponseWriter, r *http.Request) error {
	var d Day
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &d); err != nil {
		return err
	}
	d.Date = r.PathValue("date")
	if err := clean(&d); err != nil {
		return err
	}
	stored, err := h.store.Put(r.Context(), account.UserFrom(r).ID, d)
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, stored)
	return nil
}

// clean trims d's text and checks every field, so the store only ever
// holds days every client can read.
func clean(d *Day) error {
	if !isDate(d.Date) {
		return httpx.Errorf(http.StatusBadRequest, "the date must be YYYY-MM-DD")
	}
	d.Target = strings.TrimSpace(d.Target)
	if d.Target == "" || utf8.RuneCountInString(d.Target) > maxTargetLen {
		return httpx.Errorf(http.StatusBadRequest, "what you'll do must be 1 to %d characters", maxTargetLen)
	}
	if !atPattern.MatchString(d.At) {
		return httpx.Errorf(http.StatusBadRequest, "when must be a moment of the day or a time like 07:30")
	}
	if !statuses[d.Status] {
		return httpx.Errorf(http.StatusBadRequest, "unknown status")
	}
	if d.ElapsedMs < 0 || d.ElapsedMs > maxElapsed.Milliseconds() {
		return httpx.Errorf(http.StatusBadRequest, "elapsed_ms is out of range")
	}
	if (d.Status == "running") != (d.RunStartedAt != nil) {
		return httpx.Errorf(http.StatusBadRequest, "run_started_at is set exactly while running")
	}
	if d.RolledFrom != nil && (!isDate(*d.RolledFrom) || *d.RolledFrom >= d.Date) {
		return httpx.Errorf(http.StatusBadRequest, "rolled_from must be an earlier date")
	}
	d.Line = strings.TrimSpace(d.Line)
	if utf8.RuneCountInString(d.Line) > maxLineLen {
		return httpx.Errorf(http.StatusBadRequest, "the line must be at most %d characters", maxLineLen)
	}
	if d.UpdatedAt.IsZero() {
		return httpx.Errorf(http.StatusBadRequest, "updated_at is required")
	}
	return nil
}

// IsDate reports whether s is a valid YYYY-MM-DD calendar date.
func IsDate(s string) bool { return isDate(s) }

// ValidAt reports whether s is a valid "at" value ('', a named moment, or HH:MM).
func ValidAt(s string) bool { return atPattern.MatchString(s) }

func isDate(s string) bool {
	_, err := time.Parse(time.DateOnly, s)
	return err == nil
}
