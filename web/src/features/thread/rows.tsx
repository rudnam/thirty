// A day in the thread, as the Android app draws it (core/ui, ThreadRows.kt):
// the date down the left edge; the line in the user's own words, in the
// reading serif, under what it was. A day not done is only a dot.
import { useState, type FormEvent } from 'react';
import type { Day } from '../../api';
import { t } from '../../i18n';
import { addDays, MAX_LINE_LENGTH } from '../today/model';
import { shortDate } from '../today/text';

/** A day lived. Without a line, what it was is the line. */
export function LivedRow({
  day,
  detail,
  highlighted,
  onSaveLine,
}: {
  day: Day;
  detail?: string | null;
  highlighted?: boolean;
  onSaveLine?: (date: string, line: string) => void;
}) {
  const [editing, setEditing] = useState(false);
  const [draft, setDraft] = useState(day.line);

  function startEdit() {
    setDraft(day.line);
    setEditing(true);
  }

  function save(e?: FormEvent) {
    e?.preventDefault();
    if (!onSaveLine) return;
    onSaveLine(day.date, draft);
    setEditing(false);
  }

  return (
    <li id={`day-${day.date}`} className={highlighted ? 'row-day row-highlight' : 'row-day'}>
      <span className="row-date">{shortDate(day.date)}</span>
      <div className="row-body">
        {editing ? (
          <>
            <span className="row-target">
              {day.target}
              {detail && <span className="row-detail"> · {detail}</span>}
            </span>
            <form className="inline-edit" onSubmit={save}>
              <textarea
                className="line-field words-field"
                aria-label={t('One line for today?')}
                placeholder={t('What you did, or what you noticed.')}
                rows={2}
                maxLength={MAX_LINE_LENGTH}
                value={draft}
                autoFocus
                onChange={(e) => setDraft(e.target.value.replace(/\n/g, ' ').slice(0, MAX_LINE_LENGTH))}
                onKeyDown={(e) => {
                  if (e.key === 'Escape') {
                    e.stopPropagation();
                    setEditing(false);
                  } else if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
                    e.preventDefault();
                    save();
                  }
                }}
              />
              <div className="inline-edit-actions">
                <button type="submit" className="quiet ink">
                  {t('Keep it')}
                </button>
                <button type="button" className="quiet" onClick={() => setEditing(false)}>
                  {t('Cancel')}
                </button>
              </div>
            </form>
          </>
        ) : day.line ? (
          <>
            <div className="row-head">
              <span className="row-target">
                {day.target}
                {detail && <span className="row-detail"> · {detail}</span>}
              </span>
              {onSaveLine && (
                <button type="button" className="row-edit-btn" onClick={startEdit} aria-label={t('Edit line')}>
                  {t('Edit')}
                </button>
              )}
            </div>
            <p className="words">{day.line}</p>
          </>
        ) : (
          <>
            <div className="row-head">
              <span className="row-target alone">{day.target}</span>
              {onSaveLine && (
                <button type="button" className="row-edit-btn" onClick={startEdit} aria-label={t('Add a line')}>
                  {t('Add a line')}
                </button>
              )}
            </div>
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
    <li id={`day-${to}`} className="row-day row-gap" aria-label={said}>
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
