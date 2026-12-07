// A day in Thirty: the one thing chosen to do on purpose, when, how the half
// hour went, and the line written after (internal/days on the server). The
// rules are the Android app's (android/core/model, Day.kt and Thread.kt), so
// both clients treat a day the same way. Pure functions of the days and the
// time, so the timer runs from run_started_at and works offline.
import type { Day, DayStatus } from '../../api';

/** The floor: thirty minutes. Going past it is fine; it is never the goal. */
export const SESSION_MS = 30 * 60_000;

/** The longest target and line the server takes (maxTargetLen, maxLineLen in internal/days). */
export const MAX_TARGET_LENGTH = 140;
export const MAX_LINE_LENGTH = 280;

/** The longest a session can run, as the server bounds elapsed_ms. */
const MAX_ELAPSED_MS = 24 * 60 * 60_000;

/** A named moment of the day; its clock time is the user's (Settings). */
export type Moment = 'before_work' | 'lunch' | 'after_work' | 'before_bed';
export const MOMENTS: Moment[] = ['before_work', 'lunch', 'after_work', 'before_bed'];

/** The clock times of the named moments ("07:30"): a setting in this browser. */
export type Moments = Record<Moment, string>;
export const DEFAULT_MOMENTS: Moments = { before_work: '07:30', lunch: '12:30', after_work: '18:00', before_bed: '21:30' };

/** The API's `at`: '' for any time, a moment, or a time like "07:30". */
export type When = string;

export function isMoment(at: When): at is Moment {
  return (MOMENTS as string[]).includes(at);
}

/** The clock time `at` means ("18:00"), or null for any time. */
export function whenTime(at: When, moments: Moments): string | null {
  if (isMoment(at)) return moments[at];
  return /^([01]\d|2[0-3]):[0-5]\d$/.test(at) ? at : null;
}

// ---------- dates (YYYY-MM-DD, the browser's calendar) ----------

const pad = (n: number) => String(n).padStart(2, '0');

/** The local calendar date at ms. */
export function dateOf(ms: number): string {
  const d = new Date(ms);
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

export function addDays(date: string, n: number): string {
  const d = new Date(`${date}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + n);
  return d.toISOString().slice(0, 10);
}

/** The moment `time` ("18:00") happens on `date`, locally, in ms. */
export function atTime(date: string, time: string): number {
  const [y, m, d] = date.split('-').map(Number);
  const [h, min] = time.split(':').map(Number);
  return new Date(y, m - 1, d, h, min).getTime();
}

// ---------- one day ----------

const ms = (iso: string | null) => (iso ? Date.parse(iso) : 0);
const iso = (t: number) => new Date(t).toISOString();

export function isOpen(s: DayStatus) {
  return s === 'set' || s === 'running' || s === 'paused' || s === 'timeup';
}

/** The half hour has begun. */
export function isStarted(s: DayStatus) {
  return s === 'running' || s === 'paused' || s === 'timeup';
}

/** Time spent so far, counting the current run. Not capped: going past thirty is allowed. */
export function elapsed(d: Day, now: number): number {
  const live = d.status === 'running' && d.run_started_at ? Math.max(0, now - ms(d.run_started_at)) : 0;
  return Math.min(d.elapsed_ms + live, MAX_ELAPSED_MS);
}

/** What's left of the thirty minutes; never below zero. */
export function remaining(d: Day, now: number): number {
  return Math.max(0, SESSION_MS - elapsed(d, now));
}

/** Kept going after the thirty minutes. */
export function pastFloor(d: Day): boolean {
  return d.elapsed_ms >= SESSION_MS;
}

/** When this run reaches thirty minutes; null if it isn't running or already went past. */
export function timeUpAt(d: Day): number | null {
  return d.status === 'running' && d.run_started_at && d.elapsed_ms < SESSION_MS
    ? ms(d.run_started_at) + SESSION_MS - d.elapsed_ms
    : null;
}

/**
 * The day as it is at now: a run that has reached thirty minutes becomes
 * time up, with exactly thirty minutes, as of the moment it reached them (so
 * every device that settles it agrees).
 */
export function settled(d: Day, now: number): Day {
  const at = timeUpAt(d);
  if (at === null || now < at) return d;
  return { ...d, status: 'timeup', elapsed_ms: SESSION_MS, run_started_at: null, updated_at: iso(Math.max(at, ms(d.updated_at))) };
}

/** Text as the server keeps it: trimmed, on one line, at most max characters. */
export function clean(text: string, max: number): string {
  const line = text.replace(/\s+/g, ' ').trim();
  const chars = [...line];
  return chars.length <= max ? line : chars.slice(0, max).join('').trim();
}

/** What can happen to a day. */
export type DayAction =
  | { type: 'choose'; date: string; target: string; at: When }
  | { type: 'start'; date: string } // begins, resumes, or keeps going past thirty
  | { type: 'pause'; date: string }
  | { type: 'finish'; date: string } // done: at time up, past it, or early
  | { type: 'rollover'; date: string } // to the next day
  | { type: 'line'; date: string; line: string };

function newDay(date: string, target: string, at: When, now: number, rolledFrom: string | null = null): Day {
  return {
    date, target, at, status: 'set', elapsed_ms: 0, run_started_at: null,
    rolled_from: rolledFrom, completed_at: null, line: '', updated_at: iso(now),
  };
}

/** A run frozen: the time so far is banked. */
const frozen = (d: Day, now: number): Day => ({ ...d, elapsed_ms: elapsed(d, now), run_started_at: null });

/**
 * The days changed by action at now, given the days there are: empty when
 * it doesn't apply. Days are settled first, so a run that reached thirty
 * minutes is time up before anything else happens to it.
 */
export function reduce(days: Record<string, Day>, action: DayAction, now: number): Day[] {
  const date = action.date;
  const before = days[date];
  const day = before && settled(before, now);
  const settledChange = day && day !== before ? [day] : [];
  // Each change is newer than the last, even on a clock that stands still,
  // so the server (where the newest edit wins) always takes it.
  const change = (d: Day) => [{ ...d, updated_at: iso(Math.max(now, ms(d.updated_at) + 1)) }];

  let changed: Day[] = [];
  switch (action.type) {
    case 'choose': {
      const target = clean(action.target, MAX_TARGET_LENGTH);
      if (!target) break;
      if (!day) changed = [newDay(date, target, action.at, now)];
      else if (day.status === 'set' && (day.target !== target || day.at !== action.at))
        changed = change({ ...day, target, at: action.at, rolled_from: day.target === target ? day.rolled_from : null });
      break;
    }
    case 'start':
      if (day && (day.status === 'set' || day.status === 'paused' || day.status === 'timeup'))
        changed = change({ ...day, status: 'running', run_started_at: iso(now) });
      break;
    case 'pause':
      if (day?.status === 'running') changed = change({ ...frozen(day, now), status: 'paused' });
      break;
    case 'finish':
      if (day && isStarted(day.status)) changed = change({ ...frozen(day, now), status: 'done', completed_at: iso(now) });
      break;
    case 'rollover': {
      if (!day || !isOpen(day.status)) break;
      const to = addDays(date, 1);
      changed = change({ ...frozen(day, now), status: 'rolled' });
      if (!days[to]) changed.push(newDay(to, day.target, day.at, now, date));
      break;
    }
    case 'line': {
      const line = clean(action.line, MAX_LINE_LENGTH);
      if (day?.status === 'done' && day.line !== line) changed = change({ ...day, line });
      break;
    }
  }
  // A settled day that the action then left alone still changed.
  return changed.some((d) => d.date === date) ? changed : [...settledChange, ...changed];
}

/** Every running day that has reached thirty minutes by now, as time up. */
export function settle(days: Day[], now: number): Day[] {
  return days.map((d) => settled(d, now)).filter((d, i) => d !== days[i]);
}

/**
 * The day the main screen is about: a session still running from an earlier
 * day (it crossed midnight) wins; otherwise today's.
 */
export function current(days: Record<string, Day>, today: string): Day | undefined {
  const running = Object.values(days)
    .filter((d) => d.status === 'running' && d.date < today)
    .sort((a, b) => b.date.localeCompare(a.date))[0];
  return running ?? days[today];
}

/**
 * Things chosen before, newest first and each once, for one-tap reuse on hard
 * days: yesterday's unfinished one first, then the rest, newest first.
 */
export function recentTargets(days: Day[], today: string, limit = 6): string[] {
  const past = days.filter((d) => d.date < today).sort((a, b) => b.date.localeCompare(a.date));
  const seen = new Set<string>();
  const out: string[] = [];
  const first = past[0];
  if (first && first.date === addDays(today, -1) && isOpen(first.status)) {
    seen.add(first.target.toLowerCase());
    out.push(first.target);
  }
  for (const d of past) {
    if (out.length >= limit) break;
    if (d.status === 'rolled') continue;
    const k = d.target.toLowerCase();
    if (!seen.has(k)) {
      seen.add(k);
      out.push(d.target);
    }
  }
  return out.slice(0, limit);
}

// ---------- the thread ----------

/** A day in the month's thin bars. */
export type Mark =
  | { kind: 'done'; date: string; minutes: number }
  | { kind: 'gap'; date: string; today: boolean } // nothing done (yet): a dot
  | { kind: 'blank'; date: string }; // still to come, or before the first day

export type Entry =
  | { kind: 'lived'; day: Day } // a day done: its target and its line
  | { kind: 'today'; day: Day } // today, chosen and not done yet
  | { kind: 'gap'; from: string; to: string }; // days in a row with nothing done

export interface ThreadMonth {
  /** "2026-12". */
  month: string;
  /** Days done this month. */
  onPurpose: number;
  /** Days that count so far: from the first day ever (or the 1st) to yesterday, and today once it's done. */
  counted: number;
  /** One mark per day of the month, the 1st first. */
  marks: Mark[];
  /** Newest first. */
  entries: Entry[];
}

function daysInMonth(month: string): number {
  const [y, m] = month.split('-').map(Number);
  return new Date(Date.UTC(y, m, 0)).getUTCDate();
}

function previousMonth(month: string): string {
  const [y, m] = month.split('-').map(Number);
  return m === 1 ? `${y - 1}-12` : `${y}-${pad(m - 1)}`;
}

/**
 * The thread of days up to today, newest month first: a diary, a month at a
 * time. A day not done is a gap, and a gap is only a dot: no streaks, no
 * red, nothing to fail. Empty until the first day.
 */
export function thread(days: Day[], today: string): ThreadMonth[] {
  const byDate: Record<string, Day> = {};
  for (const d of days) if (d.date <= today) byDate[d.date] = d;
  const dates = Object.keys(byDate).sort();
  const first = dates[0];
  if (!first) return [];
  const todayDone = byDate[today]?.status === 'done';
  const out: ThreadMonth[] = [];
  for (let month = today.slice(0, 7); month >= first.slice(0, 7); month = previousMonth(month)) {
    const n = daysInMonth(month);
    const start = `${month}-01` < first ? first : `${month}-01`;
    const endOfMonth = `${month}-${pad(n)}`;
    const end = endOfMonth < today ? endOfMonth : today;
    const marks: Mark[] = [];
    for (let i = 1; i <= n; i++) {
      const date = `${month}-${pad(i)}`;
      const day = byDate[date];
      if (date < first || date > today) marks.push({ kind: 'blank', date });
      else if (day?.status === 'done') marks.push({ kind: 'done', date, minutes: Math.floor(day.elapsed_ms / 60_000) });
      else marks.push({ kind: 'gap', date, today: date === today });
    }
    let counted = 0;
    const entries: Entry[] = [];
    for (let date = end; date >= start; date = addDays(date, -1)) {
      if (date < today || todayDone) counted++;
      const day = byDate[date];
      if (day?.status === 'done') entries.push({ kind: 'lived', day });
      else if (date === today && day && isOpen(day.status)) entries.push({ kind: 'today', day });
      else if (date === today) continue; // today isn't a gap yet
      else {
        const last = entries[entries.length - 1];
        if (last?.kind === 'gap') last.from = date;
        else entries.push({ kind: 'gap', from: date, to: date });
      }
    }
    out.push({ month, onPurpose: marks.filter((m) => m.kind === 'done').length, counted, marks, entries });
  }
  return out;
}
