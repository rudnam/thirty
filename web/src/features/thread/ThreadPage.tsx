// The thread: the days, read back like a diary, newest first. Each month
// says how many days were on purpose and draws them as thin bars; then each
// day, what it was and its line. A day not done is a dot. The Android app's
// Thread screen (android/feature/thread).
import { useEffect, useMemo, useState, type CSSProperties } from 'react';
import type { Day } from '../../api';
import { IconLink, icons } from '../../components/ui';
import { t, tn } from '../../i18n';
import { href, navigate } from '../../router';
import { dateOf, thread, type Entry, type Mark, type ThreadMonth } from '../today/model';
import { act, sync, useDays } from '../today/store';
import { minutesText, monthName, shortDate } from '../today/text';
import { GapRow, LivedRow } from './rows';

export function ThreadPage() {
  const { days, loaded } = useDays();
  const [searching, setSearching] = useState(false);
  const [query, setQuery] = useState('');
  const [highlighted, setHighlighted] = useState<string | null>(null);

  useEffect(() => void sync(), []); // what changed elsewhere since

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return;
      if (searching) {
        setSearching(false);
        setQuery('');
      } else {
        navigate('home');
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [searching]);

  const today = dateOf(Date.now());
  const months = useMemo(() => thread(Object.values(days), today), [days, today]);
  const thisYear = Number(today.slice(0, 4));
  const q = query.trim().toLowerCase();

  const visibleMonths = useMemo(() => {
    if (!q) return months;
    return months
      .map((m) => ({
        ...m,
        entries: m.entries.filter((e) => {
          if (e.kind === 'gap') return false;
          const d = e.day;
          return d.target.toLowerCase().includes(q) || d.line.toLowerCase().includes(q);
        }),
      }))
      .filter((m) => m.entries.length > 0);
  }, [months, q]);

  function jumpToDate(date: string) {
    const el = document.getElementById(`day-${date}`);
    if (!el) return;
    el.scrollIntoView({ behavior: 'smooth', block: 'center' });
    setHighlighted(date);
    setTimeout(() => setHighlighted((cur) => (cur === date ? null : cur)), 1500);
  }

  function saveLine(date: string, line: string) {
    act({ type: 'line', date, line });
  }

  return (
    <div className="frame thread-frame">
      <header className="bar thread-bar">
        <IconLink path={icons.back} label={t('Back')} href={href('home')} />
        {loaded && months.length > 0 && (
          <IconLink
            path={searching ? icons.close : icons.search}
            label={searching ? t('Cancel') : t('Search')}
            onClick={() => {
              setSearching((was) => !was);
              setQuery('');
            }}
          />
        )}
      </header>
      <main className="thread">
        {searching && (
          <div className="thread-search-wrap">
            <input
              type="search"
              className="thread-search"
              aria-label={t('Search the thread')}
              placeholder={t('Search the thread')}
              value={query}
              autoFocus
              onChange={(e) => setQuery(e.target.value)}
            />
          </div>
        )}
        {!loaded ? (
          <div className="skeleton" aria-busy="true" />
        ) : months.length === 0 ? (
          <div className="empty">
            <h1 className="title">{t('The thread starts today.')}</h1>
            <p className="muted">{t('Each day you do one thing on purpose leaves a line here, to read back later.')}</p>
          </div>
        ) : visibleMonths.length === 0 ? (
          <div className="empty">
            <p className="muted">{t('Nothing matches.')}</p>
          </div>
        ) : (
          <>
            <h1 className="sr-only">{t('The thread')}</h1>
            {visibleMonths.map((m) => (
              <Month
                key={m.month}
                month={m}
                thisYear={thisYear}
                days={days}
                filtered={Boolean(q)}
                highlighted={highlighted}
                onJump={jumpToDate}
                onSaveLine={saveLine}
              />
            ))}
          </>
        )}
      </main>
    </div>
  );
}

function Month({
  month,
  thisYear,
  days,
  filtered,
  highlighted,
  onJump,
  onSaveLine,
}: {
  month: ThreadMonth;
  thisYear: number;
  days: Record<string, Day>;
  filtered: boolean;
  highlighted: string | null;
  onJump: (date: string) => void;
  onSaveLine: (date: string, line: string) => void;
}) {
  return (
    <section className="month" aria-labelledby={`m-${month.month}`}>
      <h2 className="month-name" id={`m-${month.month}`}>
        {monthName(month.month, thisYear)}
      </h2>
      <p className="month-count">
        {tn(month.counted, '{n} of {total} day on purpose', '{n} of {total} days on purpose', {
          n: month.onPurpose,
          total: month.counted,
        })}
      </p>
      {!filtered && <Bars marks={month.marks} days={days} onJump={onJump} />}
      <ol className="days">
        {month.entries.map((e: Entry) => {
          if (e.kind === 'lived')
            return (
              <LivedRow
                key={e.day.date}
                day={e.day}
                detail={e.day.elapsed_ms > 31 * 60_000 ? minutesText(Math.floor(e.day.elapsed_ms / 60_000)) : null}
                highlighted={highlighted === e.day.date}
                onSaveLine={onSaveLine}
              />
            );
          if (e.kind === 'gap') return <GapRow key={`gap-${e.to}`} from={e.from} to={e.to} />;
          return (
            <li key="today" id={`day-${e.day.date}`} className="row-day">
              <span className="row-date ember-text">{t('Today')}</span>
              <div className="row-body">
                <span className="row-target alone muted">{e.day.target}</span>
              </div>
            </li>
          );
        })}
      </ol>
    </section>
  );
}

/**
 * The month as thin bars, one a day: a done day stands as tall as the time
 * it took (thirty minutes, half; an hour or more, all of it); a day not done
 * is a dot; days to come are nothing.
 */
function Bars({ marks, days, onJump }: { marks: Mark[]; days: Record<string, Day>; onJump: (date: string) => void }) {
  const [active, setActive] = useState<Mark | null>(null);

  function captionOf(m: Mark): string {
    const day = days[m.date];
    const date = shortDate(m.date);
    if (m.kind === 'done') {
      const target = day?.target ? ` · ${day.target}` : '';
      return `${date}${target} · ${minutesText(Math.max(1, m.minutes))}`;
    }
    if (m.kind === 'gap') {
      if (m.today && day?.target) return `${t('Today')} · ${day.target}`;
      return m.today ? t('Today') : date;
    }
    return '';
  }

  return (
    <div onMouseLeave={() => setActive(null)}>
      <div className="bars" role="img" aria-label={t('Each day of the month as a bar, as tall as the time it took')}>
        {marks.map((m, i) => {
          if (m.kind === 'blank') return <span key={m.date} className="bar-slot" />;
          const isSelected = active?.date === m.date;
          return (
            <button
              key={m.date}
              type="button"
              className={isSelected ? 'bar-slot active' : 'bar-slot'}
              aria-label={captionOf(m)}
              onMouseEnter={() => setActive(m)}
              onFocus={() => setActive(m)}
              onBlur={() => setActive((cur) => (cur?.date === m.date ? null : cur))}
              onClick={() => onJump(m.date)}
            >
              {m.kind === 'done' && (
                <span
                  className="bar-done"
                  style={{ '--i': i, height: `${Math.min(1, (0.5 * Math.min(60, Math.max(5, m.minutes))) / 30) * 100}%` } as CSSProperties}
                />
              )}
              {m.kind === 'gap' && <span className={m.today ? 'bar-dot today' : 'bar-dot'} />}
            </button>
          );
        })}
      </div>
      {active && <p className="bars-caption">{captionOf(active)}</p>}
    </div>
  );
}
