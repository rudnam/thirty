package server_test

import (
	"fmt"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync/atomic"
	"testing"

	"github.com/rudnam/thirty/internal/config"
)

func TestCalendarFlowAndIsolation(t *testing.T) {
	var feedBody atomic.Value
	feedBody.Store(strings.Join([]string{
		"BEGIN:VCALENDAR",
		"VERSION:2.0",
		"X-WR-CALNAME:My Work",
		"BEGIN:VEVENT",
		"UID:ev-1",
		"DTSTART:20261206T090000Z",
		"DTEND:20261206T100000Z",
		"END:VEVENT",
		"BEGIN:VEVENT",
		"UID:ev-2",
		"DTSTART:20261206T120000Z",
		"DTEND:20261206T130000Z",
		"END:VEVENT",
		"END:VCALENDAR",
	}, "\r\n"))

	feedServer := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "text/calendar")
		fmt.Fprint(w, feedBody.Load().(string))
	}))
	defer feedServer.Close()

	ts := newTestServer(t, func(c *config.Config) {
		c.AllowPrivateCalendarURLs = true
		c.Demo = true
	})
	a := newClient(t, ts)
	a.signup("cal-a@example.com")
	b := newClient(t, ts)
	b.signup("cal-b@example.com")

	// Unconnected initially
	var status struct {
		Connected bool   `json:"connected"`
		Name      string `json:"name"`
		Host      string `json:"host"`
	}
	if code := a.do("GET", "/api/calendar", nil, &status); code != 200 || status.Connected {
		t.Fatalf("GET /api/calendar = %d, %+v", code, status)
	}

	var freeResp struct {
		Connected   bool `json:"connected"`
		Unavailable bool `json:"unavailable"`
		Busy        []struct {
			Start string `json:"start"`
			End   string `json:"end"`
		} `json:"busy"`
		Free []struct {
			Start string `json:"start"`
			End   string `json:"end"`
		} `json:"free"`
	}
	if code := a.do("GET", "/api/calendar/free?date=2026-12-06&tz=UTC&from=08:00", nil, &freeResp); code != 200 || freeResp.Connected {
		t.Fatalf("GET /api/calendar/free = %d, %+v", code, freeResp)
	}

	// Connect valid feed
	if code := a.do("PUT", "/api/calendar", map[string]string{"url": feedServer.URL + "/secret.ics"}, &status); code != 200 {
		t.Fatalf("PUT /api/calendar = %d", code)
	}
	if !status.Connected || status.Name != "My Work" || status.Host != "127.0.0.1" {
		t.Fatalf("PUT status = %+v", status)
	}

	// GET /api/calendar returns metadata without leaking secret path
	if code := a.do("GET", "/api/calendar", nil, &status); code != 200 || !status.Connected || status.Name != "My Work" {
		t.Fatalf("GET after connect = %d, %+v", code, status)
	}

	// GET /api/calendar/free returns busy and free intervals
	if code := a.do("GET", "/api/calendar/free?date=2026-12-06&tz=UTC&from=08:05", nil, &freeResp); code != 200 {
		t.Fatalf("GET free = %d", code)
	}
	if !freeResp.Connected || freeResp.Unavailable {
		t.Fatalf("freeResp = %+v", freeResp)
	}
	if len(freeResp.Busy) != 2 || freeResp.Busy[0].Start != "09:00" || freeResp.Busy[1].Start != "12:00" {
		t.Fatalf("busy = %+v", freeResp.Busy)
	}
	// from=08:05 rounds up to 08:15; free slots: 08:15-09:00, 10:00-12:00, 13:00-22:30
	if len(freeResp.Free) != 3 || freeResp.Free[0].Start != "08:15" || freeResp.Free[0].End != "09:00" {
		t.Fatalf("free = %+v", freeResp.Free)
	}

	// User B is isolated
	if code := b.do("GET", "/api/calendar", nil, &status); code != 200 || status.Connected {
		t.Fatalf("user B saw calendar: %d, %+v", code, status)
	}

	// Demo account cannot connect or disconnect
	demo := newClient(t, ts)
	if code := demo.do("POST", "/api/demo", map[string]string{"tz": "UTC"}, nil); code != 201 {
		t.Fatalf("demo = %d", code)
	}
	if code := demo.do("PUT", "/api/calendar", map[string]string{"url": feedServer.URL}, nil); code != 403 {
		t.Fatalf("demo PUT = %d, want 403", code)
	}
	if code := demo.do("DELETE", "/api/calendar", nil, nil); code != 403 {
		t.Fatalf("demo DELETE = %d, want 403", code)
	}

	// Disconnect
	if code := a.do("DELETE", "/api/calendar", nil, nil); code != 204 {
		t.Fatalf("DELETE = %d", code)
	}
	if code := a.do("GET", "/api/calendar", nil, &status); code != 200 || status.Connected {
		t.Fatalf("GET after disconnect = %d, %+v", code, status)
	}
}

func TestCalendarValidationAndSSRF(t *testing.T) {
	nonICS := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		fmt.Fprint(w, "<html>not a calendar</html>")
	}))
	defer nonICS.Close()

	// With AllowPrivateCalendarURLs = false, loopback URLs must be rejected
	tsProd := newTestServer(t)
	cProd := newClient(t, tsProd)
	cProd.signup("ssrf@example.com")
	if code := cProd.do("PUT", "/api/calendar", map[string]string{"url": nonICS.URL}, nil); code != 400 {
		t.Fatalf("SSRF loopback PUT = %d, want 400", code)
	}

	// With AllowPrivateCalendarURLs = true, invalid scheme and non-ICS are rejected
	ts := newTestServer(t, func(c *config.Config) { c.AllowPrivateCalendarURLs = true })
	c := newClient(t, ts)
	c.signup("val@example.com")

	if code := c.do("PUT", "/api/calendar", map[string]string{"url": "ftp://example.com/a.ics"}, nil); code != 400 {
		t.Fatalf("ftp PUT = %d, want 400", code)
	}
	if code := c.do("PUT", "/api/calendar", map[string]string{"url": nonICS.URL}, nil); code != 400 {
		t.Fatalf("non-ICS PUT = %d, want 400", code)
	}
}
