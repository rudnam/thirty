// Command seed fills an account with sample data through the API, so a
// preview has something on its screens. preview.sh runs it against its fresh
// database:
//
//	go run ./e2e/seed -url http://server:8080 -email preview@example.com -password preview-password
//
// It goes through the API, as a user would, so it needs no access to the
// database and keeps working as the schema changes. It adds the demo's
// sample days (internal/demo): a month and a bit of someone's thread, with
// gaps, up to yesterday, and leaves today to choose.
package main

import (
	"bytes"
	"encoding/json"
	"flag"
	"fmt"
	"log"
	"net/http"
	"net/http/cookiejar"
	"time"

	"github.com/rudnam/thirty/internal/demo"
)

func main() {
	base := flag.String("url", "http://localhost:8080", "the app's address")
	email := flag.String("email", "preview@example.com", "account to fill")
	password := flag.String("password", "preview-password", "its password")
	lang := flag.String("lang", "en", "the sample's language: en or ja")
	tz := flag.String("tz", "Local", "the time zone whose today the days lead up to")
	flag.Parse()
	zone, err := time.LoadLocation(*tz)
	if err != nil {
		log.Fatal(err)
	}

	jar, _ := cookiejar.New(nil)
	c := &client{base: *base, http: &http.Client{Jar: jar, Timeout: 30 * time.Second}}
	c.must("POST", "/api/login", map[string]string{"email": *email, "password": *password})
	sample := demo.Days(*lang, time.Now(), zone)
	for _, d := range sample {
		c.must("PUT", "/api/days/"+d.Date, d)
	}
	fmt.Printf("Added %d sample days for %s\n", len(sample), *email)
}

type client struct {
	base string
	http *http.Client
}

// must sends body as JSON and stops the program on anything but a 2xx. The
// Origin header passes the app's cross-site check, as a browser's would.
func (c *client) must(method, path string, body any) {
	b, err := json.Marshal(body)
	if err != nil {
		log.Fatal(err)
	}
	req, err := http.NewRequest(method, c.base+path, bytes.NewReader(b))
	if err != nil {
		log.Fatal(err)
	}
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("Origin", c.base)
	res, err := c.http.Do(req)
	if err != nil {
		log.Fatal(err)
	}
	defer res.Body.Close()
	if res.StatusCode/100 != 2 {
		var e struct{ Error string }
		_ = json.NewDecoder(res.Body).Decode(&e)
		log.Fatalf("%s %s: %s %s", method, path, res.Status, e.Error)
	}
}
