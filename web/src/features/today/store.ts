// The days, kept in this browser and synced with the server. Every change
// happens here first (so the timer and the screens never wait for the
// network), is saved to localStorage, and is sent as a whole day; the
// server keeps the newest edit, and answers with the day it kept. On load,
// and when the page comes back into view, it asks for what changed since.
import { useSyncExternalStore } from 'react';
import { api, ApiError, errorMessage, type Day } from '../../api';
import { reduce, settle, type DayAction } from './model';

/** Why the last sync didn't work: a refusal's message, or 'offline'. */
export type Problem = { kind: 'offline' } | { kind: 'refused'; message: string };

export interface DaysState {
  /** By date. */
  days: Record<string, Day>;
  /** The first answer from the server (or the browser's copy) is in. */
  loaded: boolean;
  problem: Problem | null;
}

interface Saved {
  days: Record<string, Day>;
  cursor: number;
  /** Dates changed here and not yet stored by the server. */
  pending: string[];
}

const empty: DaysState = { days: {}, loaded: false, problem: null };

let key = '';
let saved: Saved = { days: {}, cursor: 0, pending: [] };
let state: DaysState = empty;
const listeners = new Set<() => void>();

function publish(next: Partial<DaysState>) {
  state = { ...state, ...next };
  listeners.forEach((f) => f());
}

function persist() {
  try {
    localStorage.setItem(key, JSON.stringify(saved));
  } catch {
    // Full or blocked: the server still has everything that was sent.
  }
}

const newer = (a: Day, b: Day | undefined) => !b || Date.parse(a.updated_at) > Date.parse(b.updated_at);

/**
 * Opens the days of the signed-in account (its email names its copy here),
 * and syncs. A demo has no email, and each is a new account: it starts from
 * the server's copy.
 */
export function openDays(account: string, demo = false) {
  key = demo ? 'thirty:days:demo' : `thirty:days:${account}`;
  saved = { days: {}, cursor: 0, pending: [] };
  try {
    const raw = demo ? null : localStorage.getItem(key);
    if (demo) localStorage.removeItem(key);
    if (raw) saved = { ...saved, ...JSON.parse(raw) };
  } catch {
    // Unreadable: start from the server's copy.
  }
  const has = Object.keys(saved.days).length > 0;
  state = { days: saved.days, loaded: has, problem: null };
  listeners.forEach((f) => f());
  void sync();
}

/** Forgets this browser's copy (on signing out), so the next person starts clean. */
export function closeDays() {
  try {
    if (key) localStorage.removeItem(key);
  } catch {
    // Nothing to do.
  }
  key = '';
  saved = { days: {}, cursor: 0, pending: [] };
  state = empty;
  listeners.forEach((f) => f());
}

function apply(changed: Day[], from: 'here' | 'server') {
  if (!changed.length) return;
  const days = { ...saved.days };
  const pending = new Set(saved.pending);
  for (const d of changed) {
    days[d.date] = d;
    if (from === 'here') pending.add(d.date);
  }
  saved = { ...saved, days, pending: [...pending] };
  persist();
  publish({ days });
}

/** Does action at now (Date.now() unless given), and sends what changed. */
export function act(action: DayAction, now = Date.now()) {
  if (!key) return;
  apply(reduce(saved.days, action, now), 'here');
  void flush();
}

/** A run that reached thirty minutes becomes time up. */
export function settleDays(now = Date.now()) {
  if (!key) return;
  const changed = settle(Object.values(saved.days), now);
  if (changed.length) {
    apply(changed, 'here');
    void flush();
  }
}

let syncing: Promise<void> | null = null;

/** Fetches what changed on the server, then sends what changed here. */
export function sync(): Promise<void> {
  if (!key) return Promise.resolve();
  if (syncing) return syncing;
  const run = (async () => {
    await Promise.resolve(); // so the finally below runs after `syncing` is set
    const forKey = key;
    try {
      const page = await api.days(saved.cursor);
      if (forKey !== key) return;
      const days = { ...saved.days };
      for (const d of page.days) {
        // A change made here and not yet sent stays, if it's the newer one.
        if (!saved.pending.includes(d.date) || newer(d, days[d.date]) || !days[d.date]) days[d.date] = d;
      }
      saved = { ...saved, days, cursor: page.cursor };
      persist();
      publish({ days, loaded: true, problem: null });
      settleDays();
    } catch (err) {
      if (forKey === key) publish({ loaded: true, problem: problemOf(err) });
    } finally {
      syncing = null;
    }
    await flush();
  })();
  syncing = run;
  return run;
}

function problemOf(err: unknown): Problem {
  return err instanceof ApiError ? { kind: 'refused', message: errorMessage(err) } : { kind: 'offline' };
}

let flushing: Promise<void> | null = null;

/** Sends every day changed here, one at a time, until none is left. */
function flush(): Promise<void> {
  if (flushing) return flushing;
  const run = (async () => {
    await Promise.resolve(); // so the finally below runs after `flushing` is set
    try {
      while (key && saved.pending.length) {
        const forKey = key;
        const date = saved.pending[0];
        const sent = saved.days[date];
        let stored: Day | null = null;
        try {
          stored = await api.putDay(sent);
        } catch (err) {
          if (forKey !== key) return;
          if (err instanceof ApiError && err.status === 401) return; // signed out elsewhere
          publish({ problem: problemOf(err) });
          // A refusal won't change by sending again: let it go. Offline, try later.
          if (err instanceof ApiError && err.status < 500) {
            saved = { ...saved, pending: saved.pending.filter((p) => p !== date) };
            persist();
            continue;
          }
          return;
        }
        if (forKey !== key) return;
        const now = saved.days[date];
        const changedSince = now !== sent;
        const days = { ...saved.days };
        // The server's answer is the day to keep, unless it changed here meanwhile.
        if (!changedSince || newer(stored, now)) days[date] = stored;
        saved = { ...saved, days, pending: changedSince && !newer(stored, now) ? saved.pending : saved.pending.filter((p) => p !== date) };
        persist();
        publish({ days, problem: null });
      }
    } finally {
      flushing = null;
    }
  })();
  flushing = run;
  return run;
}

function subscribe(f: () => void) {
  listeners.add(f);
  return () => listeners.delete(f);
}

/** The days; the component re-renders when they change. */
export function useDays(): DaysState {
  return useSyncExternalStore(subscribe, () => state);
}

// Back online, or back to the page: catch up.
addEventListener('online', () => void sync());
document.addEventListener('visibilitychange', () => {
  if (document.visibilityState === 'visible') void sync();
});
