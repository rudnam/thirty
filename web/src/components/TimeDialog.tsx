import { useEffect, useId, useRef, useState } from 'react';
import { is24Hour } from '../features/today/text';
import { t } from '../i18n';

const pad = (n: number) => String(n).padStart(2, '0');

function parseHHMM(value: string): [number, number] {
  const [h, m] = value.split(':').map(Number);
  return [
    Number.isFinite(h) && h >= 0 && h < 24 ? h : 19,
    Number.isFinite(m) && m >= 0 && m < 60 ? m : 30,
  ];
}

function formatHour(hour24: number, use24: boolean): string {
  return use24 ? pad(hour24) : String(hour24 % 12 || 12);
}

/** Custom modal time picker matching the Android app's TimeDialog. */
export function TimeDialog({
  title,
  value,
  onPick,
  onClose,
}: {
  title: string;
  value: string;
  onPick: (hhmm: string) => void;
  onClose: () => void;
}) {
  const use24 = is24Hour();
  const [initH, initM] = parseHHMM(value);
  const [hour24, setHour24] = useState(initH);
  const [minute, setMinute] = useState(initM);
  const [hourDraft, setHourDraft] = useState(() => formatHour(initH, use24));
  const [minuteDraft, setMinuteDraft] = useState(() => pad(initM));
  const dialogRef = useRef<HTMLDialogElement>(null);
  const titleId = useId();

  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return;
    if (!dialog.open) dialog.showModal();
    if ('closedBy' in HTMLDialogElement.prototype) return;
    const outside = (e: PointerEvent) => {
      const r = dialog.getBoundingClientRect();
      return e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom;
    };
    let pressedOutside = false;
    const onDown = (e: PointerEvent) => {
      pressedOutside = outside(e);
    };
    const onUp = (e: PointerEvent) => {
      if (pressedOutside && outside(e)) dialog.close();
    };
    dialog.addEventListener('pointerdown', onDown);
    dialog.addEventListener('pointerup', onUp);
    return () => {
      dialog.removeEventListener('pointerdown', onDown);
      dialog.removeEventListener('pointerup', onUp);
    };
  }, []);

  const pm = hour24 >= 12;

  const stepHour = (delta: number) => {
    const next = use24
      ? (hour24 + delta + 24) % 24
      : (((hour24 % 12) + delta + 12) % 12) + (pm ? 12 : 0);
    setHour24(next);
    setHourDraft(formatHour(next, use24));
  };

  const stepMinute = (delta: number) => {
    const next =
      delta > 0
        ? (minute % 5 === 0 ? minute + 5 : Math.ceil(minute / 5) * 5) % 60
        : ((minute % 5 === 0 ? minute - 5 : Math.floor(minute / 5) * 5) + 60) % 60;
    setMinute(next);
    setMinuteDraft(pad(next));
  };

  const setPeriod = (nextPm: boolean) => {
    if (nextPm === pm) return;
    const next = nextPm ? hour24 + 12 : hour24 - 12;
    setHour24(next);
  };

  return (
    <dialog
      ref={dialogRef}
      className="time-dialog"
      aria-labelledby={titleId}
      onClose={onClose}
      {...({ closedby: 'any' } as Record<string, string>)}
    >
      <form
        method="dialog"
        className="time-dialog-form"
        onSubmit={(e) => {
          e.preventDefault();
          onPick(`${pad(hour24)}:${pad(minute)}`);
        }}
      >
        <h1 id={titleId} className="time-dialog-title">
          {title}
        </h1>
        <div className="time-dialog-picker">
          <div className="time-col">
            <button type="button" className="time-step" aria-label={t('Increase hour')} onClick={() => stepHour(1)}>
              <svg viewBox="0 0 16 16" aria-hidden="true">
                <path d="M4.5 9.5l3.5-3.5l3.5 3.5" />
              </svg>
            </button>
            <input
              type="text"
              inputMode="numeric"
              className="time-num"
              aria-label={t('Hour')}
              autoFocus
              value={hourDraft}
              onFocus={(e) => e.currentTarget.select()}
              onChange={(e) => {
                const raw = e.currentTarget.value.replace(/\D/g, '').slice(0, 2);
                setHourDraft(raw);
                if (raw === '') return;
                const n = Number(raw);
                if (use24) {
                  if (n >= 0 && n <= 23) setHour24(n);
                } else if (n >= 1 && n <= 12) {
                  setHour24((n % 12) + (pm ? 12 : 0));
                }
              }}
              onKeyDown={(e) => {
                if (e.key === 'ArrowUp') {
                  e.preventDefault();
                  stepHour(1);
                } else if (e.key === 'ArrowDown') {
                  e.preventDefault();
                  stepHour(-1);
                }
              }}
              onBlur={() => setHourDraft(formatHour(hour24, use24))}
            />
            <button type="button" className="time-step" aria-label={t('Decrease hour')} onClick={() => stepHour(-1)}>
              <svg viewBox="0 0 16 16" aria-hidden="true">
                <path d="M4.5 6.5l3.5 3.5l3.5-3.5" />
              </svg>
            </button>
          </div>
          <span className="time-dialog-colon" aria-hidden="true">
            :
          </span>
          <div className="time-col">
            <button type="button" className="time-step" aria-label={t('Increase minute')} onClick={() => stepMinute(5)}>
              <svg viewBox="0 0 16 16" aria-hidden="true">
                <path d="M4.5 9.5l3.5-3.5l3.5 3.5" />
              </svg>
            </button>
            <input
              type="text"
              inputMode="numeric"
              className="time-num"
              aria-label={t('Minute')}
              value={minuteDraft}
              onFocus={(e) => e.currentTarget.select()}
              onChange={(e) => {
                const raw = e.currentTarget.value.replace(/\D/g, '').slice(0, 2);
                setMinuteDraft(raw);
                if (raw === '') return;
                const n = Number(raw);
                if (n >= 0 && n <= 59) setMinute(n);
              }}
              onKeyDown={(e) => {
                if (e.key === 'ArrowUp') {
                  e.preventDefault();
                  setMinute((m) => {
                    const next = (m + 1) % 60;
                    setMinuteDraft(pad(next));
                    return next;
                  });
                } else if (e.key === 'ArrowDown') {
                  e.preventDefault();
                  setMinute((m) => {
                    const next = (m + 59) % 60;
                    setMinuteDraft(pad(next));
                    return next;
                  });
                }
              }}
              onBlur={() => setMinuteDraft(pad(minute))}
            />
            <button type="button" className="time-step" aria-label={t('Decrease minute')} onClick={() => stepMinute(-5)}>
              <svg viewBox="0 0 16 16" aria-hidden="true">
                <path d="M4.5 6.5l3.5 3.5l3.5-3.5" />
              </svg>
            </button>
          </div>
        </div>
        {!use24 && (
          <div className="segmented time-dialog-period" role="radiogroup" aria-label={t('Time')}>
            <button type="button" role="radio" aria-checked={!pm} onClick={() => setPeriod(false)}>
              AM
            </button>
            <button type="button" role="radio" aria-checked={pm} onClick={() => setPeriod(true)}>
              PM
            </button>
          </div>
        )}
        <div className="time-dialog-actions">
          <button type="button" className="quiet" onClick={onClose}>
            {t('Cancel')}
          </button>
          <button type="submit" className="primary time-dialog-ok">
            {t('OK')}
          </button>
        </div>
      </form>
    </dialog>
  );
}
