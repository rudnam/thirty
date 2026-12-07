// Settings kept in this browser, as the Android app keeps them on the phone:
// the clock times of the named moments, the appearance, and the day whose
// line was skipped (so it isn't asked again).
import { useSyncExternalStore } from 'react';
import { DEFAULT_MOMENTS, MOMENTS, type Moment, type Moments } from '../today/model';

export type Appearance = 'auto' | 'light' | 'dark';

export interface Prefs {
  moments: Moments;
  appearance: Appearance;
  /** The date whose line was skipped. */
  lineSkipped: string | null;
}

const storageKey = 'thirty:prefs';
const listeners = new Set<() => void>();

function read(): Prefs {
  let raw: Partial<Prefs> = {};
  try {
    raw = JSON.parse(localStorage.getItem(storageKey) ?? '{}');
  } catch {
    // Blocked or broken: the defaults.
  }
  const moments = { ...DEFAULT_MOMENTS };
  for (const m of MOMENTS) {
    const v = raw.moments?.[m];
    if (typeof v === 'string' && /^([01]\d|2[0-3]):[0-5]\d$/.test(v)) moments[m] = v;
  }
  const appearance = raw.appearance === 'light' || raw.appearance === 'dark' ? raw.appearance : 'auto';
  return { moments, appearance, lineSkipped: typeof raw.lineSkipped === 'string' ? raw.lineSkipped : null };
}

let prefs = read();
showAppearance();

function write(next: Partial<Prefs>) {
  prefs = { ...prefs, ...next };
  try {
    localStorage.setItem(storageKey, JSON.stringify(prefs));
  } catch {
    // Kept until the page closes.
  }
  showAppearance();
  listeners.forEach((f) => f());
}

/** Light or dark by the setting: styles.css reads data-theme, and follows the device without it. */
function showAppearance() {
  const root = document.documentElement;
  if (prefs.appearance === 'auto') delete root.dataset.theme;
  else root.dataset.theme = prefs.appearance;
}

export function usePrefs(): Prefs {
  return useSyncExternalStore(
    (f) => {
      listeners.add(f);
      return () => listeners.delete(f);
    },
    () => prefs,
  );
}

export function setMoment(moment: Moment, time: string) {
  write({ moments: { ...prefs.moments, [moment]: time } });
}

export function setAppearance(appearance: Appearance) {
  write({ appearance });
}

export function skipLine(date: string) {
  write({ lineSkipped: date });
}
