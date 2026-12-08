// Package calendar parses external iCalendar (.ics) feeds and computes
// free/busy intervals for a day.
package calendar

import (
	"bufio"
	"errors"
	"fmt"
	"io"
	"sort"
	"strconv"
	"strings"
	"time"
)

// Calendar holds the parsed name and events from an .ics feed.
type Calendar struct {
	Name   string
	Events []Event
}

// Event is one VEVENT from an .ics feed.
type Event struct {
	UID          string
	Start        time.Time
	End          time.Time
	AllDay       bool
	Transparent  bool
	Cancelled    bool
	RRule        string
	ExDates      []time.Time
	RecurrenceID *time.Time
}

// Interval is a formatted HH:MM time range on a single day.
type Interval struct {
	Start string `json:"start"`
	End   string `json:"end"`
}

var windowsZones = map[string]string{
	"UTC":                        "UTC",
	"GMT Standard Time":          "Europe/London",
	"Greenwich Standard Time":    "Atlantic/Reykjavik",
	"W. Europe Standard Time":    "Europe/Berlin",
	"Central Europe Standard Time": "Europe/Budapest",
	"Romance Standard Time":      "Europe/Paris",
	"Eastern Standard Time":      "America/New_York",
	"Central Standard Time":      "America/Chicago",
	"Mountain Standard Time":     "America/Denver",
	"Pacific Standard Time":      "America/Los_Angeles",
	"US Eastern Standard Time":   "America/Indianapolis",
	"US Mountain Standard Time":  "America/Phoenix",
	"Tokyo Standard Time":        "Asia/Tokyo",
	"Korea Standard Time":        "Asia/Seoul",
	"China Standard Time":        "Asia/Shanghai",
	"Singapore Standard Time":    "Asia/Singapore",
	"India Standard Time":        "Asia/Kolkata",
	"AUS Eastern Standard Time":  "Australia/Sydney",
}

// ParseICS reads an iCalendar stream and returns its name and events.
// Floating times (without Z or TZID) are interpreted in defaultLoc.
func ParseICS(r io.Reader, defaultLoc *time.Location) (Calendar, error) {
	if defaultLoc == nil {
		defaultLoc = time.UTC
	}
	lines, err := unfoldLines(r)
	if err != nil {
		return Calendar{}, err
	}

	var cal Calendar
	inCal := false
	inEvent := false
	depth := 0 // nested components inside VEVENT (e.g. VALARM)
	var ev Event
	var dur time.Duration
	var hasEnd, hasDur bool

	for _, line := range lines {
		name, params, val, ok := splitProp(line)
		if !ok {
			continue
		}
		if !inCal {
			if name == "BEGIN" && strings.EqualFold(val, "VCALENDAR") {
				inCal = true
			}
			continue
		}
		if name == "END" && strings.EqualFold(val, "VCALENDAR") && !inEvent {
			break
		}
		if !inEvent {
			switch {
			case name == "X-WR-CALNAME" && cal.Name == "":
				cal.Name = unescapeText(val)
			case name == "BEGIN" && strings.EqualFold(val, "VEVENT"):
				inEvent = true
				depth = 0
				ev = Event{}
				dur = 0
				hasEnd = false
				hasDur = false
			}
			continue
		}

		// Inside VEVENT
		if name == "BEGIN" {
			depth++
			continue
		}
		if name == "END" {
			if depth > 0 {
				depth--
				continue
			}
			if strings.EqualFold(val, "VEVENT") {
				if !hasEnd && hasDur && !ev.Start.IsZero() {
					ev.End = ev.Start.Add(dur)
				} else if !hasEnd && !ev.Start.IsZero() {
					if ev.AllDay {
						ev.End = ev.Start.Add(24 * time.Hour)
					} else {
						ev.End = ev.Start
					}
				}
				if !ev.Start.IsZero() {
					cal.Events = append(cal.Events, ev)
				}
				inEvent = false
			}
			continue
		}
		if depth > 0 {
			continue // ignore VALARM etc.
		}

		switch name {
		case "UID":
			ev.UID = val
		case "DTSTART":
			t, allDay, err := parseICSTime(val, params, defaultLoc)
			if err == nil {
				ev.Start = t
				ev.AllDay = allDay
			}
		case "DTEND":
			t, _, err := parseICSTime(val, params, defaultLoc)
			if err == nil {
				ev.End = t
				hasEnd = true
			}
		case "DURATION":
			if d, err := parseDuration(val); err == nil {
				dur = d
				hasDur = true
			}
		case "STATUS":
			ev.Cancelled = strings.EqualFold(strings.TrimSpace(val), "CANCELLED")
		case "TRANSP":
			ev.Transparent = strings.EqualFold(strings.TrimSpace(val), "TRANSPARENT")
		case "RRULE":
			ev.RRule = val
		case "EXDATE":
			for _, part := range strings.Split(val, ",") {
				if t, _, err := parseICSTime(part, params, defaultLoc); err == nil {
					ev.ExDates = append(ev.ExDates, t)
				}
			}
		case "RECURRENCE-ID":
			if t, _, err := parseICSTime(val, params, defaultLoc); err == nil {
				ev.RecurrenceID = &t
			}
		}
	}

	if !inCal {
		return Calendar{}, errors.New("not a VCALENDAR")
	}
	return cal, nil
}

func unfoldLines(r io.Reader) ([]string, error) {
	sc := bufio.NewScanner(r)
	sc.Buffer(make([]byte, 0, 64*1024), 5*1024*1024)
	var lines []string
	for sc.Scan() {
		line := strings.TrimSuffix(sc.Text(), "\r")
		if len(line) > 0 && (line[0] == ' ' || line[0] == '\t') && len(lines) > 0 {
			lines[len(lines)-1] += line[1:]
		} else {
			lines = append(lines, line)
		}
	}
	return lines, sc.Err()
}

func splitProp(line string) (name string, params map[string]string, val string, ok bool) {
	// Split at first unquoted ':'
	inQuote := false
	colon := -1
	for i := 0; i < len(line); i++ {
		switch line[i] {
		case '"':
			inQuote = !inQuote
		case ':':
			if !inQuote {
				colon = i
				goto foundColon
			}
		}
	}
foundColon:
	if colon <= 0 {
		return "", nil, "", false
	}
	left := line[:colon]
	val = line[colon+1:]

	parts := splitUnquoted(left, ';')
	name = strings.ToUpper(strings.TrimSpace(parts[0]))
	if len(parts) > 1 {
		params = make(map[string]string, len(parts)-1)
		for _, p := range parts[1:] {
			if eq := strings.IndexByte(p, '='); eq > 0 {
				k := strings.ToUpper(strings.TrimSpace(p[:eq]))
				v := strings.Trim(strings.TrimSpace(p[eq+1:]), `"`)
				params[k] = v
			}
		}
	}
	return name, params, val, true
}

func splitUnquoted(s string, sep byte) []string {
	var out []string
	inQuote := false
	start := 0
	for i := 0; i < len(s); i++ {
		switch s[i] {
		case '"':
			inQuote = !inQuote
		case sep:
			if !inQuote {
				out = append(out, s[start:i])
				start = i + 1
			}
		}
	}
	return append(out, s[start:])
}

func unescapeText(s string) string {
	var b strings.Builder
	b.Grow(len(s))
	for i := 0; i < len(s); i++ {
		if s[i] == '\\' && i+1 < len(s) {
			switch s[i+1] {
			case 'n', 'N':
				b.WriteByte('\n')
			case ',', ';', '\\':
				b.WriteByte(s[i+1])
			default:
				b.WriteByte(s[i+1])
			}
			i++
			continue
		}
		b.WriteByte(s[i])
	}
	return b.String()
}

func resolveLocation(tzid string, fallback *time.Location) *time.Location {
	if tzid == "" {
		return fallback
	}
	if mapped, ok := windowsZones[tzid]; ok {
		tzid = mapped
	}
	if loc, err := time.LoadLocation(tzid); err == nil {
		return loc
	}
	return fallback
}

func parseICSTime(val string, params map[string]string, defaultLoc *time.Location) (time.Time, bool, error) {
	val = strings.TrimSpace(val)
	if val == "" {
		return time.Time{}, false, errors.New("empty time")
	}
	if params["VALUE"] == "DATE" || len(val) == 8 {
		t, err := time.ParseInLocation("20060102", val, defaultLoc)
		return t, true, err
	}
	if strings.HasSuffix(val, "Z") {
		t, err := time.Parse("20060102T150405Z", val)
		return t, false, err
	}
	loc := resolveLocation(params["TZID"], defaultLoc)
	t, err := time.ParseInLocation("20060102T150405", val, loc)
	return t, false, err
}

func parseDuration(s string) (time.Duration, error) {
	s = strings.TrimSpace(s)
	if s == "" {
		return 0, errors.New("empty duration")
	}
	sign := time.Duration(1)
	if s[0] == '-' {
		sign = -1
		s = s[1:]
	} else if s[0] == '+' {
		s = s[1:]
	}
	if !strings.HasPrefix(s, "P") {
		return 0, fmt.Errorf("invalid duration %q", s)
	}
	s = s[1:]
	var total time.Duration
	inTime := false
	numStart := -1
	for i := 0; i < len(s); i++ {
		c := s[i]
		if c == 'T' {
			inTime = true
			numStart = -1
			continue
		}
		if c >= '0' && c <= '9' {
			if numStart < 0 {
				numStart = i
			}
			continue
		}
		if numStart < 0 {
			return 0, fmt.Errorf("invalid duration %q", s)
		}
		n, err := strconv.Atoi(s[numStart:i])
		if err != nil {
			return 0, err
		}
		numStart = -1
		switch {
		case !inTime && c == 'W':
			total += time.Duration(n) * 7 * 24 * time.Hour
		case !inTime && c == 'D':
			total += time.Duration(n) * 24 * time.Hour
		case inTime && c == 'H':
			total += time.Duration(n) * time.Hour
		case inTime && c == 'M':
			total += time.Duration(n) * time.Minute
		case inTime && c == 'S':
			total += time.Duration(n) * time.Second
		default:
			return 0, fmt.Errorf("invalid duration unit %c", c)
		}
	}
	return sign * total, nil
}

type recKey struct {
	uid string
	at  int64 // Unix seconds
}

// BusyBlocks returns sorted, merged [start, end) busy intervals clipped to
// [dayStart, dayEnd). All-day, transparent, and cancelled events are skipped.
func BusyBlocks(events []Event, dayStart, dayEnd time.Time) [][2]time.Time {
	suppressed := make(map[recKey]bool)
	for _, ev := range events {
		if ev.RecurrenceID != nil && ev.UID != "" {
			suppressed[recKey{uid: ev.UID, at: ev.RecurrenceID.Unix()}] = true
		}
	}

	var raw [][2]time.Time
	addClipped := func(s, e time.Time) {
		if !e.After(s) {
			return
		}
		if !e.After(dayStart) || !s.Before(dayEnd) {
			return
		}
		if s.Before(dayStart) {
			s = dayStart
		}
		if e.After(dayEnd) {
			e = dayEnd
		}
		raw = append(raw, [2]time.Time{s, e})
	}

	for _, ev := range events {
		if ev.AllDay || ev.Transparent || ev.Cancelled {
			continue
		}
		if ev.RRule == "" {
			addClipped(ev.Start, ev.End)
			continue
		}
		dur := ev.End.Sub(ev.Start)
		if dur <= 0 {
			continue
		}
		ex := make(map[int64]bool, len(ev.ExDates))
		for _, t := range ev.ExDates {
			ex[t.Unix()] = true
		}
		for _, occ := range expandRRule(ev.Start, ev.RRule, dayEnd) {
			unix := occ.Unix()
			if ex[unix] || (ev.UID != "" && suppressed[recKey{uid: ev.UID, at: unix}]) {
				continue
			}
			addClipped(occ, occ.Add(dur))
		}
	}

	if len(raw) == 0 {
		return nil
	}
	sort.Slice(raw, func(i, j int) bool {
		if !raw[i][0].Equal(raw[j][0]) {
			return raw[i][0].Before(raw[j][0])
		}
		return raw[i][1].Before(raw[j][1])
	})

	merged := [][2]time.Time{raw[0]}
	for _, iv := range raw[1:] {
		last := &merged[len(merged)-1]
		if !iv[0].After(last[1]) {
			if iv[1].After(last[1]) {
				last[1] = iv[1]
			}
		} else {
			merged = append(merged, iv)
		}
	}
	return merged
}

var icsWeekdays = map[string]time.Weekday{
	"SU": time.Sunday,
	"MO": time.Monday,
	"TU": time.Tuesday,
	"WE": time.Wednesday,
	"TH": time.Thursday,
	"FR": time.Friday,
	"SA": time.Saturday,
}

func expandRRule(start time.Time, rrule string, limit time.Time) []time.Time {
	parts := make(map[string]string)
	for _, p := range strings.Split(rrule, ";") {
		if eq := strings.IndexByte(p, '='); eq > 0 {
			parts[strings.ToUpper(p[:eq])] = strings.ToUpper(p[eq+1:])
		}
	}
	freq := parts["FREQ"]
	if freq == "" {
		return nil
	}
	interval := 1
	if v := parts["INTERVAL"]; v != "" {
		if n, err := strconv.Atoi(v); err == nil && n > 0 {
			interval = n
		}
	}
	count := 0
	if v := parts["COUNT"]; v != "" {
		if n, err := strconv.Atoi(v); err == nil && n > 0 {
			count = n
		}
	}
	var until time.Time
	if v := parts["UNTIL"]; v != "" {
		if t, _, err := parseICSTime(v, nil, start.Location()); err == nil {
			until = t
		}
	}

	var byDay []time.Weekday
	if v := parts["BYDAY"]; v != "" && freq == "WEEKLY" {
		for _, tok := range strings.Split(v, ",") {
			if len(tok) >= 2 {
				if wd, ok := icsWeekdays[tok[len(tok)-2:]]; ok {
					byDay = append(byDay, wd)
				}
			}
		}
	}

	const maxIter = 10000
	var out []time.Time
	emitted := 0
	emit := func(t time.Time) bool {
		if !until.IsZero() && t.After(until) {
			return false
		}
		if !t.Before(limit) {
			return false
		}
		emitted++
		if count > 0 && emitted > count {
			return false
		}
		out = append(out, t)
		return true
	}

	switch freq {
	case "DAILY":
		for i := 0; i < maxIter; i++ {
			cur := start.AddDate(0, 0, i*interval)
			if !emit(cur) {
				break
			}
		}
	case "WEEKLY":
		if len(byDay) == 0 {
			for i := 0; i < maxIter; i++ {
				cur := start.AddDate(0, 0, i*interval*7)
				if !emit(cur) {
					break
				}
			}
		} else {
			// Walk week by week from the week of start.
			daySet := make(map[time.Weekday]bool, len(byDay))
			for _, wd := range byDay {
				daySet[wd] = true
			}
			weekStart := start.AddDate(0, 0, -int(start.Weekday()))
			for w := 0; w < maxIter; w++ {
				base := weekStart.AddDate(0, 0, w*interval*7)
				if !base.Before(limit) {
					break
				}
				for d := 0; d < 7; d++ {
					cand := base.AddDate(0, 0, d)
					if cand.Before(start) || !daySet[cand.Weekday()] {
						continue
					}
					if !emit(cand) {
						return out
					}
				}
			}
		}
	case "MONTHLY":
		for i := 0; i < maxIter; i++ {
			cur := start.AddDate(0, i*interval, 0)
			if !emit(cur) {
				break
			}
		}
	case "YEARLY":
		for i := 0; i < maxIter; i++ {
			cur := start.AddDate(i*interval, 0, 0)
			if !emit(cur) {
				break
			}
		}
	}
	return out
}

// FreeSlots returns gaps of at least minDur within [windowStart, windowEnd).
// Returned times are formatted as HH:MM in windowStart's location ("24:00" for midnight).
func FreeSlots(busy [][2]time.Time, windowStart, windowEnd time.Time, minDur time.Duration) []Interval {
	if !windowEnd.After(windowStart) {
		return []Interval{}
	}
	loc := windowStart.Location()
	cur := windowStart
	out := []Interval{}

	for _, b := range busy {
		if !b[1].After(cur) {
			continue
		}
		if !b[0].Before(windowEnd) {
			break
		}
		if b[0].After(cur) && b[0].Sub(cur) >= minDur {
			out = append(out, Interval{
				Start: formatHHMM(cur.In(loc), windowStart),
				End:   formatHHMM(b[0].In(loc), windowStart),
			})
		}
		if b[1].After(cur) {
			cur = b[1]
		}
	}
	if windowEnd.After(cur) && windowEnd.Sub(cur) >= minDur {
		out = append(out, Interval{
			Start: formatHHMM(cur.In(loc), windowStart),
			End:   formatHHMM(windowEnd.In(loc), windowStart),
		})
	}
	return out
}

func formatHHMM(t, refDay time.Time) string {
	y1, m1, d1 := refDay.Date()
	y2, m2, d2 := t.Date()
	if (y2 != y1 || m2 != m1 || d2 != d1) && t.Hour() == 0 && t.Minute() == 0 {
		return "24:00"
	}
	return fmt.Sprintf("%02d:%02d", t.Hour(), t.Minute())
}
