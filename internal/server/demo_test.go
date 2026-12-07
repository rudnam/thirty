package server_test

import (
	"testing"
	"time"

	"github.com/rudnam/thirty/internal/config"
	"github.com/rudnam/thirty/internal/days"
)

func tokyo(t *testing.T) *time.Location {
	t.Helper()
	zone, err := time.LoadLocation("Asia/Tokyo")
	if err != nil {
		t.Fatal(err)
	}
	return zone
}

func withDemo(c *config.Config) {
	c.Demo = true
}

type meJSON struct {
	Email string `json:"email"`
	Demo  bool   `json:"demo"`
}

func startDemo(t *testing.T, c *client, lang string) meJSON {
	t.Helper()
	c.headers["Accept-Language"] = lang
	var me meJSON
	if code := c.do("POST", "/api/demo", map[string]string{"tz": "Asia/Tokyo"}, &me); code != 201 {
		t.Fatalf("POST /api/demo: %d", code)
	}
	if !me.Demo {
		t.Fatalf("not a demo: %+v", me)
	}
	return me
}

// daysOf lists the signed-in person's days.
func daysOf(t *testing.T, c *client) []days.Day {
	t.Helper()
	var page days.Page
	if code := c.do("GET", "/api/days", nil, &page); code != 200 {
		t.Fatalf("GET /api/days: %d", code)
	}
	return page.Days
}

// hasTarget reports whether one of list's days was for target.
func hasTarget(list []days.Day, target string) bool {
	for _, d := range list {
		if d.Target == target {
			return true
		}
	}
	return false
}

func TestDemoInJapanese(t *testing.T) {
	ts := newTestServer(t, withDemo)
	c := newClient(t, ts)
	var opts struct{ Demo bool }
	if c.do("GET", "/api/auth/options", nil, &opts); !opts.Demo {
		t.Fatal("options don't offer the demo")
	}
	startDemo(t, c, "ja")
	list := daysOf(t, c)
	if len(list) < 20 || !hasTarget(list, "スケッチ") {
		t.Errorf("days %+v", list)
	}
	// Dated in the visitor's time zone, up to yesterday there.
	yesterday := time.Now().In(tokyo(t)).AddDate(0, 0, -1).Format(time.DateOnly)
	for _, d := range list {
		if d.Date > yesterday || d.Status != "done" {
			t.Errorf("day %s (%s) is not done before today in Tokyo (%s)", d.Date, d.Status, yesterday)
		}
	}
}

func TestDemoInEnglish(t *testing.T) {
	ts := newTestServer(t, withDemo)
	c := newClient(t, ts)
	startDemo(t, c, "en-US,en;q=0.9")
	if list := daysOf(t, c); len(list) < 20 || !hasTarget(list, "Walk, no phone") {
		t.Errorf("days %+v", list)
	}
}

func TestDemoIsDeleted(t *testing.T) {
	ts, conn := newTestServerDB(t, withDemo)
	demos := func() (n int) {
		t.Helper()
		if err := conn.QueryRow(`SELECT count(*) FROM users WHERE demo_expires_at IS NOT NULL`).Scan(&n); err != nil {
			t.Fatal(err)
		}
		return n
	}

	// Ending a demo deletes it.
	c := newClient(t, ts)
	startDemo(t, c, "en")
	if c.do("POST", "/api/logout", nil, nil); demos() != 0 {
		t.Errorf("%d demos left after signing out", demos())
	}

	// One whose day is up goes when the next demo starts.
	startDemo(t, newClient(t, ts), "en")
	if _, err := conn.Exec(`UPDATE users SET demo_expires_at = now() - interval '1 minute'`); err != nil {
		t.Fatal(err)
	}
	startDemo(t, newClient(t, ts), "en")
	if n := demos(); n != 1 {
		t.Errorf("%d demos; the expired one should be gone", n)
	}
	var orphans int
	conn.QueryRow(`SELECT count(*) FROM days WHERE user_id NOT IN (SELECT id FROM users)`).Scan(&orphans)
	if orphans != 0 {
		t.Errorf("%d records outlived their demo", orphans)
	}
}

func TestDemoCanBeOff(t *testing.T) {
	ts := newTestServer(t) // Demo false
	c := newClient(t, ts)
	var opts struct{ Demo bool }
	if c.do("GET", "/api/auth/options", nil, &opts); opts.Demo {
		t.Error("options offer a demo that is off")
	}
	if code := c.do("POST", "/api/demo", map[string]string{}, nil); code != 404 {
		t.Errorf("POST /api/demo when off: %d, want 404", code)
	}
	// Nobody can sign up with a demo's made-up address.
	if code := c.do("POST", "/api/signup", map[string]string{"email": "demo-1@demo.invalid", "password": password}, nil); code != 400 {
		t.Errorf("sign-up as a demo address: %d, want 400", code)
	}
}
