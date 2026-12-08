package calendar

import (
	"strings"
	"testing"
	"time"
)

func TestParseICSAndBusyFree(t *testing.T) {
	tokyo, err := time.LoadLocation("Asia/Tokyo")
	if err != nil {
		t.Fatal(err)
	}
	ny, err := time.LoadLocation("America/New_York")
	if err != nil {
		t.Fatal(err)
	}

	ics := strings.Join([]string{
		"BEGIN:VCALENDAR",
		"VERSION:2.0",
		"X-WR-CALNAME:Work\\, Personal",
		// Timed event in UTC: 2026-12-06 00:00Z -> 09:00 JST to 10:00 JST
		"BEGIN:VEVENT",
		"UID:utc-1",
		"DTSTART:20261206T000000Z",
		"DTEND:20261206T010000Z",
		"END:VEVENT",
		// Floating time with DURATION: 12:15 to 12:45 local
		"BEGIN:VEVENT",
		"UID:float-1",
		"DTSTART:20261206T121500",
		"DURATION:PT30M",
		"END:VEVENT",
		// Transparent event: should be ignored
		"BEGIN:VEVENT",
		"UID:transp-1",
		"DTSTART:20261206T140000",
		"DTEND:20261206T150000",
		"TRANSP:TRANSPARENT",
		"END:VEVENT",
		// Cancelled event: should be ignored
		"BEGIN:VEVENT",
		"UID:cancel-1",
		"DTSTART:20261206T150000",
		"DTEND:20261206T160000",
		"STATUS:CANCELLED",
		"END:VEVENT",
		// All-day event: should be ignored
		"BEGIN:VEVENT",
		"UID:allday-1",
		"DTSTART;VALUE=DATE:20261206",
		"DTEND;VALUE=DATE:20261207",
		"END:VEVENT",
		// Windows TZID: Eastern Standard Time 2026-12-06 04:00 EST -> 18:00 JST to 19:00 JST
		"BEGIN:VEVENT",
		"UID:win-tz",
		"DTSTART;TZID=\"Eastern Standard Time\":20261206T040000",
		"DTEND;TZID=\"Eastern Standard Time\":20261206T050000",
		"END:VEVENT",
		"END:VCALENDAR",
	}, "\r\n")

	cal, err := ParseICS(strings.NewReader(ics), tokyo)
	if err != nil {
		t.Fatalf("ParseICS: %v", err)
	}
	if cal.Name != "Work, Personal" {
		t.Fatalf("Name = %q, want %q", cal.Name, "Work, Personal")
	}

	dayStart := time.Date(2026, 12, 6, 0, 0, 0, 0, tokyo)
	dayEnd := dayStart.Add(24 * time.Hour)
	busy := BusyBlocks(cal.Events, dayStart, dayEnd)

	wantBusy := [][2]time.Time{
		{time.Date(2026, 12, 6, 9, 0, 0, 0, tokyo), time.Date(2026, 12, 6, 10, 0, 0, 0, tokyo)},
		{time.Date(2026, 12, 6, 12, 15, 0, 0, tokyo), time.Date(2026, 12, 6, 12, 45, 0, 0, tokyo)},
		{time.Date(2026, 12, 6, 18, 0, 0, 0, tokyo), time.Date(2026, 12, 6, 19, 0, 0, 0, tokyo)},
	}
	_ = ny
	if len(busy) != len(wantBusy) {
		t.Fatalf("busy len = %d, want %d: %v", len(busy), len(wantBusy), busy)
	}
	for i := range wantBusy {
		if !busy[i][0].Equal(wantBusy[i][0]) || !busy[i][1].Equal(wantBusy[i][1]) {
			t.Errorf("busy[%d] = [%v, %v], want [%v, %v]", i, busy[i][0], busy[i][1], wantBusy[i][0], wantBusy[i][1])
		}
	}

	// Window from 08:30 to 22:30:
	// 08:30-09:00 (30m) -> included
	// 10:00-12:15 -> included
	// 12:45-18:00 -> included
	// 19:00-22:30 -> included
	winStart := time.Date(2026, 12, 6, 8, 30, 0, 0, tokyo)
	winEnd := time.Date(2026, 12, 6, 22, 30, 0, 0, tokyo)
	free := FreeSlots(busy, winStart, winEnd, 30*time.Minute)
	wantFree := []Interval{
		{Start: "08:30", End: "09:00"},
		{Start: "10:00", End: "12:15"},
		{Start: "12:45", End: "18:00"},
		{Start: "19:00", End: "22:30"},
	}
	if len(free) != len(wantFree) {
		t.Fatalf("free = %+v, want %+v", free, wantFree)
	}
	for i := range wantFree {
		if free[i] != wantFree[i] {
			t.Errorf("free[%d] = %+v, want %+v", i, free[i], wantFree[i])
		}
	}
}

func TestRRuleExDateAndRecurrenceOverride(t *testing.T) {
	ics := strings.Join([]string{
		"BEGIN:VCALENDAR",
		"VERSION:2.0",
		// Daily standup at 09:30Z for 30m, starting Dec 4, excluded Dec 5, overridden Dec 6 to 10:30Z
		"BEGIN:VEVENT",
		"UID:standup",
		"DTSTART:20261204T093000Z",
		"DTEND:20261204T100000Z",
		"RRULE:FREQ=DAILY;COUNT=5",
		"EXDATE:20261205T093000Z",
		"END:VEVENT",
		"BEGIN:VEVENT",
		"UID:standup",
		"RECURRENCE-ID:20261206T093000Z",
		"DTSTART:20261206T103000Z",
		"DTEND:20261206T110000Z",
		"END:VEVENT",
		// Weekly MWF at 14:00Z
		"BEGIN:VEVENT",
		"UID:mwf",
		"DTSTART:20261130T140000Z",
		"DTEND:20261130T150000Z",
		"RRULE:FREQ=WEEKLY;BYDAY=MO,WE,FR;UNTIL=20261210T000000Z",
		"END:VEVENT",
		// Cancelled recurrence instance on Dec 7
		"BEGIN:VEVENT",
		"UID:mwf",
		"RECURRENCE-ID:20261207T140000Z",
		"DTSTART:20261207T140000Z",
		"DTEND:20261207T150000Z",
		"STATUS:CANCELLED",
		"END:VEVENT",
		"END:VCALENDAR",
	}, "\n")

	cal, err := ParseICS(strings.NewReader(ics), time.UTC)
	if err != nil {
		t.Fatalf("ParseICS: %v", err)
	}

	// Dec 6 (Sunday): standup moved to 10:30-11:00Z
	dec6 := time.Date(2026, 12, 6, 0, 0, 0, 0, time.UTC)
	b6 := BusyBlocks(cal.Events, dec6, dec6.Add(24*time.Hour))
	if len(b6) != 1 || b6[0][0].Hour() != 10 || b6[0][0].Minute() != 30 {
		t.Fatalf("Dec 6 busy = %v, want 10:30-11:00Z", b6)
	}

	// Dec 7 (Monday): standup at 09:30-10:00Z, mwf cancelled
	dec7 := time.Date(2026, 12, 7, 0, 0, 0, 0, time.UTC)
	b7 := BusyBlocks(cal.Events, dec7, dec7.Add(24*time.Hour))
	if len(b7) != 1 || b7[0][0].Hour() != 9 || b7[0][0].Minute() != 30 {
		t.Fatalf("Dec 7 busy = %v, want only standup at 09:30-10:00Z", b7)
	}

	// Dec 9 (Wednesday): standup ended (COUNT=5 -> Dec 4,5,6,7,8), mwf at 14:00-15:00Z
	dec9 := time.Date(2026, 12, 9, 0, 0, 0, 0, time.UTC)
	b9 := BusyBlocks(cal.Events, dec9, dec9.Add(24*time.Hour))
	if len(b9) != 1 || b9[0][0].Hour() != 14 {
		t.Fatalf("Dec 9 busy = %v, want only mwf at 14:00-15:00Z", b9)
	}
}

func TestParseICSRejectsInvalidAndUnfolds(t *testing.T) {
	if _, err := ParseICS(strings.NewReader("hello world"), time.UTC); err == nil {
		t.Fatal("expected error for non-VCALENDAR")
	}

	folded := "BEGIN:VCALENDAR\r\nX-WR-CAL\r\n NAME:My \r\n\tCal\r\nEND:VCALENDAR\r\n"
	cal, err := ParseICS(strings.NewReader(folded), time.UTC)
	if err != nil {
		t.Fatalf("ParseICS: %v", err)
	}
	if cal.Name != "My Cal" {
		t.Fatalf("Name = %q, want %q", cal.Name, "My Cal")
	}
}

func TestFreeSlotsEdgeCases(t *testing.T) {
	loc := time.UTC
	day := func(h, m int) time.Time { return time.Date(2026, 12, 6, h, m, 0, 0, loc) }

	// Gap of 20 min should be skipped; gap of 30 min kept.
	busy := [][2]time.Time{
		{day(9, 0), day(10, 0)},
		{day(10, 20), day(12, 0)},
		{day(12, 30), day(22, 30)},
	}
	free := FreeSlots(busy, day(8, 30), day(22, 30), 30*time.Minute)
	want := []Interval{
		{Start: "08:30", End: "09:00"},
		{Start: "12:00", End: "12:30"},
	}
	if len(free) != len(want) || free[0] != want[0] || free[1] != want[1] {
		t.Fatalf("free = %+v, want %+v", free, want)
	}

	// Empty day: one big free slot.
	empty := FreeSlots(nil, day(7, 0), day(22, 30), 30*time.Minute)
	if len(empty) != 1 || empty[0] != (Interval{Start: "07:00", End: "22:30"}) {
		t.Fatalf("empty = %+v", empty)
	}
}
