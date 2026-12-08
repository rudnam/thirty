// The day: choosing what and when, the chosen thing waiting, the half hour,
// the one line, and the calm after. The Android app's Today screen
// (android/feature/today), moment for moment and word for word.
import { useCallback, useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react';
import { api, type CalendarFree, type CalendarInterval, type Day } from '../../api';
import { Chip, EmberDot, Hairline, Icon, IconLink, icons, Primary, Quiet, TabBar } from '../../components/ui';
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

type Screen = 'loading' | 'what' | 'when' | 'chosen' | 'session' | 'running' | 'line' | 'finished' | 'moved';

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
  // The session screen left while the time runs on.
  const [away, setAway] = useState(false);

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
      notifyTimeUp(day.target, t('Thirty minutes done.'));
    }
    prevStatus.current = status;
  }, [day]);

  let screen: Screen;
  if (!loaded) screen = 'loading';
  else if (!day || changing) screen = askingWhen ? 'when' : 'what';
  else if (day.status === 'set') screen = 'chosen';
  else if (isStarted(day.status)) screen = away ? 'running' : 'session';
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
    // One tap fills it in; then start now, or set it for later.
    again: (target: string) => setDraft(target),
    askWhen: () => draft.trim() && setAskingWhen(true),
    startNow: () => {
      if (!draft.trim()) return;
      const on = changing ? date : today;
      setAway(false);
      act({ type: 'choose', date: on, target: draft, at: '' });
      act({ type: 'start', date: on });
      resetChoosing();
    },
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
      return <WhenStep today={today} now={now} moments={prefs.moments} {...choosing} />;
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
          onBegin={() => {
            setAway(false);
            act({ type: 'start', date: day!.date });
          }}
          onChange={() => {
            setDraft(day!.target);
            setDraftAt(day!.at);
            setAskingWhen(false);
            setChanging(true);
          }}
        />
      );
    case 'session':
      return <Session day={day!} today={today} now={now} onLeave={() => setAway(true)} />;
    case 'running':
      return <Running day={day!} today={today} now={now} onOpen={() => setAway(false)} />;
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

/** The date. The tabs at the bottom are the way to the thread and the settings. */
function DateBar({ today }: { today: string }) {
  return (
    <header className="bar">
      <span className="eyebrow bar-date">{longDate(today)}</span>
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

/**
 * A moment of the day. Tabs only where the day is at rest (choosing, chosen,
 * done, moved); the steps in between (when, the half hour, the line) have
 * a way back instead, and nothing else to wander into.
 */
function Frame({ bar, children, className = '', tabs }: { bar: ReactNode; children: ReactNode; className?: string; tabs?: boolean }) {
  return (
    <div className={`frame ${className}`}>
      {bar}
      <main className="frame-body">{children}</main>
      {tabs && <TabBar current="today" />}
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
    <ol className="recent" aria-label={t('History')}>
      {recent.slice(first).map(({ date, day }) =>
        day?.status === 'done' ? <LivedRow key={date} day={day} /> : <GapRow key={date} from={date} to={date} />,
      )}
    </ol>
  );
}

/** "34 min done"; under thirty, plainly "12 of 30 minutes". */
function minutesDone(day: Day): string {
  const n = Math.max(1, Math.floor(day.elapsed_ms / 60_000));
  if (day.elapsed_ms < SESSION_MS) return t('{n} of 30 minutes', { n });
  return tn(n, '{n} min done', '{n} min done');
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
  startNow: () => void;
}

/** Single horizontally scrollable row of recent targets, with desktop scroll chevrons and wheel-to-horizontal support. */
function AgainRow({ targets, onPick }: { targets: string[]; onPick: (target: string) => void }) {
  const ref = useRef<HTMLDivElement>(null);
  const [canLeft, setCanLeft] = useState(false);
  const [canRight, setCanRight] = useState(false);

  const syncScroll = useCallback(() => {
    const el = ref.current;
    if (!el) return;
    setCanLeft(el.scrollLeft > 1);
    setCanRight(el.scrollLeft + el.clientWidth < el.scrollWidth - 1);
  }, []);

  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    syncScroll();
    const ro = new ResizeObserver(syncScroll);
    ro.observe(el);
    const onWheel = (e: WheelEvent) => {
      if (Math.abs(e.deltaY) <= Math.abs(e.deltaX) || e.deltaY === 0) return;
      if (el.scrollWidth <= el.clientWidth) return;
      const atStart = el.scrollLeft <= 0 && e.deltaY < 0;
      const atEnd = el.scrollLeft + el.clientWidth >= el.scrollWidth - 1 && e.deltaY > 0;
      if (atStart || atEnd) return;
      e.preventDefault();
      el.scrollLeft += e.deltaY;
    };
    el.addEventListener('wheel', onWheel, { passive: false });
    return () => {
      ro.disconnect();
      el.removeEventListener('wheel', onWheel);
    };
  }, [targets, syncScroll]);

  function nudge(dir: -1 | 1) {
    const el = ref.current;
    if (!el) return;
    el.scrollBy({ left: dir * Math.max(160, Math.round(el.clientWidth * 0.65)), behavior: 'smooth' });
  }

  return (
    <div className="again-row" data-left={canLeft || undefined} data-right={canRight || undefined}>
      <div className="chips" ref={ref} onScroll={syncScroll}>
        {targets.map((target) => (
          <Chip key={target} onClick={() => onPick(target)}>
            {target}
          </Chip>
        ))}
      </div>
      {canLeft && (
        <button type="button" className="again-scroll again-scroll-left" aria-label={t('Scroll left')} onClick={() => nudge(-1)}>
          <Icon path={icons.back} />
        </button>
      )}
      {canRight && (
        <button type="button" className="again-scroll again-scroll-right" aria-label={t('Scroll right')} onClick={() => nudge(1)}>
          <Icon path={icons.forward} />
        </button>
      )}
    </div>
  );
}

function What(props: Choosing & { today: string; now: number; chosenBefore: string[]; problem: Problem | null; banners?: ReactNode }) {
  const { today, now, draft, changing, chosenBefore: again, problem, banners } = props;
  const hour = new Date(now).getHours();
  const greeting = changing
    ? t('Something else today')
    : hour < 12 ? t('Good morning') : hour < 18 ? t('Good afternoon') : t('Good evening');
  function submit(e: FormEvent) {
    e.preventDefault();
    props.startNow();
  }
  return (
    <Frame bar={changing ? <BackBar today={today} onBack={props.back} close /> : <DateBar today={today} />} tabs={!changing}>
      <form key="what" className="moment" onSubmit={submit}>
        {banners}
        <div className="moment-top" />
        <p className="eyebrow">{greeting}</p>
        <h1 className="display" id="what-question">
          {t('What’s your one thing today?')}
        </h1>
        <input
          className="line-field what-field"
          aria-labelledby="what-question"
          placeholder={t('Write one thing')}
          value={draft}
          maxLength={MAX_TARGET_LENGTH}
          autoComplete="off"
          enterKeyHint="go"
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
            <AgainRow targets={again} onPick={props.again} />
            <p className="hint faint">{t('Pick from recent.')}</p>
          </section>
        )}
        <ProblemText problem={problem} />
        <div className="moment-bottom" />
        <Primary type="submit" disabled={!draft.trim()} trailing={t('30 min')}>
          {t('Start now')}
        </Primary>
        <div className="quiet-row">
          <Quiet onClick={props.askWhen} disabled={!draft.trim()}>
            {t('Later today')}
          </Quiet>
        </div>
      </form>
    </Frame>
  );
}

function toMinutes(hhmm: string): number {
  const [h, m] = hhmm.split(':').map(Number);
  return h * 60 + m;
}

function overlapsBusy(startHHMM: string, busy: CalendarInterval[]): boolean {
  const s = toMinutes(startHHMM);
  const e = s + 30;
  return busy.some((b) => s < toMinutes(b.end) && e > toMinutes(b.start));
}

function WhenStep(props: Choosing & { today: string; now: number; moments: Moments }) {
  const { today, now, moments, draft, draftAt } = props;
  const [picking, setPicking] = useState(false);
  const [cal, setCal] = useState<CalendarFree | null>(null);
  const picked = draftAt && !MOMENTS.includes(draftAt as never) ? draftAt : null;
  const [time, setTime] = useState(picked ?? '19:30');
  const label = whenText(draftAt, moments);

  useEffect(() => {
    let cancelled = false;
    const d = new Date(now);
    const from = `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
    const tz = Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC';
    api.calendarFree(today, tz, from).then(
      (res) => {
        if (!cancelled) setCal(res);
      },
      () => {
        // Calendar hints are optional; ignore network failures quietly.
      },
    );
    return () => {
      cancelled = true;
    };
    // Fetch once per WhenStep mount / day change.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [today]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && !picking) props.back();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [picking, props]);

  const busy = cal?.connected && !cal.unavailable ? cal.busy : [];
  const selectedTime = whenTime(draftAt, moments);
  const selectedBusy = Boolean(selectedTime && overlapsBusy(selectedTime, busy));

  return (
    <Frame bar={<BackBar today={today} onBack={props.back} />}>
      <div key="when" className="moment">
        <div className="moment-top" />
        <p className="eyebrow">{draft.trim()}</p>
        <h1 className="display">{t('When?')}</h1>
        <div className="chips when-chips">
          {MOMENTS.map((m) => (
            <Chip
              key={m}
              selected={draftAt === m}
              dim={Boolean(cal?.connected && !cal.unavailable && overlapsBusy(moments[m], busy))}
              detail={clockTime(moments[m])}
              onClick={() => props.pickWhen(m)}
            >
              {momentName(m)}
            </Chip>
          ))}
          <Chip selected={picked !== null} onClick={() => setPicking((p) => !p)}>
            {picked ? clockTime(picked) : t('Pick a time')}
          </Chip>
        </div>
        {cal?.connected && !cal.unavailable && (
          <>
            {cal.busy.length > 0 && cal.free.length > 0 && (
              <div className="open-today">
                <p className="eyebrow">{t('Open today')}</p>
                <div className="chips">
                  {cal.free.slice(0, 4).map((slot) => (
                    <Chip key={`${slot.start}-${slot.end}`} selected={draftAt === slot.start} onClick={() => props.pickWhen(slot.start)}>
                      {`${clockTime(slot.start)} – ${clockTime(slot.end)}`}
                    </Chip>
                  ))}
                </div>
              </div>
            )}
            {cal.busy.length === 0 && <p className="hint calendar-hint">{t('Your calendar looks open today.')}</p>}
            {cal.busy.length > 0 && cal.free.length === 0 && (
              <p className="hint calendar-hint">{t('No 30-min openings left on your calendar today.')}</p>
            )}
          </>
        )}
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
        <p className="hint">
          {selectedBusy
            ? t('Looks busy on your calendar. We’ll still remind you then.')
            : draftAt
              ? t('We’ll remind you then.')
              : t('Or leave it open for any time today.')}
        </p>
        <div className="moment-bottom" />
        <Primary onClick={props.choose}>{label ? t('Set for {when}', { when: label }) : t('Any time today')}</Primary>
      </div>
    </Frame>
  );
}

// ---------- chosen, waiting ----------

function Chosen({
  day, today, now, moments, recent, problem, banners, onBegin, onChange,
}: {
  day: Day; today: string; now: number; moments: Moments; recent: { date: string; day?: Day }[];
  problem: Problem | null; banners?: ReactNode; onBegin: () => void; onChange: () => void;
}) {
  const time = whenTime(day.at, moments);
  const label = whenText(day.at, moments);
  const at = time ? atTime(day.date, time) : null;
  // Set for later: say so plainly, and that starting now is fine too.
  const later = label && at !== null && at > now;
  // On a first day there's nothing to read back yet: the day sits a third of the way down, with a word on how it goes.
  const firstDay = !recent.some((r) => r.day?.status === 'done');
  return (
    <Frame bar={<DateBar today={today} />} tabs>
      <div key="chosen" className={firstDay ? 'moment first-day' : 'moment'}>
        {banners}
        {firstDay ? (
          <div className="moment-top" />
        ) : (
          <div className="recent-area">
            <RecentThread recent={recent} />
          </div>
        )}
        <p className="eyebrow">{day.rolled_from ? t('Carried over from yesterday') : t('Today')}</p>
        <h1 className="display">{day.target}</h1>
        {later ? (
          <p className="when-line">
            {t('Planned for {when}.', { when: label })}
            <span className="block faint">{inDuration(at! - now)}</span>
          </p>
        ) : (
          label && <p className="when-line">{label}</p>
        )}
        {firstDay && <p className="hint how-it-goes">{t('Begin when you’re ready: thirty minutes, then one line if you like.')}</p>}
        <div className="actions">
          <Primary onClick={onBegin} trailing={t('30 min')}>
            {later ? t('Start now anyway') : t('Begin')}
          </Primary>
          <div className="quiet-row">
            <Quiet onClick={onChange}>{t('Change')}</Quiet>
          </div>
          <ProblemText problem={problem} />
        </div>
        {firstDay && <div className="moment-bottom" />}
      </div>
    </Frame>
  );
}

// ---------- the half hour ----------

/** The session is dark whatever the theme: quiet, nothing but the time and one hairline. */
function Session({ day, today, now, onLeave }: { day: Day; today: string; now: number; onLeave: () => void }) {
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
  if (up) [main, quiet] = [{ label: t('Done'), run: finish }, [{ label: t('Keep going'), run: start }]];
  else if (running && past) [main, quiet] = [{ label: t('Done'), run: finish }, [{ label: t('Pause'), run: pause }]];
  else if (running) [main, quiet] = [{ label: t('Pause'), run: pause }, [{ label: t('Finish early'), run: finish }]];
  else
    [main, quiet] = [
      { label: t('Resume'), run: start },
      [{ label: pastFloor(day) ? t('Done') : t('Finish early'), run: finish }],
    ];

  return (
    <Frame
      bar={
        <header className="bar">
          <IconLink path={icons.back} label={t('Back')} onClick={onLeave} />
          <span className="meta keeps-running">{t('Keeps running')}</span>
        </header>
      }
      className="dark session"
    >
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
          <span className="meta">{up ? t('keep going or finish') : t('30 min')}</span>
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

/** The half hour, left running: what it is, the time, and the way back to it. */
function Running({ day, today, now, onOpen }: { day: Day; today: string; now: number; onOpen: () => void }) {
  const up = day.status === 'timeup';
  const paused = day.status === 'paused';
  const past = pastFloor(day) && !up;
  const state = up
    ? t('Thirty minutes')
    : paused
      ? t('Paused · {time} left', { time: clock(remaining(day, now)) })
      : past
        ? t('Running · {time}', { time: clockUp(elapsed(day, now)) })
        : t('Running · {time} left', { time: clock(remaining(day, now)) });
  return (
    <Frame bar={<DateBar today={today} />} tabs>
      <div className="moment">
        <div className="moment-top" />
        <p className={paused ? 'eyebrow with-dot paused-dot' : 'eyebrow with-dot'}>
          <EmberDot />
          {state}
        </p>
        <h1 className="display">{day.target}</h1>
        <p className="hint keeps-running-long">{t('Keeps running. Come back any time.')}</p>
        <div className="moment-bottom" />
        <Primary onClick={onOpen}>{t('Back to the session')}</Primary>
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
          {minutesDone(day)}
        </p>
        <h1 className="display" id="line-question">
          {t('Add a note?')}
        </h1>
        <textarea
          className="line-field words-field"
          aria-labelledby="line-question"
          placeholder={t('A quick note about how it went.')}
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
        <p className="hint">{t('Optional.')}</p>
        <div className="moment-bottom" />
        <Primary type="submit" disabled={!draft.trim()}>
          {t('Save')}
        </Primary>
        <div className="quiet-row">
          <Quiet onClick={skip}>{editing ? t('Cancel') : t('Skip')}</Quiet>
        </div>
      </form>
    </Frame>
  );
}

/** After the half hour and the line: plainly done, what it was, and what comes next. */
function Finished({
  day, today, onPurpose, counted, onEditLine,
}: {
  day: Day; today: string; onPurpose: number; counted: number; onEditLine: () => void;
}) {
  return (
    <Frame bar={<DateBar today={today} />} tabs>
      <div key="finished" className="moment finished">
        <div className="moment-top" />
        <p className="eyebrow with-dot">
          <EmberDot />
          {minutesDone(day)}
        </p>
        <h1 className="display">{t('Done for today.')}</h1>
        <p className="done-target">{day.target}</p>
        {day.line && <p className="words today-line">{day.line}</p>}
        <p className="next muted">
          {t('Pick one thing again tomorrow.')}
          {counted > 0 && (
            <>
              <br />
              {tn(counted, '{n} of {total} day this month.', '{n} of {total} days this month.', {
                n: onPurpose,
                total: counted,
              })}
            </>
          )}
        </p>
        <div className="moment-bottom" />
        <a className="primary" href={href('thread')}>
          {t('See history')}
        </a>
        <div className="quiet-row">
          <Quiet onClick={onEditLine}>{day.line ? t('Edit note') : t('Add a note')}</Quiet>
        </div>
      </div>
    </Frame>
  );
}

function Moved({ day, today }: { day: Day; today: string }) {
  return (
    <Frame bar={<DateBar today={today} />} tabs>
      <div key="moved" className="moment moved">
        <div className="moment-top" />
        <p className="eyebrow">{t('Today')}</p>
        <h1 className="display faint">{day.target}</h1>
        <p className="lead muted">{t('Moved to tomorrow.')}</p>
        <div className="moment-bottom" />
        <p className="faint see-you">{t('All set for tomorrow.')}</p>
      </div>
    </Frame>
  );
}
