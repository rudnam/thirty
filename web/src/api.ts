// Typed client for the Go API. Shapes mirror the Go handlers' JSON.
import { serverText } from './i18n';
import { language } from './language';

export interface Me {
  email: string;
  /** False for accounts that only sign in with Google. */
  has_password: boolean;
  /** The server emailed a link to confirm the address, and it hasn't been opened yet. */
  confirm_email: boolean;
  /** A throwaway demo account full of sample data, deleted within a day. */
  demo?: boolean;
}

/** The ways this server offers to sign in. */
export interface AuthOptions {
  google: boolean;
  /** Visitors can try a demo without an account. */
  demo?: boolean;
  /** A forgotten password can be reset by email. */
  reset?: boolean;
}

export type DayStatus = 'set' | 'running' | 'paused' | 'timeup' | 'done' | 'rolled';

/** One day (internal/days): what was chosen, when, how the half hour went, and its line. */
export interface Day {
  /** The browser's calendar date, YYYY-MM-DD. */
  date: string;
  target: string;
  /** '', a moment (before_work, lunch, after_work, before_bed) or a time like "07:30". */
  at: string;
  status: DayStatus;
  /** Time banked before the current run. */
  elapsed_ms: number;
  /** ISO 8601; set exactly while running. */
  run_started_at: string | null;
  /** The earlier date it was moved from. */
  rolled_from: string | null;
  completed_at: string | null;
  /** The one optional sentence written afterwards. */
  line: string;
  /** This browser's clock at the last change: the newest edit wins everywhere. */
  updated_at: string;
}

/** The days changed after a cursor, and the cursor to send next time. */
export interface DaysPage {
  days: Day[];
  cursor: number;
}

/** A personal API token for MCP clients (secret is only returned on creation). */
export interface ApiToken {
  id: number;
  name: string;
  prefix: string;
  created_at: string;
  last_used_at: string | null;
}

export interface CreatedApiToken extends ApiToken {
  token: string;
}

export interface CalendarStatus {
  connected: boolean;
  name?: string;
  host?: string;
}

export interface CalendarInterval {
  start: string;
  end: string;
}

export interface CalendarFree {
  connected: boolean;
  busy: CalendarInterval[];
  free: CalendarInterval[];
  unavailable?: boolean;
}

/** An error response from the API; message is safe to show the user. */
export class ApiError extends Error {
  constructor(
    message: string,
    readonly status: number,
  ) {
    super(message);
  }
}

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  const res = await fetch(path, {
    method,
    // The server words emails (and anything else it writes) in the language
    // the app shows.
    headers: {
      'Accept-Language': language(),
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  if (res.status === 204) return undefined as T;
  const data = await res.json().catch(() => null);
  if (!res.ok) throw new ApiError(data?.error ?? res.statusText, res.status);
  return data as T;
}

export const api = {
  me: () => request<Me>('GET', '/api/me'),
  signUp: (email: string, password: string) => request<Me>('POST', '/api/signup', { email, password }),
  signIn: (email: string, password: string) => request<Me>('POST', '/api/login', { email, password }),
  signOut: () => request<void>('POST', '/api/logout'),
  authOptions: () => request<AuthOptions>('GET', '/api/auth/options'),
  /** Signs in to a new demo account with sample data, in the app's language and this time zone. */
  startDemo: () => request<Me>('POST', '/api/demo', { tz: Intl.DateTimeFormat().resolvedOptions().timeZone }),
  resendConfirmation: () => request<void>('POST', '/api/verify-email'),
  /** Emails a link to choose a new password, if an account uses this address. */
  forgotPassword: (email: string) => request<void>('POST', '/api/password/forgot', { email }),
  /** Sets a new password with the emailed link's token, and signs in. */
  resetPassword: (token: string, password: string) => request<Me>('POST', '/api/password/reset', { token, password }),

  /** Deletes the account and everything in it: with its password, or its email if it has none. */
  deleteAccount: (confirm: { password: string } | { email: string }) => request<void>('DELETE', '/api/me', confirm),

  /** The days changed since cursor (0: all of them). */
  days: (since: number) => request<DaysPage>('GET', `/api/days?since=${since}`),
  /** Stores a whole day; answers with the day as stored, which may be a newer one. */
  putDay: (day: Day) => request<Day>('PUT', `/api/days/${day.date}`, day),

  /** Personal API tokens for MCP clients. */
  tokens: () => request<{ tokens: ApiToken[] }>('GET', '/api/tokens'),
  createToken: (name: string) => request<CreatedApiToken>('POST', '/api/tokens', { name }),
  deleteToken: (id: number) => request<void>('DELETE', `/api/tokens/${id}`),

  /** MCP OAuth 2.1 consent. */
  oauthClient: (clientId: string, redirectUri: string) =>
    request<{ client_id: string; client_name: string; redirect_uri: string }>(
      'GET',
      `/api/oauth/client?client_id=${encodeURIComponent(clientId)}&redirect_uri=${encodeURIComponent(redirectUri)}`,
    ),
  oauthApprove: (body: { client_id: string; redirect_uri: string; code_challenge: string; state: string; scope: string }) =>
    request<{ redirect_to: string }>('POST', '/api/oauth/approve', body),

  /** External calendar feed (.ics) for free/busy hints when choosing a time. */
  calendar: () => request<CalendarStatus>('GET', '/api/calendar'),
  connectCalendar: (url: string) => request<CalendarStatus>('PUT', '/api/calendar', { url }),
  disconnectCalendar: () => request<void>('DELETE', '/api/calendar'),
  calendarFree: (date: string, tz: string, from: string) =>
    request<CalendarFree>(
      'GET',
      `/api/calendar/free?date=${encodeURIComponent(date)}&tz=${encodeURIComponent(tz)}&from=${encodeURIComponent(from)}`,
    ),
};

/** A message to show for any thrown value, in the language in use. */
export function errorMessage(err: unknown): string {
  if (err instanceof ApiError) return serverText(err.message);
  return err instanceof Error ? err.message : String(err);
}
