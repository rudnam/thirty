// Dates, times and durations as Thirty writes them, in English and Japanese
// (the Android app's DayText, android/core/ui).
import { t, type Key } from '../../i18n';
import { language, locale } from '../../language';
import { isMoment, whenTime, type Moment, type Moments, type When } from './model';

const ja = () => language() === 'ja';
const utc = (date: string) => new Date(`${date}T00:00:00Z`);
const fmt = (date: string, lang: string, options: Intl.DateTimeFormatOptions) =>
  new Intl.DateTimeFormat(lang, { timeZone: 'UTC', ...options }).format(utc(date));

/** "Sunday, December 6" (12月6日 日曜日): the top of the day. */
export function longDate(date: string): string {
  if (ja()) {
    const [, m, d] = date.split('-').map(Number);
    return `${m}月${d}日 ${fmt(date, 'ja-JP', { weekday: 'long' })}`;
  }
  return fmt(date, 'en-US', { weekday: 'long', month: 'long', day: 'numeric' });
}

/** "Sun 6" (6 日): a day in the thread. */
export function shortDate(date: string): string {
  const day = Number(date.slice(8, 10));
  return ja() ? `${day} ${fmt(date, 'ja-JP', { weekday: 'short' })}` : `${fmt(date, 'en-US', { weekday: 'short' })} ${day}`;
}

/** "November" (11月), with the year when it isn't this one. */
export function monthName(month: string, thisYear: number): string {
  const [y, m] = month.split('-').map(Number);
  const withYear = y !== thisYear;
  if (ja()) return withYear ? `${y}年${m}月` : `${m}月`;
  return fmt(`${month}-01`, 'en-US', withYear ? { month: 'long', year: 'numeric' } : { month: 'long' });
}

/** Whether this browser's English writes times in 24 hours (en-GB does); Japanese always does. */
export function is24Hour(): boolean {
  if (ja()) return true;
  try {
    const cycle = new Intl.DateTimeFormat(locale(), { hour: 'numeric' }).resolvedOptions().hourCycle;
    return cycle === 'h23' || cycle === 'h24';
  } catch {
    return false;
  }
}

/** "7:30 pm" or "19:30". */
export function clockTime(time: string): string {
  const [h, m] = time.split(':').map(Number);
  if (is24Hour()) return `${h}:${String(m).padStart(2, '0')}`;
  return `${h % 12 || 12}:${String(m).padStart(2, '0')} ${h < 12 ? 'am' : 'pm'}`;
}

const pad = (n: number) => String(n).padStart(2, '0');

/** "24:10": minutes and seconds, rounding up so a fresh run reads 30:00 and the last second 00:01. */
export function clock(ms: number): string {
  const s = Math.floor((Math.max(0, ms) + 999) / 1000);
  return `${pad(Math.floor(s / 60))}:${pad(s % 60)}`;
}

/** "34:12" counting up: past thirty, the time spent. */
export function clockUp(ms: number): string {
  const s = Math.floor(Math.max(0, ms) / 1000);
  return s >= 3600 ? `${Math.floor(s / 3600)}:${pad(Math.floor(s / 60) % 60)}:${pad(s % 60)}` : `${pad(Math.floor(s / 60))}:${pad(s % 60)}`;
}

const momentKeys: Record<Moment, Key> = {
  before_work: 'Before work',
  lunch: 'Lunch',
  after_work: 'After work',
  before_bed: 'Before bed',
};

export function momentName(moment: Moment): string {
  return t(momentKeys[moment]);
}

/** "After work · 6:00 pm", "7:30 pm", or null for any time. */
export function whenText(at: When, moments: Moments): string | null {
  const time = whenTime(at, moments);
  if (time === null) return null;
  return isMoment(at) ? t('{moment} · {time}', { moment: momentName(at), time: clockTime(time) }) : clockTime(time);
}

/** "In 2 h 20 min", "In 5 min", "In a minute". */
export function inDuration(ms: number): string {
  const minutes = Math.floor((Math.ceil(ms / 1000) + 59) / 60);
  if (minutes <= 1) return t('In a minute');
  if (minutes < 60) return t('In {n} min', { n: minutes });
  if (minutes % 60 === 0) return t('In {h} h', { h: minutes / 60 });
  return t('In {h} h {m} min', { h: Math.floor(minutes / 60), m: minutes % 60 });
}

/** "34 min", "1 h 12 min". */
export function minutesText(minutes: number): string {
  if (minutes < 60) return t('{n} min', { n: minutes });
  if (minutes % 60 === 0) return t('{h} h', { h: minutes / 60 });
  return t('{h} h {m} min', { h: Math.floor(minutes / 60), m: minutes % 60 });
}
