// The day: choosing what and when, the chosen thing waiting, the half hour,
// the one line, and the calm after. The Android app's Today screen
// (android/feature/today), moment for moment and word for word.
import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react';
import type { Day } from '../../api';
import { Chip, EmberDot, Hairline, IconLink, icons, Primary, Quiet } from '../../components/ui';
import { t, tn } from '../../i18n';
import { href } from '../../router';
import { skipLine, usePrefs } from '../settings/prefs';
import { GapRow, LivedRow } from '../thread/rows';
import {
  addDays, atTime, current, dateOf, elapsed, isStarted, MAX_LINE_LENGTH, MAX_TARGET_LENGTH, MOMENTS, pastFloor,
  recentTargets, remaining, SESSION_MS, settled, thread, whenTime, type Moments, type When,
} from './model';
import { act, settleDays, sync, useDays, type Problem } from './store';
import { notifyTimeUp, playTimeUpChime } from './chime';
import { clock, clockTime, clockUp, inDuration, longDate, momentName, whenText } from './text';

/** The time now, ticking every `every` ms. */
function useNow(every: number): number {
  const [now, setNow] = useState(Date.now);
  useEffect(() => {
    setNow(Date.now());
    const id = setInterval(() => setNow(Date.now()), every);
    return () => clearInterval(id);
  }, [every]);
  return now;
}

type Screen = 'loading' | 'what' | 'when' | 'chosen' | 'session' | 'line' | 'finished' | 'moved';

export function TodayPage({ banners }: { banners?: ReactNode }) {
  const { days, loaded, problem } = useDays();
  const prefs = usePrefs();
  useEffect(() => void sync(), []); // what changed elsewhere since
  const [draft, setDraft] = useState('');
  const [draftAt, setDraftAt] = useState<When>('');
  const [askingWhen, setAskingWhen] = useState(false);
  const [changing, setChanging] = useState(false);
  const [lineDraft, setLineDraft] = useState('');
  const [editingLine, setEditingLine] = useState(false);

  const stored = current(days, dateOf(Date.now()));
  const running = stored?.status === 'running';
  const now = useNow(running ? 250 : 15_000);
  const today = dateOf(now);
  const found = current(days, today);
  const day = found && settled(found, now);

  // A run that reaches thirty minutes is time up, here and on the server.
  useEffect(() => {
    if (found && day !== found) settleDays(now);
  }, [found, day, now]);

  // Chime softly once when a running session transitions to timeup.
  const prevStatus = useRef<string | undefined>(undefined);
  useEffect(() => {
    const status = day?.status;
    if (prevStatus.current === 'running' && status === 'timeup' && day) {
      playTimeUpChime();
      notifyTimeUp(day.target, t('Thirty minutes. Finish here, or keep going.'));
    }
    prevStatus.current = status;
  }, [day]);

  let screen: Screen;
  if (!loaded) screen = 'loading';
  else if (!day || changing) screen = askingWhen ? 'when' : 'what';
  else if (day.status === 'set') screen = 'chosen';
  else if (isStarted(day.status)) screen = 'session';
  else if (day.status === 'done') screen = editingLine || (!day.line && prefs.lineSkipped !== day.date) ? 'line' : 'finished';
  else screen = 'moved';

  const list = Object.values(days);
  const date = day?.date ?? today;

  function resetChoosing() {
    setDraft('');
    setDraftAt('');
    setAskingWhen(false);
    setChanging(false);
  }

  const choosing = {
    draft,
    draftAt,
    changing,
    setDraft: (s: string) => setDraft(s.replace(/\n/g, ' ').slice(0, MAX_TARGET_LENGTH)),
    again: (target: string) => {
      setDraft(target);
      setAskingWhen(true);
    },
    askWhen: () => draft.trim() && setAskingWhen(true),
    pickWhen: (at: When) => setDraftAt((was) => (was === at ? '' : at)),
    back: () => (askingWhen ? setAskingWhen(false) : resetChoosing()),
    choose: () => {
      if (!draft.trim()) return;
      act({ type: 'choose', date: changing ? date : today, target: draft, at: draftAt });
      resetChoosing();
    },
  };

  const recent = [5, 4, 3, 2, 1].map((n) => addDays(today, -n)).map((d) => ({ date: d, day: days[d] }));

  switch (screen) {
    case 'loading':
      return <div className="frame" aria-busy="true" />;
    case 'what':
      return (
        <What
          today={today}
          now={now}
          chosenBefore={changing ? [] : recentTargets(list, today)}
          problem={problem}
          banners={banners}
          {...choosing}
        />
      );
    case 'when':
      return <WhenStep today={today} moments={prefs.moments} {...choosing} />;
    case 'chosen':
      return (
        <Chosen
          day={day!}
          today={today}
          now={now}
          moments={prefs.moments}
          recent={recent}
          problem={problem}
          banners={banners}
          onChange={() => {
            setDraft(day!.target);
            setDraftAt(day!.at);
            setAskingWhen(false);
            setChanging(true);
          }}
        />
      );
    case 'session':
      return <Session day={day!} today={today} now={now} />;
    case 'line':
      return (
        <Line
          day={day!}
          today={today}
          draft={lineDraft}
          editing={editingLine}
          setDraft={(s) => setLineDraft(s.replace(/\n/g, ' ').slice(0, MAX_LINE_LENGTH))}
          keep={() => {
            if (!lineDraft.trim()) return;
            act({ type: 'line', date: day!.date, line: lineDraft });
            setLineDraft('');
            setEditingLine(false);
          }}
          skip={() => {
            if (editingLine) {
              setEditingLine(false);
              setLineDraft('');
            } else skipLine(day!.date);
          }}
        />
      );
    case 'finished': {
      const month = thread(list, today)[0];
      return (
        <Finished
          day={day!}
          today={today}
          recent={recent}
          onPurpose={month?.onPurpose ?? 0}
          counted={month?.counted ?? 0}
          onEditLine={() => {
            setLineDraft(day!.line);
            setEditingLine(true);
          }}
        />
      );
    }
    case 'moved':
      return <Moved day={day!} today={today} />;
  }
}

// ---------- the frame every moment shares ----------

/** The date on the left; the thread and the settings on the right. */
function DateBar({ today }: { today: string }) {
  return (
    <header className="bar">
      <span className="eyebrow bar-date">{longDate(today)}</span>
      <IconLink path={icons.thread} label={t('The thread')} href={href('thread')} />
      <IconLink path={icons.settings} label={t('Settings')} href={href('settings')} />
    </header>
  );
}

/** A way back on the left, and the date. */
function BackBar({ today, onBack, close }: { today: string; onBack: () => void; close?: boolean }) {
  return (
    <header className="bar">
      <IconLink path={close ? icons.close : icons.back} label={close ? t('Cancel') : t('Back')} onClick={onBack} />
      <span className="eyebrow bar-date">{longDate(today)}</span>
    </header>
  );
}

function Frame({ bar, children, className = '' }: { bar: ReactNode; children: ReactNode; className?: string }) {
  return (
    <div className={`frame ${className}`}>
      {bar}
      <main className="frame-body">{children}</main>
    </div>
  );
}

function ProblemText({ problem }: { problem: Problem | null }) {
  if (!problem) return null;
  return (
    <p role="alert" className="hint faint problem">
      {problem.kind === 'offline' ? t('Couldn’t reach the server. Check the connection and try again.') : problem.message}
    </p>
  );
}

/** The days before today, oldest at the top fading into the paper, so the morning starts under yesterday. */
function RecentThread({ recent }: { recent: { date: string; day?: Day }[] }) {
  const first = recent.findIndex((r) => r.day?.status === 'done');
  if (first < 0) return null;
  return (
    <ol className="recent" aria-label={t('The thread')}>
      {recent.slice(first).map(({ date, day }) =>
        day?.status === 'done' ? <LivedRow key={date} day={day} /> : <GapRow key={date} from={date} to={date} />,
      )}
    </ol>
  );
}

function minutesOnPurpose(day: Day): string {
  const n = Math.max(1, Math.floor(day.elapsed_ms / 60_000));
  return tn(n, '{n} minute, on purpose', '{n} minutes, on purpose');
}

// ---------- choosing ----------

interface Choosing {
  draft: string;
  draftAt: When;
  changing: boolean;
  setDraft: (s: string) => void;
  again: (target: string) => void;
  askWhen: () => void;
  pickWhen: (at: When) => void;
  back: () => void;
  choose: () => void;
}

function What(props: Choosing & { today: string; now: number; chosenBefore: string[]; problem: Problem | null; banners?: ReactNode }) {
  const { today, now, draft, changing, chosenBefore: again, problem, banners } = props;
  const hour = new Date(now).getHours();
  const greeting = changing
    ? t('Something else today')
    : hour < 12 ? t('Good morning') : hour < 18 ? t('Good afternoon') : t('Good evening');
  function submit(e: FormEvent) {
    e.preventDefault();
    props.askWhen();
  }
  return (
    <Frame bar={changing ? <BackBar today={today} onBack={props.back} close /> : <DateBar today={today} />}>
      <form key="what" className="moment" onSubmit={submit}>
        {banners}
        <div className="moment-top" />
        <p className="eyebrow">{greeting}</p>
        <h1 className="display" id="what-question">
          {t('What will you do on purpose today?')}
        </h1>
        <input
          className="line-field what-field"
          aria-labelledby="what-question"
          placeholder={t('One thing. Small is fine.')}
          value={draft}
          maxLength={MAX_TARGET_LENGTH}
          autoComplete="off"
          enterKeyHint="next"
          autoFocus={!again.length}
          onChange={(e) => props.setDraft(e.target.value)}
        />
        {draft.length > 110 && (
          <p className="char-count" aria-live="polite">
            {draft.length} / {MAX_TARGET_LENGTH}
          </p>
        )}
        {again.length > 0 && (
          <section className="again" aria-labelledby="again-label">
            <p className="eyebrow" id="again-label">
              {t('Again')}
            </p>
            <div className="chips">
              {again.map((target) => (
                <Chip key={target} onClick={() => props.again(target)}>
                  {target}
                </Chip>
              ))}
            </div>
            <p className="hint faint">{t('One tap is enough on a hard day.')}</p>
          </section>
        )}
        <ProblemText problem={problem} />
        <div className="moment-bottom" />
        <Primary type="submit" disabled={!draft.trim()}>
          {t('Next: when')}
        </Primary>
      </form>
    </Frame>
  );
}

function WhenStep(props: Choosing & { today: string; moments: Moments }) {
  const { today, moments, draft, draftAt } = props;
  const [picking, setPicking] = useState(false);
  const picked = draftAt && !MOMENTS.includes(draftAt as never) ? draftAt : null;
  const [time, setTime] = useState(picked ?? '19:30');
  const label = whenText(draftAt, moments);
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && !picking) props.back();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [picking, props]);
  return (
    <Frame bar={<BackBar today={today} onBack={props.back} />}>
      <div key="when" className="moment">
        <div className="moment-top" />
        <p className="eyebrow">{draft.trim()}</p>
        <h1 className="display">{t('When?')}</h1>
        <div className="chips when-chips">
          {MOMENTS.map((m) => (
            <Chip key={m} selected={draftAt === m} detail={clockTime(moments[m])} onClick={() => props.pickWhen(m)}>
              {momentName(m)}
            </Chip>
          ))}
          <Chip selected={picked !== null} onClick={() => setPicking((p) => !p)}>
            {picked ? clockTime(picked) : t('Pick a time')}
          </Chip>
        </div>
        {picking && (
          <form
            className="time-pick"
            onSubmit={(e) => {
              e.preventDefault();
              if (!time) return;
              setPicking(false);
              if (draftAt !== time) props.pickWhen(time);
            }}
          >
            <input type="time" aria-label={t('Time')} value={time} required onChange={(e) => setTime(e.target.value)} />
            <button type="submit" className="secondary">
              {t('OK')}
            </button>
            <Quiet onClick={() => setPicking(false)}>{t('Cancel')}</Quiet>
          </form>
        )}
        <p className="hint">{draftAt ? t('I’ll stay quiet until then.') : t('Or leave it open. Any time today counts.')}</p>
        <div className="moment-bottom" />
        <Primary onClick={props.choose}>{label ? t('Set for {when}', { when: label }) : t('Any time today')}</Primary>
      </div>
    </Frame>
  );
}

// ---------- chosen, waiting ----------

function Chosen({
  day, today, now, moments, recent, problem, banners, onChange,
}: {
  day: Day; today: string; now: number; moments: Moments; recent: { date: string; day?: Day }[];
  problem: Problem | null; banners?: ReactNode; onChange: () => void;
}) {
  const time = whenTime(day.at, moments);
  const label = whenText(day.at, moments);
  const at = time ? atTime(day.date, time) : null;
  return (
    <Frame bar={<DateBar today={today} />}>
      <div key="chosen" className="moment">
        {banners}
        <div className="recent-area">
          <RecentThread recent={recent} />
        </div>
        <p className="eyebrow">{day.rolled_from ? t('Today, carried over from yesterday') : t('Today, on purpose')}</p>
        <h1 className="display">{day.target}</h1>
        {label && (
          <p className="when-line">
            <span>{label}</span>
            {at !== null && at > now && (
              <>
                <span className="faint" aria-hidden="true">
                  {'  ·  '}
                </span>
                <span className="ember-text">{inDuration(at - now)}</span>
              </>
            )}
          </p>
        )}
        <div className="actions">
          <Primary onClick={() => act({ type: 'start', date: day.date })} trailing={t('30 min')}>
            {t('Begin')}
          </Primary>
          <div className="quiet-row">
            <Quiet onClick={onChange}>{t('Change')}</Quiet>
            <Quiet onClick={() => act({ type: 'rollover', date: day.date })}>{t('Move to tomorrow')}</Quiet>
          </div>
          <ProblemText problem={problem} />
        </div>
      </div>
    </Frame>
  );
}

// ---------- the half hour ----------

/** The session is dark whatever the theme: quiet, nothing but the time and one hairline. */
function Session({ day, today, now }: { day: Day; today: string; now: number }) {
  const running = day.status === 'running';
  const paused = day.status === 'paused';
  const up = day.status === 'timeup';
  const past = pastFloor(day) && !up;
  const spent = elapsed(day, now);
  const left = remaining(day, now);
  const timer = up ? clock(SESSION_MS) : past ? clockUp(spent) : clock(left);
  const date = day.date;

  // The whole page goes dark, the bars of the browser too.
  useEffect(() => {
    const root = document.documentElement;
    root.dataset.session = '';
    const metas = [...document.querySelectorAll<HTMLMetaElement>('meta[name="theme-color"]')];
    const was = metas.map((m) => m.content);
    metas.forEach((m) => (m.content = '#0B0B0C'));
    return () => {
      delete root.dataset.session;
      metas.forEach((m, i) => (m.content = was[i]));
    };
  }, []);

  // The tab says the time, so a glance at it is enough.
  const title = useRef(document.title);
  useEffect(() => {
    document.title = running ? `${timer} · ${day.target}` : title.current;
  }, [running, timer, day.target]);
  useEffect(() => () => void (document.title = title.current), []);

  // Keep the screen awake while the half hour runs.
  useEffect(() => {
    if (!running || !('wakeLock' in navigator)) return;
    let lock: WakeLockSentinel | null = null;
    let cancelled = false;
    const acquire = () => {
      if (cancelled || document.visibilityState !== 'visible') return;
      navigator.wakeLock
        .request('screen')
        .then((s) => {
          if (cancelled) void s.release().catch(() => {});
          else lock = s;
        })
        .catch(() => {});
    };
    acquire();
    const onVis = () => {
      if (document.visibilityState === 'visible') acquire();
    };
    document.addEventListener('visibilitychange', onVis);
    return () => {
      cancelled = true;
      document.removeEventListener('visibilitychange', onVis);
      void lock?.release().catch(() => {});
    };
  }, [running]);

  // Space toggles pause / resume when focus isn't on a button or field.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.code !== 'Space' || e.repeat) return;
      const tag = (e.target as HTMLElement | null)?.tagName;
      if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT' || tag === 'BUTTON' || tag === 'A') return;
      if (running) {
        e.preventDefault();
        act({ type: 'pause', date });
      } else if (paused) {
        e.preventDefault();
        act({ type: 'start', date });
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [running, paused, date]);

  let main: { label: string; run: () => void };
  let quiet: { label: string; run: () => void }[];
  const start = () => act({ type: 'start', date });
  const pause = () => act({ type: 'pause', date });
  const finish = () => act({ type: 'finish', date });
  const tomorrow = () => act({ type: 'rollover', date });
  if (up) [main, quiet] = [{ label: t('Done'), run: finish }, [{ label: t('Keep going'), run: start }]];
  else if (running && past) [main, quiet] = [{ label: t('Done'), run: finish }, [{ label: t('Pause'), run: pause }]];
  else if (running) [main, quiet] = [{ label: t('Pause'), run: pause }, [{ label: t('Finish early'), run: finish }]];
  else
    [main, quiet] = [
      { label: t('Resume'), run: start },
      [
        { label: pastFloor(day) ? t('Done') : t('Finish early'), run: finish },
        { label: t('Move to tomorrow'), run: tomorrow },
      ],
    ];

  return (
    <Frame bar={<div className="bar" />} className="dark session">
      <div key="session" className="moment">
        <div className="moment-top session-top" />
        <p className="eyebrow faint">{day.date !== today ? t('{target}, from yesterday', { target: day.target }) : day.target}</p>
        <p className={paused ? 'timer dim' : 'timer'} role="timer" aria-live="off">
          {timer}
        </p>
        <Hairline fraction={up || past ? 1 : left / SESSION_MS} paused={paused} />
        <div className="meta-row">
          <span className={up ? 'meta ember-text with-dot' : 'meta'}>
            {up && <EmberDot live />}
            {up ? t('Thirty minutes') : paused ? t('paused') : past ? t('past thirty') : t('left')}
          </span>
          <span className="meta">{up ? t('keep going if you like') : t('30 min')}</span>
        </div>
        <div className="moment-bottom session-bottom" />
        <Primary onClick={main.run}>{main.label}</Primary>
        <div className="quiet-row">
          {quiet.map((q) => (
            <Quiet key={q.label} onClick={q.run}>
              {q.label}
            </Quiet>
          ))}
        </div>
      </div>
    </Frame>
  );
}

// ---------- after ----------

function Line({
  day, today, draft, editing, setDraft, keep, skip,
}: {
  day: Day; today: string; draft: string; editing: boolean;
  setDraft: (s: string) => void; keep: () => void; skip: () => void;
}) {
  useEffect(() => {
    if (!editing) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') skip();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [editing, skip]);
  return (
    <Frame bar={<BackBar today={today} onBack={skip} close />}>
      <form
        key="line"
        className="moment"
        onSubmit={(e) => {
          e.preventDefault();
          keep();
        }}
      >
        <div className="moment-top" />
        <p className="eyebrow with-dot">
          <EmberDot />
          {minutesOnPurpose(day)}
        </p>
        <h1 className="display" id="line-question">
          {t('One line for today?')}
        </h1>
        <textarea
          className="line-field words-field"
          aria-labelledby="line-question"
          placeholder={t('What you did, or what you noticed.')}
          rows={2}
          maxLength={MAX_LINE_LENGTH}
          value={draft}
          autoFocus
          enterKeyHint="done"
          onChange={(e) => setDraft(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
              e.preventDefault();
              keep();
            }
          }}
        />
        {draft.length > 220 && (
          <p className="char-count" aria-live="polite">
            {draft.length} / {MAX_LINE_LENGTH}
          </p>
        )}
        <p className="hint">{t('Optional. Skipping still counts.')}</p>
        <div className="moment-bottom" />
        <Primary type="submit" disabled={!draft.trim()}>
          {t('Keep it')}
        </Primary>
        <div className="quiet-row">
          <Quiet onClick={skip}>{editing ? t('Cancel') : t('Skip')}</Quiet>
        </div>
      </form>
    </Frame>
  );
}

function Finished({
  day, today, recent, onPurpose, counted, onEditLine,
}: {
  day: Day; today: string; recent: { date: string; day?: Day }[]; onPurpose: number; counted: number; onEditLine: () => void;
}) {
  return (
    <Frame bar={<DateBar today={today} />}>
      <div key="finished" className="moment">
        <div className="recent-area">
          <RecentThread recent={recent} />
        </div>
        <p className="eyebrow with-dot">
          <EmberDot />
          {minutesOnPurpose(day)}
        </p>
        <h1 className="display">{day.target}</h1>
        {day.line && <p className="words today-line">{day.line}</p>}
        <div className="edit-line">
          <Quiet onClick={onEditLine}>{day.line ? t('Change the line') : t('Add a line')}</Quiet>
        </div>
        <div className="month-foot">
          <span className="muted">
            {counted > 0 &&
              tn(counted, '{n} of {total} day on purpose', '{n} of {total} days on purpose', { n: onPurpose, total: counted })}
          </span>
          <a className="link-ink" href={href('thread')}>
            {t('The thread')}
          </a>
        </div>
      </div>
    </Frame>
  );
}

function Moved({ day, today }: { day: Day; today: string }) {
  return (
    <Frame bar={<DateBar today={today} />}>
      <div key="moved" className="moment moved">
        <div className="moment-top" />
        <p className="eyebrow">{t('Today, on purpose')}</p>
        <h1 className="display faint">{day.target}</h1>
        <p className="lead muted">{t('Moved to tomorrow. That’s allowed.')}</p>
        <div className="moment-bottom" />
        <p className="faint see-you">{t('See you tomorrow.')}</p>
      </div>
    </Frame>
  );
}
