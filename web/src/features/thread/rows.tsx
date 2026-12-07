// A day in the thread, as the Android app draws it (core/ui, ThreadRows.kt):
// the date down the left edge; the line in the user's own words, in the
// reading serif, under what it was. A day not done is only a dot.
import type { Day } from '../../api';
import { addDays } from '../today/model';
import { shortDate } from '../today/text';

/** A day lived. Without a line, what it was is the line. */
export function LivedRow({ day, detail }: { day: Day; detail?: string | null }) {
  return (
    <li className="row-day">
      <span className="row-date">{shortDate(day.date)}</span>
      <div className="row-body">
        {day.line ? (
          <>
            <span className="row-target">
              {day.target}
              {detail && <span className="row-detail"> · {detail}</span>}
            </span>
            <p className="words">{day.line}</p>
          </>
        ) : (
          <>
            <span className="row-target alone">{day.target}</span>
            {detail && <span className="row-target">{detail}</span>}
          </>
        )}
      </div>
    </li>
  );
}

/** Days with nothing done, from the earliest to the newest: the newest date, and a dot for each day. */
export function GapRow({ from, to }: { from: string; to: string }) {
  let count = 0;
  for (let d = from; d <= to && count < 14; d = addDays(d, 1)) count++;
  const said = from === to ? shortDate(to) : `${shortDate(from)} – ${shortDate(to)}`;
  return (
    <li className="row-day row-gap" aria-label={said}>
      <span className="row-date" aria-hidden="true">
        {shortDate(to)}
      </span>
      <span className="gap-dots" aria-hidden="true">
        {Array.from({ length: count }, (_, i) => (
          <span key={i} className="gap-dot" />
        ))}
      </span>
    </li>
  );
}
