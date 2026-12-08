// Settings, as in the Android app: when the named moments are, the
// appearance, the language, and the account.
import { useEffect, useState, type FormEvent } from 'react';
import { api, errorMessage, type ApiToken, type CalendarStatus, type CreatedApiToken, type Me } from '../../api';
import { TabBar } from '../../components/ui';
import { LanguagePicker } from '../../components/LanguagePicker';
import { TimeDialog } from '../../components/TimeDialog';
import { t } from '../../i18n';
import { navigate } from '../../router';
import { MOMENTS, type Moment } from '../today/model';
import { clockTime, momentName } from '../today/text';
import { setAppearance, setMoment, usePrefs, type Appearance } from './prefs';

export function SettingsPage({ me, onSignOut, onDeleted }: { me: Me; onSignOut: () => void; onDeleted: () => void }) {
  const prefs = usePrefs();
  const [editing, setEditing] = useState<Moment | null>(null);
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && editing === null) navigate('home');
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [editing]);
  const appearances: [Appearance, string][] = [
    ['auto', t('Auto')],
    ['light', t('Light')],
    ['dark', t('Dark')],
  ];
  return (
    <div className="frame settings-frame">
      <header className="bar">
        <h1 className="bar-title">{t('Settings')}</h1>
      </header>
      <main className="settings">
        <section aria-labelledby="your-day">
          <h2 className="eyebrow" id="your-day">
            {t('Your day')}
          </h2>
          <p className="hint">{t('When “Before work”, “Lunch” and the others are. A day set for one reminds you then.')}</p>
          {MOMENTS.map((m) => (
            <div key={m} className="setting-row">
              <span>{momentName(m)}</span>
              <button
                type="button"
                className="time-setting"
                aria-label={`${momentName(m)}, ${clockTime(prefs.moments[m])}`}
                onClick={() => setEditing(m)}
              >
                {clockTime(prefs.moments[m])}
              </button>
            </div>
          ))}
        </section>
        <hr />
        <section aria-labelledby="appearance">
          <h2 className="eyebrow" id="appearance">
            {t('Appearance')}
          </h2>
          <div className="segmented" role="radiogroup" aria-labelledby="appearance">
            {appearances.map(([value, label]) => (
              <button
                key={value}
                type="button"
                role="radio"
                aria-checked={prefs.appearance === value}
                onClick={() => setAppearance(value)}
              >
                {label}
              </button>
            ))}
          </div>
          <div className="setting-field">
            <span className="setting-label">{t('Language')}</span>
            <LanguagePicker />
          </div>
        </section>
        <hr />
        {!me.demo && (
          <>
            <CalendarSection />
            <hr />
            <McpSection />
            <hr />
          </>
        )}
        <section aria-labelledby="account">
          <h2 className="eyebrow" id="account">
            {t('Account')}
          </h2>
          <div className="setting-stack">
            <span>{t('Signed in as')}</span>
            <span className="hint">{me.demo ? t('Demo') : me.email}</span>
          </div>
          <button type="button" className="secondary wide" onClick={onSignOut}>
            {me.demo ? t('End demo') : t('Sign out')}
          </button>
          {!me.demo && <DeleteAccount me={me} onDeleted={onDeleted} />}
        </section>
      </main>
      <TabBar current="settings" />
      {editing && (
        <TimeDialog
          title={momentName(editing)}
          value={prefs.moments[editing]}
          onPick={(v) => {
            setMoment(editing, v);
            setEditing(null);
          }}
          onClose={() => setEditing(null)}
        />
      )}
    </div>
  );
}

function DeleteAccount({ me, onDeleted }: { me: Me; onDeleted: () => void }) {
  const [open, setOpen] = useState(false);
  const [value, setValue] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError('');
    try {
      await api.deleteAccount(me.has_password ? { password: value } : { email: value });
      onDeleted();
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }
  if (!open)
    return (
      <button type="button" className="danger-link" onClick={() => setOpen(true)}>
        {t('Delete account')}
      </button>
    );
  return (
    <form className="delete-form" onSubmit={submit}>
      <p className="muted">{t('This deletes your account and everything in it, for good.')}</p>
      <label className="field">
        <span>{me.has_password ? t('Your password') : t('Type your email to confirm')}</span>
        <input
          type={me.has_password ? 'password' : 'email'}
          autoComplete={me.has_password ? 'current-password' : 'off'}
          required
          value={value}
          onChange={(e) => setValue(e.target.value)}
        />
      </label>
      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
      <div className="row">
        <button type="submit" className="danger" disabled={busy || !value}>
          {t('Delete')}
        </button>
        <button type="button" className="quiet" onClick={() => setOpen(false)}>
          {t('Cancel')}
        </button>
      </div>
    </form>
  );
}

function CalendarSection() {
  const [status, setStatus] = useState<CalendarStatus | null>(null);
  const [url, setUrl] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let cancelled = false;
    api.calendar().then(
      (res) => {
        if (!cancelled) setStatus(res);
      },
      () => {
        // Ignore initial load error; user can still try connecting.
      },
    );
    return () => {
      cancelled = true;
    };
  }, []);

  async function connect(e: FormEvent) {
    e.preventDefault();
    if (!url.trim()) return;
    setBusy(true);
    setError('');
    try {
      const next = await api.connectCalendar(url.trim());
      setStatus(next);
      setUrl('');
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function disconnect() {
    setBusy(true);
    setError('');
    try {
      await api.disconnectCalendar();
      setStatus({ connected: false });
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section aria-labelledby="calendar">
      <h2 className="eyebrow" id="calendar">
        {t('Calendar')}
      </h2>
      {status?.connected ? (
        <div className="token-row">
          <div className="token-meta">
            <span className="token-name">{status.name || status.host}</span>
            <span className="hint">{t('Connected')}</span>
          </div>
          <button type="button" className="quiet token-revoke" disabled={busy} onClick={disconnect}>
            {t('Disconnect')}
          </button>
        </div>
      ) : (
        <>
          <p className="hint">{t('Connect a calendar to see when you’re free when choosing a time.')}</p>
          <form className="mcp-form" onSubmit={connect}>
            <input
              type="url"
              value={url}
              placeholder="https://…/basic.ics"
              aria-label={t('Calendar link')}
              onChange={(e) => setUrl(e.target.value)}
            />
            <button type="submit" className="secondary" disabled={busy || !url.trim()}>
              {t('Connect')}
            </button>
          </form>
          <p className="hint calendar-hint">{t('Works with Google, Apple, or Outlook calendar links (.ics).')}</p>
        </>
      )}
      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
    </section>
  );
}

function McpSection() {
  const [tokens, setTokens] = useState<ApiToken[]>([]);
  const [name, setName] = useState('');
  const [created, setCreated] = useState<CreatedApiToken | null>(null);
  const [copied, setCopied] = useState<'url' | 'token' | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const endpoint = `${window.location.origin}/mcp`;

  useEffect(() => {
    let cancelled = false;
    api.tokens().then(
      (res) => {
        if (!cancelled) setTokens(res.tokens);
      },
      (err) => {
        if (!cancelled) setError(errorMessage(err));
      },
    );
    return () => {
      cancelled = true;
    };
  }, []);

  async function copyText(kind: 'url' | 'token', text: string) {
    try {
      await navigator.clipboard.writeText(text);
      setCopied(kind);
      window.setTimeout(() => setCopied((c) => (c === kind ? null : c)), 2000);
    } catch {
      // Clipboard may be unavailable; text remains selectable.
    }
  }

  async function create(e: FormEvent) {
    e.preventDefault();
    if (!name.trim()) return;
    setBusy(true);
    setError('');
    try {
      const tok = await api.createToken(name.trim());
      setCreated(tok);
      setTokens((prev) => [{ id: tok.id, name: tok.name, prefix: tok.prefix, created_at: tok.created_at, last_used_at: tok.last_used_at }, ...prev]);
      setName('');
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function revoke(id: number) {
    setError('');
    try {
      await api.deleteToken(id);
      setTokens((prev) => prev.filter((tok) => tok.id !== id));
      if (created?.id === id) setCreated(null);
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  return (
    <section aria-labelledby="mcp">
      <h2 className="eyebrow" id="mcp">
        {t('MCP')}
      </h2>
      <p className="hint">{t('Paste this URL into your MCP client to sign in, or create a personal token below.')}</p>
      <div className="mcp-endpoint">
        <code>{endpoint}</code>
        <button type="button" className="quiet" onClick={() => copyText('url', endpoint)}>
          {copied === 'url' ? t('Copied') : t('Copy')}
        </button>
      </div>
      <form className="mcp-form" onSubmit={create}>
        <input
          type="text"
          value={name}
          maxLength={64}
          placeholder="Claude Code"
          aria-label={t('Token name')}
          onChange={(e) => setName(e.target.value)}
        />
        <button type="submit" className="secondary" disabled={busy || !name.trim()}>
          {t('Create token')}
        </button>
      </form>
      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
      {created && (
        <div className="notice token-notice" role="status">
          <p>{t('Copy this token now. You won’t see it again.')}</p>
          <code className="token-secret">{created.token}</code>
          <div className="notice-actions">
            <button type="button" className="quiet" onClick={() => copyText('token', created.token)}>
              {copied === 'token' ? t('Copied') : t('Copy')}
            </button>
            <button type="button" className="quiet" onClick={() => setCreated(null)}>
              {t('Dismiss')}
            </button>
          </div>
        </div>
      )}
      {tokens.length > 0 && (
        <ul className="token-list">
          {tokens.map((tok) => (
            <li key={tok.id} className="token-row">
              <div className="token-meta">
                <span className="token-name">{tok.name}</span>
                <span className="hint token-prefix">{tok.prefix}…</span>
              </div>
              <button type="button" className="quiet token-revoke" onClick={() => revoke(tok.id)}>
                {t('Revoke')}
              </button>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
