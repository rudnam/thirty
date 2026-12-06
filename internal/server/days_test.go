package server_test

import (
	"fmt"
	"testing"
	"time"

	"github.com/rudnam/thirty/internal/days"
)

func day(target string, updated time.Time) map[string]any {
	return map[string]any{"target": target, "status": "set", "updated_at": updated}
}

func TestDaysSync(t *testing.T) {
	ts := newTestServer(t)
	alice, bob := newClient(t, ts), newClient(t, ts)
	alice.signup("alice@example.com")
	bob.signup("bob@example.com")
	t0 := time.Date(2026, 12, 6, 7, 0, 0, 0, time.UTC)

	var got days.Day
	if code := alice.do("PUT", "/api/days/2026-12-06", map[string]any{
		"target": "  Write the first page  ", "at": "before_work", "status": "set", "updated_at": t0,
	}, &got); code != 200 || got.Target != "Write the first page" || got.At != "before_work" || got.Date != "2026-12-06" {
		t.Fatalf("put: %d %+v", code, got)
	}

	var page days.Page
	if code := alice.do("GET", "/api/days", nil, &page); code != 200 || len(page.Days) != 1 || page.Cursor == 0 {
		t.Fatalf("list: %d %+v", code, page)
	}
	cursor := page.Cursor
	if bob.do("GET", "/api/days", nil, &page); len(page.Days) != 0 {
		t.Fatalf("bob sees alice's days: %+v", page)
	}

	// An older edit (a phone that was offline) loses, and gets the stored day back.
	alice.do("PUT", "/api/days/2026-12-06", day("Stale", t0.Add(-time.Minute)), &got)
	if got.Target != "Write the first page" {
		t.Errorf("older edit won: %+v", got)
	}
	// Nothing changed, so nothing is new since the cursor.
	alice.do("GET", fmt.Sprintf("/api/days?since=%d", cursor), nil, &page)
	if len(page.Days) != 0 || page.Cursor != cursor {
		t.Errorf("since after a losing edit: %+v", page)
	}

	// A newer edit wins and shows up after the cursor.
	done := t0.Add(40 * time.Minute)
	alice.do("PUT", "/api/days/2026-12-06", map[string]any{
		"target": "Write the first page", "status": "done", "elapsed_ms": 30 * 60_000,
		"completed_at": done, "line": "It came easier than I thought.", "updated_at": done,
	}, &got)
	if got.Status != "done" || got.Line != "It came easier than I thought." || got.At != "" {
		t.Errorf("newer edit: %+v", got)
	}
	alice.do("GET", fmt.Sprintf("/api/days?since=%d", cursor), nil, &page)
	if len(page.Days) != 1 || page.Days[0].Status != "done" || page.Cursor <= cursor {
		t.Errorf("since after a winning edit: %+v", page)
	}

	// Bob's day on the same date is his own.
	if code := bob.do("PUT", "/api/days/2026-12-06", day("Walk", t0), &got); code != 200 || got.Target != "Walk" {
		t.Errorf("bob's day: %d %+v", code, got)
	}
}

func TestDayValidation(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	now := time.Now()
	long := make([]rune, 141)
	for i := range long {
		long[i] = 'x'
	}
	for name, tc := range map[string]struct {
		path string
		body map[string]any
	}{
		"bad date":          {"/api/days/2026-13-01", day("x", now)},
		"empty target":      {"/api/days/2026-12-06", day("  ", now)},
		"long target":       {"/api/days/2026-12-06", day(string(long), now)},
		"bad at":            {"/api/days/2026-12-06", map[string]any{"target": "x", "status": "set", "at": "25:00", "updated_at": now}},
		"bad status":        {"/api/days/2026-12-06", map[string]any{"target": "x", "status": "skipped", "updated_at": now}},
		"running, no start": {"/api/days/2026-12-06", map[string]any{"target": "x", "status": "running", "updated_at": now}},
		"rolled forward":    {"/api/days/2026-12-06", map[string]any{"target": "x", "status": "set", "rolled_from": "2026-12-07", "updated_at": now}},
		"no updated_at":     {"/api/days/2026-12-06", map[string]any{"target": "x", "status": "set"}},
		"unknown field":     {"/api/days/2026-12-06", map[string]any{"target": "x", "status": "set", "updated_at": now, "mood": 3}},
	} {
		if code := c.do("PUT", tc.path, tc.body, nil); code != 400 {
			t.Errorf("%s: %d, want 400", name, code)
		}
	}
	if code := c.do("GET", "/api/days?since=abc", nil, nil); code != 400 {
		t.Errorf("bad cursor: %d, want 400", code)
	}
	if code := c.do("PUT", "/api/days/2026-12-06", map[string]any{
		"target": "x", "status": "running", "run_started_at": now, "at": "07:30", "updated_at": now,
	}, nil); code != 200 {
		t.Errorf("valid running day: %d", code)
	}
}

func TestDaysNeedSignIn(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	if code := c.do("GET", "/api/days", nil, nil); code != 401 {
		t.Errorf("GET: %d, want 401", code)
	}
	if code := c.do("PUT", "/api/days/2026-12-06", day("x", time.Now()), nil); code != 401 {
		t.Errorf("PUT: %d, want 401", code)
	}
}
