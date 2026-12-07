// The thread: the days, read back like a diary, newest first. Each month
// says how many days were on purpose and draws them as thin bars; then each
// day, what it was and its line. A day not done is a dot. The Android app's
// Thread screen (android/feature/thread).
import { useEffect } from 'react';
import { IconLink, icons } from '../../components/ui';
import { t, tn } from '../../i18n';
import { href } from '../../router';
import { dateOf, thread, type Mark, type ThreadMonth } from '../today/model';
import { sync, useDays } from '../today/store';
import { minutesText, monthName } from '../today/text';
import { GapRow, LivedRow } from './rows';

export function ThreadPage() {
  const { days, loaded } = useDays();
  useEffect(() => void sync(), []); // what changed elsewhere since
  const today = dateOf(Date.now());
  const months = thread(Object.values(days), today);
  const thisYear = Number(today.slice(0, 4));
  return (
    <div className="frame thread-frame">
      <header className="bar">
        <IconLink path={icons.back} label={t('Back')} href={href('home')} />
      </header>
      <main className="thread">
        {!loaded ? (
          <div className="skeleton" aria-busy="true" />
        ) : months.length === 0 ? (
          <div className="empty">
            <h1 className="title">{t('The thread starts today.')}</h1>
            <p className="muted">{t('Each day you do one thing on purpose leaves a line here, to read back later.')}</p>
          </div>
        ) : (
          <>
            <h1 className="sr-only">{t('The thread')}</h1>
            {months.map((m) => (
              <Month key={m.month} month={m} thisYear={thisYear} />
            ))}
          </>
        )}
      </main>
    </div>
  );
}

function Month({ month, thisYear }: { month: ThreadMonth; thisYear: number }) {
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
      <Bars marks={month.marks} />
      <ol className="days">
        {month.entries.map((e) => {
          if (e.kind === 'lived')
            return (
              <LivedRow key={e.day.date} day={e.day} detail={e.day.elapsed_ms > 31 * 60_000 ? minutesText(Math.floor(e.day.elapsed_ms / 60_000)) : null} />
            );
          if (e.kind === 'gap') return <GapRow key={`gap-${e.to}`} from={e.from} to={e.to} />;
          return (
            <li key="today" className="row-day">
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
function Bars({ marks }: { marks: Mark[] }) {
  return (
    <div className="bars" role="img" aria-label={t('Each day of the month as a bar, as tall as the time it took')}>
      {marks.map((m) => (
        <span key={m.date} className="bar-slot">
          {m.kind === 'done' && <span className="bar-done" style={{ height: `${Math.min(1, (0.5 * Math.min(60, Math.max(5, m.minutes))) / 30) * 100}%` }} />}
          {m.kind === 'gap' && <span className={m.today ? 'bar-dot today' : 'bar-dot'} />}
        </span>
      ))}
    </div>
  );
}
