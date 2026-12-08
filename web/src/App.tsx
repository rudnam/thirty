import { useEffect, useState } from 'react';
import { api, ApiError, errorMessage, type Me } from './api';
import { AuthForm } from './components/AuthForm';
import { LanguageSwitch } from './components/LanguagePicker';
import { McpAuthorize } from './components/McpAuthorize';
import { ResetPasswordForm } from './components/ResetPasswordForm';
import { SettingsPage } from './features/settings/SettingsPage';
import { ThreadPage } from './features/thread/ThreadPage';
import { closeDays, openDays } from './features/today/store';
import { TodayPage } from './features/today/TodayPage';
import { t, tx, useLanguage } from './i18n';
import { initialNotice, type Notice } from './notice';
import { replaceRoute, useRoute } from './router';

/**
 * The introduction page's "Try the demo" opens /app/?demo. Read once when
 * the app loads, then dropped from the address so a reload doesn't start
 * another demo.
 */
const demoRequested = (() => {
  const params = new URLSearchParams(location.search);
  if (!params.has('demo')) return false;
  params.delete('demo');
  const qs = params.toString();
  history.replaceState(null, '', location.pathname + (qs ? `?${qs}` : '') + location.hash);
  return true;
})();

type Session =
  | { status: 'loading'; demo?: boolean }
  | { status: 'signed-out'; notice?: Notice | null; mode?: 'sign-up' }
  | { status: 'signed-in'; me: Me; notice?: Notice | null }
  | { status: 'error'; message: string };

export function App() {
  const [session, setSession] = useState<Session>({ status: 'loading' });
  const route = useRoute();
  useLanguage(); // redraw everything when the language changes

  useEffect(() => {
    api
      .me()
      // e.g. "Your email address is confirmed", after opening the emailed link.
      .then((me) => setSession({ status: 'signed-in', me, notice: initialNotice }))
      .catch((err) => {
        if (!(err instanceof ApiError && err.status === 401)) {
          setSession({ status: 'error', message: errorMessage(err) });
          return;
        }
        if (demoRequested) {
          startDemo();
          return;
        }
        setSession({ status: 'signed-out', notice: initialNotice });
      });
  }, []);

  /** Signs in to a new demo account full of sample data. */
  async function startDemo() {
    setSession({ status: 'loading', demo: true });
    try {
      setSession({ status: 'signed-in', me: await api.startDemo() });
    } catch (err) {
      setSession({ status: 'signed-out', notice: { message: errorMessage(err), ok: false } });
    }
  }

  /** From a demo to the sign-up form. Signing out deletes the demo. */
  async function leaveDemo() {
    closeDays();
    await api.signOut();
    replaceRoute('home');
    setSession({ status: 'signed-out', mode: 'sign-up' });
  }

  async function signOut() {
    closeDays();
    await api.signOut();
    replaceRoute('home');
    setSession({ status: 'signed-out' });
  }

  // The signed-in account's days: this browser's copy at once, then the server's.
  const signedIn = session.status === 'signed-in' ? session.me : null;
  const account = signedIn && (signedIn.demo ? 'demo' : signedIn.email);
  useEffect(() => {
    if (account) openDays(account, account === 'demo');
  }, [account]);

  // Preserve #/mcp-authorize?... across Google sign-in redirects.
  useEffect(() => {
    if (session.status === 'signed-out' && route.page === 'mcp-authorize') {
      sessionStorage.setItem('postAuthHash', location.hash);
    } else if (session.status === 'signed-in' && route.page === 'home') {
      const saved = sessionStorage.getItem('postAuthHash');
      if (saved) {
        sessionStorage.removeItem('postAuthHash');
        location.hash = saved;
      }
    }
  }, [session.status, route.page]);

  // The emailed reset link, whether or not this browser is signed in.
  const resetting = route.page === 'reset' && (session.status === 'signed-in' || session.status === 'signed-out');
  const authorizingMcp = route.page === 'mcp-authorize' && session.status === 'signed-in';

  if (session.status === 'signed-in' && !resetting && !authorizingMcp) {
    const me = session.me;
    if (route.page === 'thread') return <ThreadPage />;
    if (route.page === 'settings')
      return (
        <SettingsPage
          me={me}
          onSignOut={signOut}
          onDeleted={() => {
            closeDays();
            replaceRoute('home');
            setSession({ status: 'signed-out' });
          }}
        />
      );
    const banners = (session.notice || me.demo || me.confirm_email) && (
      <div className="banners">
        {session.notice && (
          <p role={session.notice.ok ? 'status' : 'alert'} className={session.notice.ok ? 'notice' : 'notice error'}>
            {session.notice.message}
          </p>
        )}
        {me.demo && <DemoBanner onCreateAccount={leaveDemo} />}
        {me.confirm_email && <ConfirmEmail email={me.email} />}
      </div>
    );
    return <TodayPage banners={banners || null} />;
  }

  return (
    <div className="outside">
      <header className="outside-bar">
        <LanguageSwitch />
      </header>
      <main className="outside-page">
        <a className="wordmark" href="/">
          Thirty
        </a>
        {session.status === 'loading' && (
          <p className="muted" aria-busy="true">
            {session.demo ? t('Setting up your demo…') : t('Loading…')}
          </p>
        )}
        {session.status === 'error' && (
          <p role="alert" className="error">
            {t('Could not reach the server: {error}', { error: session.message })}
          </p>
        )}
        {resetting && (
          <ResetPasswordForm
            token={route.params.get('token') ?? ''}
            onDone={(me) => {
              // Off the reset page, without leaving the used link in the history.
              replaceRoute('home');
              setSession({ status: 'signed-in', me, notice: { message: t('Your new password is saved.'), ok: true } });
            }}
            onCancel={() => replaceRoute('home')}
          />
        )}
        {authorizingMcp && <McpAuthorize me={session.me} params={route.params} />}
        {!resetting && !authorizingMcp && session.status === 'signed-out' && (
          <AuthForm
            key={`${session.mode}-${session.notice?.message}`}
            mode={session.mode}
            notice={session.notice}
            onSignedIn={(me) => setSession({ status: 'signed-in', me })}
            onDemo={startDemo}
          />
        )}
      </main>
    </div>
  );
}

/** In a demo: what this is, and the way to an account of one's own. */
function DemoBanner({ onCreateAccount }: { onCreateAccount: () => void }) {
  return (
    <div className="notice" role="note">
      <p>
        <strong>{t('This is a demo with sample data.')}</strong>{' '}
        <span className="muted">{t('Change anything you like: nobody else sees it, and it’s deleted within a day.')}</span>
      </p>
      <div className="notice-actions">
        <button type="button" className="quiet ink" onClick={onCreateAccount}>
          {t('Create your account')}
        </button>
      </div>
    </div>
  );
}

/** A reminder to open the link we emailed, with a way to send it again. */
function ConfirmEmail({ email }: { email: string }) {
  const [state, setState] = useState<'idle' | 'sending' | 'sent' | string>('idle');
  async function resend() {
    setState('sending');
    try {
      await api.resendConfirmation();
      setState('sent');
    } catch (err) {
      setState(errorMessage(err));
    }
  }
  return (
    <div className="notice">
      <p>
        {state === 'sent'
          ? tx('Sent. Check your inbox at {email}.', { email: <strong>{email}</strong> })
          : tx('Confirm your email: open the link we sent to {email}.', { email: <strong>{email}</strong> })}
        {state !== 'idle' && state !== 'sending' && state !== 'sent' && <span className="error block">{state}</span>}
      </p>
      {state !== 'sent' && (
        <div className="notice-actions">
          <button type="button" className="quiet ink" disabled={state === 'sending'} onClick={resend}>
            {t('Send again')}
          </button>
        </div>
      )}
    </div>
  );
}
