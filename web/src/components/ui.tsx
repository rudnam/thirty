// The app's small parts, as the Android app's design system draws them
// (android/core/designsystem): line icons, the ink pill, quiet links, chips,
// the hairline. Their looks are in styles.css.
import type { ReactNode } from 'react';
import { t } from '../i18n';

/** Line icons: SVG paths on a 24-unit grid, drawn with one round stroke. */
export const icons = {
  back: 'M15 5l-7 7 7 7',
  forward: 'M9 5l7 7-7 7',
  close: 'M6 6l12 12M18 6L6 18',
  settings: 'M4 7h10M18 7h2M4 17h4M12 17h8M16 7a2 2 0 1 1-4 0a2 2 0 1 1 4 0zM10 17a2 2 0 1 1-4 0a2 2 0 1 1 4 0z',
  /** The thread: lines of a diary, the last one short. */
  thread: 'M4 7h16M4 12h16M4 17h9',
  search: 'M11 4a7 7 0 1 0 0 14a7 7 0 0 0 0-14zM20 20l-3.8-3.8',
};

export function Icon({ path }: { path: string }) {
  return (
    <svg className="icon" viewBox="0 0 24 24" aria-hidden="true">
      <path d={path} />
    </svg>
  );
}

/** An icon that goes somewhere (a link) or does something (a button), named for screen readers. */
export function IconLink({ path, label, href, onClick }: { path: string; label: string; href?: string; onClick?: () => void }) {
  if (href)
    return (
      <a className="icon-button" href={href} aria-label={label} title={label}>
        <Icon path={path} />
      </a>
    );
  return (
    <button type="button" className="icon-button" aria-label={label} title={label} onClick={onClick}>
      <Icon path={path} />
    </button>
  );
}

/** The main action: an ink pill. With trailing ("30 min") the label sits left and the detail right, faded. */
export function Primary({
  children,
  onClick,
  disabled,
  trailing,
  type = 'button',
}: {
  children: ReactNode;
  onClick?: () => void;
  disabled?: boolean;
  trailing?: string;
  type?: 'button' | 'submit';
}) {
  return (
    <button type={type} className={trailing ? 'primary split' : 'primary'} onClick={onClick} disabled={disabled}>
      <span>{children}</span>
      {trailing && (
        <>
          {' '}
          <span className="trailing">{trailing}</span>
        </>
      )}
    </button>
  );
}

/** A text-only action, grey. */
export function Quiet({ children, onClick, disabled }: { children: ReactNode; onClick: () => void; disabled?: boolean }) {
  return (
    <button type="button" className="quiet" onClick={onClick} disabled={disabled}>
      {children}
    </button>
  );
}

/** A choice among a few, as a small pill: on, it's ink; off, a sheet. */
export function Chip({
  children,
  detail,
  selected,
  dim,
  onClick,
}: {
  children: ReactNode;
  detail?: string;
  selected?: boolean;
  dim?: boolean;
  onClick: () => void;
}) {
  return (
    <button type="button" className={dim ? 'chip chip-dim' : 'chip'} aria-pressed={selected ?? false} onClick={onClick}>
      <span className="chip-text">{children}</span>
      {detail && (
        <>
          {' '}
          <span className="chip-detail">{detail}</span>
        </>
      )}
    </button>
  );
}

/** The only progress the app draws: a hairline, filled from the start by fraction. */
export function Hairline({ fraction, paused }: { fraction: number; paused?: boolean }) {
  const f = Math.min(1, Math.max(0, fraction));
  return (
    <div className={paused ? 'hairline paused' : 'hairline'} aria-hidden="true">
      <div className="hairline-fill" style={{ width: `${f * 100}%` }} />
    </div>
  );
}

/** A small dot in ember: "this, now". */
export function EmberDot({ live }: { live?: boolean }) {
  return <span className={live ? 'ember-dot live' : 'ember-dot'} aria-hidden="true" />;
}

export type Tab = 'today' | 'thread' | 'settings';

/**
 * The three places, always at the bottom with their names, so it's plain
 * where you are and how to get back. The Android app's bottom bar
 * (android/app, ThirtyApp.kt).
 */
export function TabBar({ current }: { current: Tab }) {
  const tabs: { tab: Tab; label: string; href: string; icon: ReactNode }[] = [
    {
      tab: 'today',
      label: t('Today'),
      href: '#/',
      // The app's mark: a stroke, and a dot for now.
      icon: (
        <>
          <path d="M10 20V4" className="tab-stroke heavy" />
          <circle cx="16.5" cy="19" r="2.2" className={current === 'today' ? 'tab-ember' : 'tab-fill'} />
        </>
      ),
    },
    {
      tab: 'thread',
      label: t('Thread'),
      href: '#/thread',
      // Days as bars, the last a dot.
      icon: (
        <>
          <path d="M5 20v-7M10 20V6M15 20v-9" className="tab-stroke" />
          <circle cx="20" cy="20" r="1.4" className="tab-fill" />
        </>
      ),
    },
    { tab: 'settings', label: t('Settings'), href: '#/settings', icon: <path d={icons.settings} className="tab-stroke thin" /> },
  ];
  return (
    <nav className="tabs" aria-label={t('Main')}>
      {tabs.map(({ tab, label, href, icon }) => (
        <a key={tab} className="tab" href={href} aria-current={tab === current ? 'page' : undefined}>
          <svg viewBox="0 0 24 24" aria-hidden="true">
            {icon}
          </svg>
          <span>{label}</span>
        </a>
      ))}
    </nav>
  );
}
