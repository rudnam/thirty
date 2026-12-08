# Thirty

Thirty is for days that run on autopilot. It asks for one thing a day, chosen on purpose, and thirty minutes for it. Thirty minutes is a floor that's doable on a hard day, not a goal.

Each morning you choose what, in one line (one tap brings back something you did before), and optionally when: before work, at lunch, after work, before bed, or a time. Then a quiet half hour you can pause, finish early, keep going past, or move to tomorrow; then one optional line for the day ("Skipping still counts."). The days add up to **the thread**, read back a month at a time ("22 of 29 days on purpose"): thin day bars, a dot for a day missed, never red. No streaks, no rings, no guilt.

It lives at [thirty.rudnam.com](https://thirty.rudnam.com) and as an Android app. Under the hood: a Go API, a React frontend and PostgreSQL, shipped as one Docker image.

- **Backend:** Go, standard library plus one PostgreSQL driver (`github.com/lib/pq`).
- **Frontend:** React + TypeScript, bundled by Vite and embedded in the Go binary. An introduction page at `/` and the app at `/app/`, both in English and Japanese. Installable as a PWA.
- **Database:** PostgreSQL. Migrations are embedded SQL files, applied on startup.
- **Packaging:** one small, non-root Docker image (under 20 MB) with no shell.
- **Android:** a native app (Kotlin, Jetpack Compose, Material 3) on the same API, with the same day, half hour and thread, and the same words and look (see [android/README.md](android/README.md)). The website stays for browsers; nothing of it is inside the app.
- **iOS:** not started; [ios/README.md](ios/README.md) lists what is ready for it.

## Quick start

You need Docker. Node is only needed for frontend hot reload.

```sh
cp .env.example .env            # the defaults run it on this machine only
docker compose up -d --build    # http://localhost:8080
```

## The three commands

| Command | What it does | When |
|---|---|---|
| `./verify.sh` | Go vet, Go unit and integration tests, and browser tests, in throwaway containers | Before every commit or deploy. CI runs it too. |
| `./preview.sh` | Builds the working tree (or `--ref <branch>`) and runs it privately at http://localhost:8081 with a fresh database of sample data | To **see** a change, e.g. what an AI just did, before deploying it |
| `docker compose up -d --build` | Builds and (re)starts the local stack at http://localhost:8080 | To use it on this machine |

### Previewing a change before you deploy it

```sh
./preview.sh                          # what's in the working tree right now
./preview.sh --ref ai/new-feature     # a branch, without checking it out
./preview.sh --restore backup.sql.gz  # with a copy of production data (see Backups)
./preview.sh down                     # stop it and delete its data
PREVIEW_MINUTES=0 ./preview.sh        # keep it until `down` (default: it stops after 120 minutes)
```

Sign in as `preview@example.com` / `preview-password`. A fresh preview comes with sample data (`e2e/seed`, which adds it through the API): a month and a bit of someone's days, with gaps and lines, up to yesterday, and today left to choose. The preview runs exactly the image production would run, in its own Compose project with its own database, so it cannot touch the live app or its data. `/healthz` shows which version you are looking at. It cleans up after itself: it stops, data and all, after two hours, when a pull request from the branch it shows is merged (it asks GitHub every minute, through the `gh` CLI if it is signed in), or when the Claude Code session in that folder ends. `verify.sh` tears its stack down when it exits, and clears what a killed run left before it starts. Both share one Go module and build cache per app (Docker volumes `thirty-gomod` and `thirty-gobuild`), so a run compiles only what changed.

You can also skip running anything: `./verify.sh` saves screenshots of the main screens at phone and desktop width in `e2e/test-results/`, and CI attaches them to every push and pull request as the `e2e-results` artifact. On a pull request, `./ci-results.sh <number>` downloads them and the Android app's screens into `ci-results/pr-<number>/` (this works from a Claude Code cloud session, where `gh run download` is blocked).

### Frontend hot reload

With the local stack running (Quick start), start Vite's dev server. It forwards `/api` to `localhost:8080`:

```sh
cd web && npm install && npm run dev  # http://localhost:5173 (the introduction), /index.html (the app)
```

After Go changes, run `docker compose up -d --build` again.

## Production

Production runs on AWS: one EC2 instance behind CloudFront, shared with the other rudnam apps. The infrastructure, backups and server access are in [rudnam/rudnam-infra](https://github.com/rudnam/rudnam-infra).

- **Deploy:** push to `main`. CI (`.github/workflows/ci.yml`) runs `./verify.sh`, builds the image, pushes it to ECR and starts it on the instance with `deploy/aws.yml`. A failed check stops the deploy.
- **Android app:** released separately, when a pull request labelled `android-release` is merged and CI passes (android/README.md, "Releases and updates"). The server offers the APK and tells installed copies about updates.
- **Roll back:** Actions → CI → **Run workflow** on `main`, with the full SHA of an earlier commit. It reuses that commit's image, or rebuilds it.
- **Settings and secrets:** the production `.env` is the SSM parameter `/rudnam/thirty/env`, not a file in this repo.
- **Backups:** nightly database dumps (kept 30 days) and daily disk snapshots (7 days). `./preview.sh --restore <dump>.sql.gz` runs a change against one.
- **Migrations** run on startup and only go forward, and a deploy briefly runs the old and new versions side by side. So every migration must keep the previous release working: adding a table, a nullable column or a column with a default is safe; renaming or dropping a column takes two releases (stop using it, then drop it). Don't roll back past a commit that changed the schema.

### Put a new app on AWS

Until these steps are done, CI only verifies: the deploy job waits for the repository's `AWS_DEPLOY_ROLE_ARN` variable.

1. In rudnam-infra, add the app to `apps` in `terraform/variables.tf` with `live = false`, then `terraform plan` and `apply`. That creates its ECR repository and lets the deploy role and the server use it.
2. Store its production settings: `.env.example`'s variables with real values, as the SecureString `/rudnam/thirty/env` (rudnam-infra README, "App secrets"). Give it a new `POSTGRES_PASSWORD` (`openssl rand -base64 32`).
3. Give the repository the deploy credentials: `scripts/rotate-github-key.sh` in rudnam-infra (it covers every app in `apps`), then set the variables `AWS_DEPLOY_ROLE_ARN` and `DEPLOY_BUCKET` from `terraform output`.
4. Push to `main` and check the deploy job.
5. Set `live = true`, plan and apply. That points the app's DNS name at CloudFront and adds it to Caddy.
6. For the Android app's download, `rudnam-downloads` in rudnam-infra must know the app, so it copies `downloads/thirty/` from the deploy bucket into `downloads/` beside the app's Compose files (where `ANDROID_APK` points). Then set up the `android-release` environment (android/README.md, "Releases and updates").

## Contributing

1. Fork the repository (or branch, if you have write access) and run it locally (Quick start).
2. Make the change, following `CLAUDE.md` (it applies to people too).
3. Run `./verify.sh` until it prints `VERIFY PASSED`, and look at the change with `./preview.sh`.
4. Open a pull request against `main`. CI runs the same checks and attaches screenshots; nothing deploys until it is merged.

You never need production credentials: pull requests, including ones from forks, run without them.

## Configuration

All settings are environment variables (read in `internal/config`).

| Variable | Default | Meaning |
|---|---|---|
| `DATABASE_URL` | required | PostgreSQL connection URL |
| `ADDR` | `:8080` | Listen address |
| `LOG_LEVEL` | `info` | `debug`, `info`, `warn` or `error`. Logs are JSON on stdout. |
| `COOKIE_SECURE` | `true` | Send the session cookie over HTTPS only. Set `false` only for local http. |
| `TRUST_PROXY` | `false` | Read the client IP from the last `X-Forwarded-For` entry, which the reverse proxy adds. Enable only when the app is reachable solely through that proxy. `docker-compose.yml` enables it; `deploy/local.yml` turns it off. |
| `PUBLIC_ORIGIN` | empty | The site's public address, e.g. `https://app.example.com`. Accepted by the CSRF check even if a proxy changes `Host`. |
| `ALLOW_SIGNUP` | `true` | Set `false` to stop new accounts being created. |
| `AUTH_RATE_LIMIT` | `10` | Sign-in and sign-up attempts per minute per client IP. |
| `ANDROID_PACKAGE`, `ANDROID_CERT_FINGERPRINTS` | empty | The Android app's package and signing certificates: Google sign-in returns to `<package>://`, and `/.well-known/assetlinks.json` lists them. See [android/README.md](android/README.md). |
| `ANDROID_APK` | empty | The Android app's APK (`docker-compose.yml` sets `/downloads/thirty.apk`). While the file exists, the site offers it at `/download/thirty.apk`, and copies of the app installed from it are told its version and update from it. Without the setting or the file, nothing is offered. See [android/README.md](android/README.md). |
| `DEMO` | as `ALLOW_SIGNUP` | Offer "Try the demo": each visitor gets a throwaway account with sample data in their language (`internal/demo`), without signing up. It has no password and is deleted when they end it or after a day. |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | empty | Show "Continue with Google" on the sign-in page. Needs `PUBLIC_ORIGIN`. See [Sign in with Google](#sign-in-with-google). |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `MAIL_FROM` | empty, `587` | Email a link to confirm each new account's address, and links to reset forgotten passwords (port 587 with STARTTLS, or 465). `MAIL_FROM` is e.g. `Thirty <no-reply@example.com>`. Needs `PUBLIC_ORIGIN`. Without these, nobody is asked to confirm, and "Forgot your password?" isn't offered. |

### Sign in with Google

1. In the [Google Cloud console](https://console.cloud.google.com/apis/credentials), create a project, set up the OAuth consent screen (External; it asks only for the email address, so Google doesn't need to verify the app), then create an **OAuth client ID** of type *Web application*.
2. Add the authorized redirect URI `https://<your domain>/api/auth/google/callback`, the same origin as `PUBLIC_ORIGIN`.
3. Put the client ID and secret in `.env` as `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET`, and redeploy.

A Google sign-in uses the account with the same email if there is one. If that account's email was never confirmed, its password stops working and its other sessions end, because whoever set the password never proved they own the address.

### Confirming email addresses

With the `SMTP_*` settings, new accounts get an email with a link, and the app shows a reminder until it's opened. People can keep using the app meanwhile. Signing in with Google counts as confirmed. Any SMTP provider works (Resend, Amazon SES, Postmark, or a Gmail account with an app password). The email is in Japanese for someone using the app in Japanese.

The same settings turn on **Forgot your password?** on the sign-in page: it emails a link that works once, for an hour, to choose a new password, which signs out every other session.

## How the code is organized

The code is split by **feature**: each one owns its SQL, HTTP handlers and page. The layers underneath are shared and small.

| Path | What it does |
|---|---|
| `cmd/server/` | Entry point: loads config, connects, migrates, serves, and shuts down cleanly on `SIGTERM`. |
| `internal/config/` | Reads and validates every setting from the environment. |
| `internal/db/` | Connection pool, migrations (`migrations/*.sql`, embedded), shared errors. |
| `internal/httpx/` | HTTP plumbing every feature shares: handlers that return errors, JSON in and out, middleware (security headers, CSRF origin check, logging, panic recovery), rate limiting. |
| `internal/account/` | Feature: sign-up, sign-in, sessions and the `RequireUser` middleware; also Sign in with Google (`google.go`), confirming emails (`verify.go`), password reset (`reset.go`), demo accounts (`demo.go`) and an Android app's bearer-token sign-in (`app.go`). |
| `internal/mailer/` | Sends the app's emails over SMTP (`SMTP_*`). |
| `internal/demo/` | Fills a demo account with sample days (the Android screenshots' month and a bit, with gaps and lines), in English or Japanese, dated in the visitor's time zone. `e2e/seed` adds the same days to the preview. |
| `internal/days/` | Feature: **the days**. Each user's days (what, when, the half hour, the line), synced whole: clients keep their own copy, `PUT` whole days, and the newest `updated_at` wins; `GET` returns what changed since a cursor. |
| `internal/calendar/` | Feature: **calendar**. Optional `.ics` feed per user (`GET`/`PUT`/`DELETE /api/calendar`, `GET /api/calendar/free`) so `When?` can gently show free windows today. |
| `internal/mcp/` | Feature: **MCP**. Streamable HTTP endpoint (`POST /mcp`) and personal API tokens (`/api/tokens`) so AI assistants can read and update days and the thread. |
| `internal/server/` | Wires the features into one handler; serves the web app and the Android app's APK (`download.go`, which reads the APK's version in `apkversion.go`). Its tests run the whole API against a real database. |
| `internal/testdb/` | Gives integration tests an empty, migrated database. |
| `web/src/` | The React app: `api.ts` (typed API client), `App.tsx` (sign-in gate and pages), `components/` (`ui.tsx`: the design system's pill, chips, hairline, line icons), and `features/`: `today/` (the day's moments; `model.ts`, the day's rules ported from `android/core/model`; `store.ts`, the browser's copy of the days in `localStorage`, synced with `/api/days`; `text.ts`, dates and times), `thread/` and `settings/` (the moments' times, appearance, language, the account; kept in this browser). `styles.css` holds the Android app's tokens. `i18n.tsx`, `language.ts` and `locales/ja.ts` translate it (below). |
| `web/public/fonts/` | Inter Tight and Newsreader, self-hosted (Latin subsets of the Android app's fonts, as WOFF2), with their SIL Open Font License texts. |
| `web/landing.html`, `web/src/landing.*` | The introduction page at `/`. Its Japanese is in each element's `data-ja`. |
| `web/privacy.html` | The privacy policy at `/privacy`, which Google Play links to. Keep it true to what the server stores. |
| `e2e/` | Playwright browser tests (`today.spec.js` walks a whole day on a pinned clock; `screens.spec.js` saves every screen; `sample.js` holds the sample days), the throwaway stack that `verify.sh` and `preview.sh` use, and `seed/`, the preview's sample data. |
| `.claude/` | Claude Code hooks: make Docker work in cloud sessions, and stop this folder's preview when a session ends. |
| `deploy/` | Where the app runs: `local.yml` (this machine) and `aws.yml` (production). |
| `downloads/` | Where the server finds the APK it offers (`ANDROID_APK`); empty in the repository. |
| `android/` | The native Android app: `app/` (the activity, navigation), `feature/*` (signing in, today, the thread) and `core/*` (models, the API client, the phone's copy of the data, repositories, the design system). See [android/README.md](android/README.md). |
| `.github/` | CI (`workflows/ci.yml`: verify, the Android app, deploy), the Android release workflows (`android-*.yml`), Dependabot, and `pr-results.sh`, which attaches a pull request's screenshots for `ci-results.sh`. |
| `ci-results.sh` | Downloads a pull request's CI screenshots (browser tests and Android screens). |

### Adding a feature

Follow `days`; a feature is about five files:

1. `internal/db/migrations/00N_<name>.sql`: the tables, numbered one above the highest. Never edit a migration that has been deployed, and never reuse a number, even a deleted one's: a database that ran it would skip the new file.
2. `internal/<name>/<name>.go`: a `Store` (all the SQL, every query scoped by user) and a `Handler` with `Register(mux, requireUser)`. Handlers return errors: `httpx.Errorf(404, "...")` reaches the user, and anything else becomes a logged 500.
3. One line in `internal/server/server.go` to register it.
4. `internal/server/<name>_test.go`: API tests against the real database.
5. `web/src/api.ts` (types and calls), `web/src/features/<name>/` (the page), and `e2e/tests/<name>.spec.js` (a browser test).
6. Optionally, sample data for the preview in `e2e/seed/main.go`.
7. Optionally, the feature in the Android app: its calls in `android/core/network`, a repository in `android/core/data`, and an `android/feature/<name>` module with its screen and strings in English and Japanese (android/README.md, "How the app is built"). The app can be months old on a phone, so the API must stay backward compatible.

### Translating

The app is written in English, and the English is the key: `t('Save')` shows "Save", or its entry in `web/src/locales/ja.ts` in Japanese. A key missing from `ja.ts` fails the type check, so nothing ships half-translated. Use `tn()` for counts and `tx()` for text with elements in it. The server's messages stay in English (old clients show them as they are); list each in `jaServer`, and `errorMessage()` shows it in Japanese. The app sends its language as `Accept-Language`, and `httpx.Language(r)` reads it, for anything the server writes, such as emails.

The language follows the device until someone picks one (the picker in Settings or on the sign-in page, or the switch on the introduction page); the choice is kept in the browser and shared by both pages.

## API

| Method | Path | Auth | Returns |
|---|---|---|---|
| POST | `/api/signup`, `/api/login` | – | `{email}` and a session cookie. Body `{email, password}`. |
| POST | `/api/logout` | – | `204` |
| GET | `/api/me` | user | `{email, has_password, confirm_email, demo}` |
| DELETE | `/api/me` | user | `204`. Deletes the account and all its data. Body `{password}`, or `{email}` for accounts without a password. |
| GET | `/api/auth/options` | – | `{google, demo, reset}`: which ways to sign in exist, whether visitors can try a demo, and whether a forgotten password can be reset by email |
| POST | `/api/demo` | – | Body `{tz}` (the visitor's time zone). Signs in to a new demo account filled with sample data, in the `Accept-Language` language; `201` with `/api/me`'s answer. Only when `DEMO` is on; rate-limited like sign-up. |
| GET | `/api/auth/google`, `/api/auth/google/callback` | – | Sign in with Google (redirects). The Android app adds `app_challenge` (and `app_variant=preview` from the preview build) and is sent back to `<package>://auth` (`internal/account/app.go`). |
| GET | `/api/verify-email?token=` | – | The link in a confirmation email; redirects to the app |
| POST | `/api/verify-email` | user | `204`. Sends the confirmation email again. |
| POST | `/api/password/forgot` | – | Body `{email}`. `204` whether or not an account uses it; if one does, a link to `/app/#/reset?token=…` is emailed (at most one a minute). `404` without the `SMTP_*` settings. Rate-limited like sign-in. |
| POST | `/api/password/reset` | – | Body `{token, password}`, the token from that link (single use, an hour). Sets the password, confirms the email, ends every other session and signs in: returns `/api/me`'s answer. `400` if the link expired or was used. |
| POST | `/api/auth/app-token` | – | For the Android app: trades the one-time code from Google sign-in in the phone's browser for a session token (`internal/account/app.go`). |
| GET | `/api/days?since=<cursor>` | user | `{days, cursor}`: the days changed after `cursor` (`0` or none: all), oldest change first, and the cursor to send next time. A day is `{date, target, at, status, elapsed_ms, run_started_at, rolled_from, completed_at, line, updated_at}`; `status` is `set`, `running`, `paused`, `timeup`, `done` or `rolled`, and `at` is `''`, `before_work`, `lunch`, `after_work`, `before_bed` or a time like `07:30`. |
| PUT | `/api/days/{date}` | user | The day as stored. Body: the whole day. Kept only if its `updated_at` is newer than the stored one's; otherwise the stored day comes back. `400` with the reason if a field is out of bounds (what: 1–140 characters, the line: at most 280). |
| GET | `/api/calendar` | user | `{connected, name?, host?}`: whether an external `.ics` calendar is connected (never returns the secret link). |
| PUT | `/api/calendar` | user | Body `{url}`. Validates and fetches the `.ics` link, saves it, and returns `{connected: true, name, host}`. Not available to demo accounts. |
| DELETE | `/api/calendar` | user | `204`. Disconnects the calendar. Not available to demo accounts. |
| GET | `/api/calendar/free?date=YYYY-MM-DD&tz=<IANA>&from=HH:MM` | user | `{connected, busy, free, unavailable?}`: today's busy blocks and 30+ min free windows from the connected `.ics` feed. |
| GET | `/api/tokens` | user | `{tokens}`: the user's personal API tokens (`id`, `name`, `prefix`, `created_at`, `last_used_at`). Not available to demo accounts. |
| POST | `/api/tokens` | user | Body `{name}` (1–64 characters, up to 20 tokens). Creates a personal API token and returns it once (`token`). |
| DELETE | `/api/tokens/{id}` | user | `204`. Revokes the token. |
| POST | `/mcp` | bearer token | Streamable HTTP Model Context Protocol (JSON-RPC 2.0) endpoint exposing tools to read and update days and the thread (`list_days`, `get_day`, `get_thread`, `set_day`, `start_day`, `pause_day`, `finish_day`, `roll_day`, `set_line`). Advertises OAuth 2.1 metadata on `401`. |
| GET | `/.well-known/oauth-protected-resource`, `/.well-known/oauth-authorization-server` | – | OAuth 2.1 discovery metadata for MCP clients. |
| POST | `/oauth/register` | – | RFC 7591 Dynamic Client Registration for MCP clients. |
| GET | `/oauth/authorize` | – | OAuth 2.1 PKCE authorization entry point; redirects to the consent screen in the app. |
| POST | `/oauth/token` | – | OAuth 2.1 token exchange (`authorization_code` with PKCE S256, and `refresh_token`). |
| GET, POST | `/api/oauth/client`, `/api/oauth/approve` | user | Loads client info and approves an OAuth 2.1 authorization request from the consent screen. |
| GET | `/api/downloads` | – | `{android: {url, size, updated, version, version_name, changelog?} \| null}`: the APK, while there is one (`ANDROID_APK`). `version` is its `versionCode`, which the app compares with its own. `?since=<versionCode>` keeps only the `changelog` entries newer than that. |
| GET | `/download/thirty.apk` | – | The Android app, or `404` |
| GET | `/healthz` | – | `{status: "ok", version}` if the database is reachable, else `503` |

Errors are `{"error": "message"}` with a matching status code. Requests that change data must come from the site itself (the `Origin` check) or carry the Android app's bearer token, and the session cookie is `HttpOnly` and `SameSite=Lax`.

### MCP

Thirty exposes a stateless Streamable HTTP MCP server at `/mcp` with OAuth 2.1 (PKCE + Dynamic Client Registration) and personal API tokens:

- **URL-only setup (OAuth 2.1):** Paste `https://<your-domain>/mcp` into any spec-compliant MCP client (Claude, ChatGPT, VS Code, Cursor, Gemini CLI, etc.). The client discovers `/.well-known/oauth-protected-resource`, opens Thirty in your browser to sign in and approve access, and refreshes tokens automatically. Connected clients appear in **Settings → MCP** and can be revoked there.
- **Personal API token (for scripts or clients without OAuth):** Open **Settings → MCP**, create a token, and pass `Authorization: Bearer <token>` to `https://<your-domain>/mcp`.
