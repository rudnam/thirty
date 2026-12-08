package mcp

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"math"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/rudnam/thirty/internal/days"
	"github.com/rudnam/thirty/internal/db"
)

type toolDef struct {
	Name        string         `json:"name"`
	Description string         `json:"description"`
	InputSchema map[string]any `json:"inputSchema"`
	Annotations map[string]any `json:"annotations,omitempty"`
}

func toolDefinitions() []toolDef {
	dateProp := map[string]any{
		"type":        "string",
		"description": "Calendar date in YYYY-MM-DD format.",
	}
	return []toolDef{
		{
			Name:        "list_days",
			Description: "List the user's days in Thirty, newest first, with optional date bounds and summary counts.",
			InputSchema: map[string]any{
				"type": "object",
				"properties": map[string]any{
					"from":  map[string]any{"type": "string", "description": "Optional start date (YYYY-MM-DD, inclusive)."},
					"to":    map[string]any{"type": "string", "description": "Optional end date (YYYY-MM-DD, inclusive)."},
					"limit": map[string]any{"type": "integer", "description": "Maximum number of days to return (default 31, max 366).", "minimum": 1, "maximum": 366},
				},
			},
			Annotations: map[string]any{"readOnlyHint": true},
		},
		{
			Name:        "get_day",
			Description: "Get a single day by date (YYYY-MM-DD), including elapsed and remaining minutes.",
			InputSchema: map[string]any{
				"type":       "object",
				"properties": map[string]any{"date": dateProp},
				"required":   []string{"date"},
			},
			Annotations: map[string]any{"readOnlyHint": true},
		},
		{
			Name:        "get_thread",
			Description: "Get a monthly thread summary (on_purpose days, counted days, total_minutes, and days in that month).",
			InputSchema: map[string]any{
				"type": "object",
				"properties": map[string]any{
					"month": map[string]any{"type": "string", "description": "Month in YYYY-MM format (defaults to today's month)."},
					"today": map[string]any{"type": "string", "description": "User's local today in YYYY-MM-DD format (defaults to current UTC date)."},
				},
			},
			Annotations: map[string]any{"readOnlyHint": true},
		},
		{
			Name:        "set_day",
			Description: "Choose or update the one thing to do on purpose for a date (creates a 'set' day or updates an unstarted 'set' day).",
			InputSchema: map[string]any{
				"type": "object",
				"properties": map[string]any{
					"date":   dateProp,
					"target": map[string]any{"type": "string", "description": "What to do on purpose (1 to 140 characters)."},
					"at":     map[string]any{"type": "string", "description": "Optional when: '', 'before_work', 'lunch', 'after_work', 'before_bed', or 'HH:MM'."},
				},
				"required": []string{"date", "target"},
			},
			Annotations: map[string]any{"idempotentHint": true},
		},
		{
			Name:        "start_day",
			Description: "Start or resume the 30-minute session for a day (from status 'set', 'paused', or 'timeup').",
			InputSchema: map[string]any{
				"type":       "object",
				"properties": map[string]any{"date": dateProp},
				"required":   []string{"date"},
			},
		},
		{
			Name:        "pause_day",
			Description: "Pause a currently running session for a day.",
			InputSchema: map[string]any{
				"type":       "object",
				"properties": map[string]any{"date": dateProp},
				"required":   []string{"date"},
			},
		},
		{
			Name:        "finish_day",
			Description: "Mark an open day as done, optionally recording minutes spent and a reflection line.",
			InputSchema: map[string]any{
				"type": "object",
				"properties": map[string]any{
					"date":    dateProp,
					"line":    map[string]any{"type": "string", "description": "Optional reflection line (up to 280 characters)."},
					"minutes": map[string]any{"type": "integer", "description": "Optional minutes spent (0 to 1440), used when finishing an unstarted 'set' day or when elapsed_ms is 0.", "minimum": 0, "maximum": 1440},
				},
				"required": []string{"date"},
			},
		},
		{
			Name:        "roll_day",
			Description: "Move an open day to tomorrow ('rolled') and create tomorrow's 'set' day if tomorrow has no entry yet.",
			InputSchema: map[string]any{
				"type":       "object",
				"properties": map[string]any{"date": dateProp},
				"required":   []string{"date"},
			},
		},
		{
			Name:        "set_line",
			Description: "Set or clear the reflection line on a finished ('done') day.",
			InputSchema: map[string]any{
				"type": "object",
				"properties": map[string]any{
					"date": dateProp,
					"line": map[string]any{"type": "string", "description": "Reflection line (0 to 280 characters; empty string clears it)."},
				},
				"required": []string{"date", "line"},
			},
			Annotations: map[string]any{"idempotentHint": true},
		},
	}
}

type toolError struct{ msg string }

func (e toolError) Error() string { return e.msg }

func errTool(format string, args ...any) error { return toolError{msg: fmt.Sprintf(format, args...)} }

func (h *Handler) callTool(ctx context.Context, userID int64, name string, rawArgs json.RawMessage) (any, error) {
	if len(rawArgs) == 0 {
		rawArgs = json.RawMessage(`{}`)
	}
	switch name {
	case "list_days":
		return h.toolListDays(ctx, userID, rawArgs)
	case "get_day":
		return h.toolGetDay(ctx, userID, rawArgs)
	case "get_thread":
		return h.toolGetThread(ctx, userID, rawArgs)
	case "set_day":
		return h.toolSetDay(ctx, userID, rawArgs)
	case "start_day":
		return h.toolStartDay(ctx, userID, rawArgs)
	case "pause_day":
		return h.toolPauseDay(ctx, userID, rawArgs)
	case "finish_day":
		return h.toolFinishDay(ctx, userID, rawArgs)
	case "roll_day":
		return h.toolRollDay(ctx, userID, rawArgs)
	case "set_line":
		return h.toolSetLine(ctx, userID, rawArgs)
	default:
		return nil, fmt.Errorf("unknown tool: %s", name)
	}
}

// ---------- Domain helpers mirroring web/src/features/today/model.ts ----------

func settle(d days.Day, now time.Time) (days.Day, bool) {
	if d.Status != "running" || d.RunStartedAt == nil || d.ElapsedMs >= days.SessionDuration.Milliseconds() {
		return d, false
	}
	timeUpAt := d.RunStartedAt.Add(days.SessionDuration - time.Duration(d.ElapsedMs)*time.Millisecond)
	if now.Before(timeUpAt) {
		return d, false
	}
	d.Status = "timeup"
	d.ElapsedMs = days.SessionDuration.Milliseconds()
	d.RunStartedAt = nil
	if timeUpAt.After(d.UpdatedAt) {
		d.UpdatedAt = timeUpAt
	}
	return d, true
}

func elapsedMs(d days.Day, now time.Time) int64 {
	total := d.ElapsedMs
	if d.Status == "running" && d.RunStartedAt != nil {
		if live := now.Sub(*d.RunStartedAt).Milliseconds(); live > 0 {
			total += live
		}
	}
	if max := days.MaxElapsed.Milliseconds(); total > max {
		return max
	}
	return total
}

func freeze(d days.Day, now time.Time) days.Day {
	if d.Status == "running" && d.RunStartedAt != nil {
		d.ElapsedMs = elapsedMs(d, now)
		d.RunStartedAt = nil
	}
	return d
}

func nextUpdatedAt(now, prev time.Time) time.Time {
	if now.After(prev) {
		return now
	}
	return prev.Add(time.Millisecond)
}

func cleanText(s string) string {
	return strings.Join(strings.Fields(s), " ")
}

func isOpen(status string) bool {
	return status == "set" || status == "running" || status == "paused" || status == "timeup"
}

func isStarted(status string) bool {
	return status == "running" || status == "paused" || status == "timeup"
}

func daySummaryView(d days.Day, now time.Time) map[string]any {
	ms := elapsedMs(d, now)
	elapsedMin := int(ms / 60_000)
	remMs := days.SessionDuration.Milliseconds() - ms
	if remMs < 0 {
		remMs = 0
	}
	remainingMin := int(math.Ceil(float64(remMs) / 60_000.0))
	return map[string]any{
		"found":             true,
		"day":               d,
		"elapsed_minutes":   elapsedMin,
		"remaining_minutes": remainingMin,
	}
}

// ---------- Tool implementations ----------

func (h *Handler) toolListDays(ctx context.Context, userID int64, raw json.RawMessage) (any, error) {
	var args struct {
		From  string `json:"from"`
		To    string `json:"to"`
		Limit *int   `json:"limit"`
	}
	if err := json.Unmarshal(raw, &args); err != nil {
		return nil, errTool("invalid arguments: %v", err)
	}
	if args.From != "" && !days.IsDate(args.From) {
		return nil, errTool("from must be YYYY-MM-DD")
	}
	if args.To != "" && !days.IsDate(args.To) {
		return nil, errTool("to must be YYYY-MM-DD")
	}
	limit := 31
	if args.Limit != nil {
		if *args.Limit < 1 || *args.Limit > 366 {
			return nil, errTool("limit must be between 1 and 366")
		}
		limit = *args.Limit
	}
	list, err := h.days.List(ctx, userID, args.From, args.To, limit)
	if err != nil {
		return nil, err
	}
	now := h.now().UTC()
	doneCount := 0
	totalMinutes := 0
	for i := range list {
		if settled, ok := settle(list[i], now); ok {
			list[i] = settled
		}
		if list[i].Status == "done" {
			doneCount++
			totalMinutes += int(list[i].ElapsedMs / 60_000)
		}
	}
	return map[string]any{
		"days":          list,
		"total":         len(list),
		"done_count":    doneCount,
		"total_minutes": totalMinutes,
	}, nil
}

func (h *Handler) toolGetDay(ctx context.Context, userID int64, raw json.RawMessage) (any, error) {
	var args struct {
		Date string `json:"date"`
	}
	if err := json.Unmarshal(raw, &args); err != nil {
		return nil, errTool("invalid arguments: %v", err)
	}
	if !days.IsDate(args.Date) {
		return nil, errTool("date must be YYYY-MM-DD")
	}
	d, err := h.days.Get(ctx, userID, args.Date)
	if errors.Is(err, db.ErrNotFound) {
		return map[string]any{"found": false, "date": args.Date}, nil
	}
	if err != nil {
		return nil, err
	}
	now := h.now().UTC()
	if settled, ok := settle(d, now); ok {
		d = settled
	}
	return daySummaryView(d, now), nil
}

func (h *Handler) toolGetThread(ctx context.Context, userID int64, raw json.RawMessage) (any, error) {
	var args struct {
		Month string `json:"month"`
		Today string `json:"today"`
	}
	if err := json.Unmarshal(raw, &args); err != nil {
		return nil, errTool("invalid arguments: %v", err)
	}
	now := h.now().UTC()
	today := args.Today
	if today == "" {
		today = now.Format(time.DateOnly)
	} else if !days.IsDate(today) {
		return nil, errTool("today must be YYYY-MM-DD")
	}
	month := args.Month
	if month == "" {
		month = today[:7]
	} else if _, err := time.Parse("2006-01", month); err != nil {
		return nil, errTool("month must be YYYY-MM")
	}

	all, err := h.days.List(ctx, userID, "", today, 0)
	if err != nil {
		return nil, err
	}
	if len(all) == 0 {
		return map[string]any{
			"month":         month,
			"today":         today,
			"on_purpose":    0,
			"counted":       0,
			"total_minutes": 0,
			"days":          []days.Day{},
		}, nil
	}
	// List returns newest first, so the last element is the earliest day ever.
	firstEver := all[len(all)-1].Date
	byDate := make(map[string]days.Day, len(all))
	for _, d := range all {
		if settled, ok := settle(d, now); ok {
			d = settled
		}
		byDate[d.Date] = d
	}

	monthStartTime, _ := time.Parse("2006-01", month)
	monthStart := month + "-01"
	nextMonth := monthStartTime.AddDate(0, 1, 0)
	monthEnd := nextMonth.AddDate(0, 0, -1).Format(time.DateOnly)

	if month < firstEver[:7] || month > today[:7] {
		return map[string]any{
			"month":         month,
			"today":         today,
			"on_purpose":    0,
			"counted":       0,
			"total_minutes": 0,
			"days":          []days.Day{},
		}, nil
	}

	start := monthStart
	if firstEver > start {
		start = firstEver
	}
	end := monthEnd
	if today < end {
		end = today
	}
	todayDone := byDate[today].Status == "done"

	counted := 0
	onPurpose := 0
	totalMinutes := 0
	monthDays := []days.Day{}

	startT, _ := time.Parse(time.DateOnly, start)
	endT, _ := time.Parse(time.DateOnly, end)
	for cur := endT; !cur.Before(startT); cur = cur.AddDate(0, 0, -1) {
		ds := cur.Format(time.DateOnly)
		if ds < today || todayDone {
			counted++
		}
		if d, ok := byDate[ds]; ok {
			monthDays = append(monthDays, d)
			if d.Status == "done" {
				onPurpose++
				totalMinutes += int(d.ElapsedMs / 60_000)
			}
		}
	}

	return map[string]any{
		"month":         month,
		"today":         today,
		"on_purpose":    onPurpose,
		"counted":       counted,
		"total_minutes": totalMinutes,
		"days":          monthDays,
	}, nil
}

func (h *Handler) toolSetDay(ctx context.Context, userID int64, raw json.RawMessage) (any, error) {
	var args struct {
		Date   string `json:"date"`
		Target string `json:"target"`
		At     string `json:"at"`
	}
	if err := json.Unmarshal(raw, &args); err != nil {
		return nil, errTool("invalid arguments: %v", err)
	}
	if !days.IsDate(args.Date) {
		return nil, errTool("date must be YYYY-MM-DD")
	}
	target := cleanText(args.Target)
	if target == "" || utf8.RuneCountInString(target) > days.MaxTargetLen {
		return nil, errTool("target must be 1 to %d characters", days.MaxTargetLen)
	}
	if !days.ValidAt(args.At) {
		return nil, errTool("at must be '', before_work, lunch, after_work, before_bed, or HH:MM")
	}

	now := h.now().UTC()
	existing, err := h.days.Get(ctx, userID, args.Date)
	if errors.Is(err, db.ErrNotFound) {
		stored, err := h.days.Put(ctx, userID, days.Day{
			Date:      args.Date,
			Target:    target,
			At:        args.At,
			Status:    "set",
			UpdatedAt: now,
		})
		if err != nil {
			return nil, err
		}
		return stored, nil
	}
	if err != nil {
		return nil, err
	}
	if settled, ok := settle(existing, now); ok {
		existing = settled
	}
	if existing.Status != "set" {
		return nil, errTool("day %s is already %s and cannot be changed with set_day", args.Date, existing.Status)
	}
	if existing.Target == target && existing.At == args.At {
		return existing, nil
	}
	if existing.Target != target {
		existing.RolledFrom = nil
	}
	existing.Target = target
	existing.At = args.At
	existing.UpdatedAt = nextUpdatedAt(now, existing.UpdatedAt)
	return h.days.Put(ctx, userID, existing)
}

func (h *Handler) toolStartDay(ctx context.Context, userID int64, raw json.RawMessage) (any, error) {
	var args struct {
		Date string `json:"date"`
	}
	if err := json.Unmarshal(raw, &args); err != nil {
		return nil, errTool("invalid arguments: %v", err)
	}
	if !days.IsDate(args.Date) {
		return nil, errTool("date must be YYYY-MM-DD")
	}
	d, err := h.days.Get(ctx, userID, args.Date)
	if errors.Is(err, db.ErrNotFound) {
		return nil, errTool("no day found for %s; call set_day first", args.Date)
	}
	if err != nil {
		return nil, err
	}
	now := h.now().UTC()
	if settled, ok := settle(d, now); ok {
		d = settled
	}
	if d.Status != "set" && d.Status != "paused" && d.Status != "timeup" {
		return nil, errTool("cannot start day %s with status %q", args.Date, d.Status)
	}
	d.Status = "running"
	d.RunStartedAt = &now
	d.UpdatedAt = nextUpdatedAt(now, d.UpdatedAt)
	return h.days.Put(ctx, userID, d)
}

func (h *Handler) toolPauseDay(ctx context.Context, userID int64, raw json.RawMessage) (any, error) {
	var args struct {
		Date string `json:"date"`
	}
	if err := json.Unmarshal(raw, &args); err != nil {
		return nil, errTool("invalid arguments: %v", err)
	}
	if !days.IsDate(args.Date) {
		return nil, errTool("date must be YYYY-MM-DD")
	}
	d, err := h.days.Get(ctx, userID, args.Date)
	if errors.Is(err, db.ErrNotFound) {
		return nil, errTool("no day found for %s", args.Date)
	}
	if err != nil {
		return nil, err
	}
	now := h.now().UTC()
	if settled, ok := settle(d, now); ok {
		d.UpdatedAt = nextUpdatedAt(now, settled.UpdatedAt)
		if _, putErr := h.days.Put(ctx, userID, settled); putErr != nil {
			return nil, putErr
		}
		return nil, errTool("day %s already reached thirty minutes (timeup) and cannot be paused", args.Date)
	}
	if d.Status != "running" {
		return nil, errTool("day %s is %s, not running", args.Date, d.Status)
	}
	d = freeze(d, now)
	d.Status = "paused"
	d.UpdatedAt = nextUpdatedAt(now, d.UpdatedAt)
	return h.days.Put(ctx, userID, d)
}

func (h *Handler) toolFinishDay(ctx context.Context, userID int64, raw json.RawMessage) (any, error) {
	var args struct {
		Date    string  `json:"date"`
		Line    *string `json:"line"`
		Minutes *int    `json:"minutes"`
	}
	if err := json.Unmarshal(raw, &args); err != nil {
		return nil, errTool("invalid arguments: %v", err)
	}
	if !days.IsDate(args.Date) {
		return nil, errTool("date must be YYYY-MM-DD")
	}
	if args.Minutes != nil && (*args.Minutes < 0 || int64(*args.Minutes)*60_000 > days.MaxElapsed.Milliseconds()) {
		return nil, errTool("minutes must be between 0 and 1440")
	}
	var cleanedLine string
	if args.Line != nil {
		cleanedLine = cleanText(*args.Line)
		if utf8.RuneCountInString(cleanedLine) > days.MaxLineLen {
			return nil, errTool("line must be at most %d characters", days.MaxLineLen)
		}
	}

	d, err := h.days.Get(ctx, userID, args.Date)
	if errors.Is(err, db.ErrNotFound) {
		return nil, errTool("no day found for %s", args.Date)
	}
	if err != nil {
		return nil, err
	}
	now := h.now().UTC()
	if settled, ok := settle(d, now); ok {
		d = settled
	}
	if !isOpen(d.Status) {
		return nil, errTool("day %s is %s and cannot be finished", args.Date, d.Status)
	}
	wasRunning := d.Status == "running"
	d = freeze(d, now)
	if args.Minutes != nil && !wasRunning && d.ElapsedMs == 0 {
		d.ElapsedMs = int64(*args.Minutes) * 60_000
	}
	d.Status = "done"
	d.CompletedAt = &now
	if args.Line != nil {
		d.Line = cleanedLine
	}
	d.UpdatedAt = nextUpdatedAt(now, d.UpdatedAt)
	return h.days.Put(ctx, userID, d)
}

func (h *Handler) toolRollDay(ctx context.Context, userID int64, raw json.RawMessage) (any, error) {
	var args struct {
		Date string `json:"date"`
	}
	if err := json.Unmarshal(raw, &args); err != nil {
		return nil, errTool("invalid arguments: %v", err)
	}
	if !days.IsDate(args.Date) {
		return nil, errTool("date must be YYYY-MM-DD")
	}
	d, err := h.days.Get(ctx, userID, args.Date)
	if errors.Is(err, db.ErrNotFound) {
		return nil, errTool("no day found for %s", args.Date)
	}
	if err != nil {
		return nil, err
	}
	now := h.now().UTC()
	if settled, ok := settle(d, now); ok {
		d = settled
	}
	if !isOpen(d.Status) {
		return nil, errTool("day %s is %s and cannot be rolled over", args.Date, d.Status)
	}
	d = freeze(d, now)
	d.Status = "rolled"
	d.UpdatedAt = nextUpdatedAt(now, d.UpdatedAt)
	rolled, err := h.days.Put(ctx, userID, d)
	if err != nil {
		return nil, err
	}

	cur, _ := time.Parse(time.DateOnly, args.Date)
	nextDate := cur.AddDate(0, 0, 1).Format(time.DateOnly)
	var nextDay *days.Day
	if _, err := h.days.Get(ctx, userID, nextDate); errors.Is(err, db.ErrNotFound) {
		from := args.Date
		created, putErr := h.days.Put(ctx, userID, days.Day{
			Date:       nextDate,
			Target:     d.Target,
			At:         d.At,
			Status:     "set",
			RolledFrom: &from,
			UpdatedAt:  now,
		})
		if putErr != nil {
			return nil, putErr
		}
		nextDay = &created
	} else if err != nil {
		return nil, err
	}
	return map[string]any{
		"rolled":   rolled,
		"next_day": nextDay,
	}, nil
}

func (h *Handler) toolSetLine(ctx context.Context, userID int64, raw json.RawMessage) (any, error) {
	var args struct {
		Date string `json:"date"`
		Line string `json:"line"`
	}
	if err := json.Unmarshal(raw, &args); err != nil {
		return nil, errTool("invalid arguments: %v", err)
	}
	if !days.IsDate(args.Date) {
		return nil, errTool("date must be YYYY-MM-DD")
	}
	line := cleanText(args.Line)
	if utf8.RuneCountInString(line) > days.MaxLineLen {
		return nil, errTool("line must be at most %d characters", days.MaxLineLen)
	}
	d, err := h.days.Get(ctx, userID, args.Date)
	if errors.Is(err, db.ErrNotFound) {
		return nil, errTool("no day found for %s", args.Date)
	}
	if err != nil {
		return nil, err
	}
	if d.Status != "done" {
		return nil, errTool("day %s is %s; only done days can have a reflection line", args.Date, d.Status)
	}
	if d.Line == line {
		return d, nil
	}
	d.Line = line
	d.UpdatedAt = nextUpdatedAt(h.now().UTC(), d.UpdatedAt)
	return h.days.Put(ctx, userID, d)
}
