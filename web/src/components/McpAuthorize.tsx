import { useEffect, useState } from 'react';
import { api, errorMessage, type Me } from '../api';
import { t, tx } from '../i18n';
import { replaceRoute } from '../router';

export function McpAuthorize({ me, params }: { me: Me; params: URLSearchParams }) {
  const clientId = params.get('client_id') ?? '';
  const redirectUri = params.get('redirect_uri') ?? '';
  const codeChallenge = params.get('code_challenge') ?? '';
  const state = params.get('state') ?? '';
  const scope = params.get('scope') ?? '';

  const [clientName, setClientName] = useState<string | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (me.demo) return;
    let cancelled = false;
    api.oauthClient(clientId, redirectUri).then(
      (res) => {
        if (!cancelled) setClientName(res.client_name);
      },
      (err) => {
        if (!cancelled) setError(errorMessage(err));
      },
    );
    return () => {
      cancelled = true;
    };
  }, [clientId, redirectUri, me.demo]);

  async function allow() {
    setBusy(true);
    setError('');
    try {
      const res = await api.oauthApprove({
        client_id: clientId,
        redirect_uri: redirectUri,
        code_challenge: codeChallenge,
        state,
        scope,
      });
      window.location.href = res.redirect_to;
    } catch (err) {
      setError(errorMessage(err));
      setBusy(false);
    }
  }

  function cancel() {
    if (!redirectUri) {
      replaceRoute('home');
      return;
    }
    try {
      const u = new URL(redirectUri);
      u.searchParams.set('error', 'access_denied');
      if (state) u.searchParams.set('state', state);
      window.location.href = u.toString();
    } catch {
      replaceRoute('home');
    }
  }

  if (me.demo) {
    return (
      <div className="card stack">
        <h1>{t('Connect MCP client')}</h1>
        <p className="muted">{t('Demo accounts cannot connect MCP clients. Create an account to use MCP.')}</p>
        <button type="button" className="secondary" onClick={() => replaceRoute('home')}>
          {t('Back')}
        </button>
      </div>
    );
  }

  if (error && !clientName) {
    return (
      <div className="card stack">
        <h1>{t('Connect MCP client')}</h1>
        <p role="alert" className="error">
          {error}
        </p>
        <button type="button" className="secondary" onClick={() => replaceRoute('home')}>
          {t('Back')}
        </button>
      </div>
    );
  }

  if (!clientName) {
    return (
      <div className="card stack">
        <p className="muted" aria-busy="true">
          {t('Loading…')}
        </p>
      </div>
    );
  }

  return (
    <div className="card stack">
      <h1>{t('Connect {client}', { client: clientName })}</h1>
      <p className="muted">
        {tx('{client} wants to read and update your days in Thirty as {email}.', {
          client: <strong>{clientName}</strong>,
          email: <strong>{me.email}</strong>,
        })}
      </p>
      {error && (
        <p role="alert" className="error">
          {error}
        </p>
      )}
      <button type="button" className="primary" disabled={busy} onClick={allow}>
        {t('Allow')}
      </button>
      <button type="button" className="quiet" disabled={busy} onClick={cancel}>
        {t('Cancel')}
      </button>
    </div>
  );
}
