# Phase 2: login

Goal: **applicants and admins can sign in**, each in their own Keycloak realm, and the API knows
who is calling and from which realm. Nothing is submitted yet; the pages behind the login are
placeholders until phase 4 (applicants) and phase 8 (admins).

## Done when

- A new applicant registers, receives a real verification email (Brevo), confirms it and signs
  in; the web app shows their name and a sign-out button.
- An admin signs in with a password and an authenticator-app code and reaches the admin page.
- An applicant's session is refused on admin endpoints, and an admin's on applicant endpoints,
  each tested.
- No token ever reaches the browser: the browser only holds an HttpOnly session cookie.
- A fresh clone gets both realms, their clients and a synthetic test user per realm from
  `pnpm infra:up`.
- CI covers the login paths, and the phase pull request is green.

## Agreed for this phase

| Topic        | Decision                                                                                                                                                                             |
| ------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| Login flow   | **Backend-for-frontend.** The Java API does the OpenID Connect login (authorization code + PKCE) and keeps the tokens server-side; the browser gets only an HttpOnly session cookie. |
| Verify email | **Brevo SMTP**, as for every other email ([ADR 0010](../adr/0010-email-via-brevo.md)): real emails to real inboxes. The SMTP key lives only in `.env`.                               |
| Admin MFA    | **Authenticator app (TOTP)**, set up at the admin's first sign-in.                                                                                                                   |
| Login look   | **Keycloak's default theme** for now; theming comes with the UI work later.                                                                                                          |

Already decided while planning ([ADR 0008](../adr/0008-keycloak-two-realms.md),
[ADR 0009](../adr/0009-applicant-accounts.md)): two realms, `applicants` and `admins`;
applicants register themselves and verify their email; admins don't self-register, use MFA and
have shorter sessions; realm settings are in the repo and imported at start-up.

## How it fits together

```mermaid
sequenceDiagram
    participant B as Browser
    participant W as Web app (Vite, same origin)
    participant A as Java API (BFF)
    participant K as Keycloak (applicants or admins realm)
    B->>W: click "Sign in"
    W->>A: /api/oauth2/authorization/applicants
    A->>B: redirect to Keycloak (code + PKCE)
    B->>K: sign in (and register, verify email)
    K->>B: redirect back with a one-time code
    B->>A: /api/login/oauth2/code/applicants?code=…
    A->>K: exchange code for tokens (server to server)
    A->>B: HttpOnly session cookie, redirect to the app
    B->>A: /api/me (cookie)
    A->>B: { name, realm }
```

NestJS terms: the API plays the part of `passport-openidconnect` plus `express-session`. The
React app never sees a JWT; it asks the API "who am I?" and sends the session cookie.

## Steps

Each step ends with something you can run or see. We stop after each one.

### 2.1 Decisions on record

ADRs for the choices above: **0019 backend-for-frontend login** (with the single-page-app
option and why it lost), and the realm details as they're settled (MFA, email, theme in the same
ADR or 0008 updated, whichever reads better; I'll show you).

_You see:_ the ADRs, before any code.

**Done (2026-12-14).** [ADR 0019](../adr/0019-backend-for-frontend-login.md): the
backend-for-frontend, citing RFC 10017 (the IETF's best practice for browser-based apps, 2026),
with the single-page app and token-mediating backend as the options that lost.
[ADR 0020](../adr/0020-realm-policies.md): TOTP, Brevo for Keycloak's emails, the default theme.

### 2.2 Realms as code (`infra/keycloak/`)

One file per realm, imported when Keycloak starts:

- **`applicants`:** self-registration, email as the username, email verification required, a
  password policy, brute-force protection.
- **`admins`:** no registration, TOTP required at first sign-in, shorter session lifetimes,
  brute-force protection.
- In each: one confidential client for the API (redirect URIs through the web app's origin),
  and one **synthetic** test user. Client secrets and test passwords come from `.env`, never the
  files.

Keycloak only imports a realm that doesn't exist yet, so changing these files means
`pnpm infra:reset`. That's acceptable locally; the step records it.

_You see:_ both realms in the Keycloak console after `pnpm infra:up`; the applicants realm's
login page has a "Register" link, the admins realm's doesn't.

**Done (2026-12-14).** `infra/keycloak/realms/applicants.json` and `admins.json`, imported by
`start-dev --import-realm`. Sessions: applicants idle 30 min, max 10 h; admins idle 15 min, max
8 h; access tokens 5 min. Passwords (both realms): at least 15 characters, no composition rules,
not the username or email (NIST SP 800-63B-4). Brute-force protection: 5 failures, then
waits up to 15 min. Secrets and test passwords are `${...}` placeholders filled from the
environment at import. Checked against the running Keycloak: every setting applied; the
applicants login page offers "Register", the admins page doesn't; a redirect to another site
and a sign-in without PKCE are refused. Learned: a `requiredActions` list in a realm file
replaces Keycloak's built-in list, so the admins file carries the full list, with
`CONFIGURE_TOTP` as a default action; a new admin created in the console must set up TOTP.
Registration can't send its verification email until step 2.3.

### 2.3 Brevo for Keycloak's emails (needs you)

You create the Brevo account (if not yet), verify a sender address and create an SMTP key; you
put the key in `.env` yourself, so it never passes through the chat. The applicants realm sends
through Brevo's SMTP relay.

_You see:_ register a test applicant with an inbox you own; the verification email arrives;
the link confirms the account.

**Done (2026-12-14).** The applicants realm sends through Brevo's SMTP relay
(`smtp-relay.brevo.com`, port 587 with STARTTLS). The login, key and sender come from `.env`
(`BREVO_SMTP_LOGIN`, `BREVO_SMTP_KEY`, `EMAIL_FROM`). Brevo has two kinds of credential: an
**SMTP key** for SMTP (Keycloak) and an **API key** for its HTTP API (the app's own emails,
phase 4). A real "verify your email" message was sent through Keycloak and arrived. Its link pointed at
`localhost:8080`, Keycloak's address inside its container, because Keycloak builds links from
the request's address; `KC_HOSTNAME` now fixes it to `http://127.0.0.1:8180` for links and the
token issuer alike. Then a registration from the account page with a real inbox: the email
arrived, its link opened on `127.0.0.1:8180`, and the account was verified.

### 2.4 The API signs people in (Spring Security as the BFF)

- The contract first: `GET /me` (who is signed in, and in which realm), sign-out, and a `401`
  problem response.
- Two OpenID Connect client registrations, `applicants` and `admins`; sign-in starts at
  `/oauth2/authorization/{realm}`.
- The session cookie: HttpOnly, SameSite=Lax, a short idle timeout, longer for applicants than
  admins. CSRF protection for every request that changes something (the cookie-to-header
  pattern the web app reads).
- **Which realm, not only which role:** `/admin/**` requires a session from the `admins`
  realm, applicant endpoints one from `applicants`. A placeholder endpoint on each side proves
  it.
- Sign-out ends both the API session and the Keycloak session.
- Tests against a real Keycloak (Testcontainers) with the same realm files: sign in to each
  realm, the cross-realm refusals both ways, CSRF required, sign-out.

_You see:_ in a browser, `/api/oauth2/authorization/applicants` takes you to Keycloak and
back, and `/api/me` shows your name; with no session, `/api/me` is `401`.

**Done (2026-12-14).** The contract came first: `/me`, `POST /logout` (which returns Keycloak's
sign-out address for the web app to open, since a `fetch` can't follow a redirect to another
site), `/applicant/ping` and `/admin/ping`, and `401`/`403` as problem responses. The client
registrations are written in code, not discovered from Keycloak at start-up, so the API and its
image test start without Keycloak; the issuer is still checked on every ID token. Sessions live
in Postgres ([0021](../adr/0021-sessions.md)), each realm with its own idle and maximum
lifetime. Ten tests sign in through Keycloak's real login form, in a Testcontainers Keycloak
with the repo's realm files. They cover:

- `401` without a session;
- each realm landing on its page and refused the other's area;
- no token reaching the browser;
- a code stolen from another browser signing nobody in;
- the second realm replacing the first;
- both lifetimes;
- sign-out needing the CSRF header and ending both sessions.

Loosening the realm rule or the maximum lifetime on purpose made four of them fail. In the
browser pane, through the web app's proxy, the test applicant signed in and `/api/me` showed
Ana Test. JavaScript could read only `XSRF-TOKEN`, not `SESSION`. Along the way: Keycloak
refuses to start with an empty `EMAIL_FROM` (the realm's sender), so the compose default is now
`no-reply@example.test`. A fresh clone without `.env` would have failed.

Then two hardening changes, after asking what someone with the database could do:

- **Sessions are stored encrypted, as JSON.** Spring Session's default is Java serialization
  that anyone with the table can read, and a changed row could make the API run code. Each
  attribute is now JSON, encrypted with AES-256-GCM and a key from config. A changed row, or one
  written with another key, counts as absent.
- **Back-channel logout.** Ending a session in Keycloak, or signing out there, now ends the API
  session that came from it, and only that one: the `sid` is matched.

Two of Spring's defaults kept state in the API's memory, against
[0021](../adr/0021-sessions.md): Keycloak's tokens, and the list of sessions for back-channel
logout. Both now live in the Postgres session. Keeping the tokens across sign-in meant letting
Spring change the session id (its default) and dropping the other realm's tokens explicitly. A
refused request no longer creates a session either. 13 sign-in tests and 7 storage tests cover
it, and each rule failed its test when loosened on purpose. In the browser pane:

- the stored rows showed no email or token;
- ending the Keycloak session from its admin CLI signed the browser out;
- a full sign-out made Keycloak ask for the password again.

### 2.5 The web app: sign in, sign out, guarded pages

- React Router: a public home page, the applicant area, and `/admin`, each guarded by `/me`
  and the realm it reports.
- "Sign in" and "Register" for applicants on the home page; the admin sign-in only at
  `/admin`, not linked from public pages.
- A header with the signed-in name and "Sign out". Types regenerated from the contract.
- Tests for each guard (signed out, wrong realm, right realm).

_You see:_ the whole journey in the browser: register, verify, sign in, sign out.

**Done (2026-12-15).** [ADR 0022](../adr/0022-web-routing-and-guards.md): React Router 8 in data
mode, where each route's loader asks `/me` (cached by TanStack Query for 10 seconds) before the
page renders. Applicants now land on `/applications`; `/` sends signed-in visitors to their
area. "Register" opens Keycloak's registration form directly: the API adds OpenID Connect's
`prompt=create` when asked with `?register`, for applicants only, and a test against the real
Keycloak shows the form. `/admin` shows a "Sign in as admin" button when signed out and an
explanation to applicants; nothing redirects to Keycloak on its own. Sign-out sends the CSRF
header, then opens Keycloak's sign-out page. Thirteen web tests cover each guard (signed out,
wrong realm, right realm), sign-out, an API that is down and an unknown address; loosening either
realm check made a test fail. In the browser pane: the registration form opened, the test
applicant signed in and landed on `/applications` with their name in the header, `/admin`
explained it was for admins, sign-out went through Keycloak and back home, and the next sign-in
asked for the password again.

### 2.6 Admin sign-in with MFA

The test admin signs in, scans the QR code with an authenticator app, and enters the code. A
test checks the realm requires TOTP, so it can't be turned off by accident. Also checked here:
whether an admin can remove their own authenticator (Keycloak's `delete_credential` action) and
then sign in with a password only; if so, the admins' sign-in flow makes the code required
rather than conditional.

_You see:_ the admin journey in the browser, with your authenticator app.

**Done (2026-12-15).** The check found a real gap. With Keycloak's default sign-in flow, the code
is conditional: it is asked only from admins who already have an authenticator. An admin whose
authenticator was deleted (by themselves, through `delete_credential`, or in the console), or
whose "set up TOTP" action was cleared, signed in with a password alone; two tests showed it. The
admins realm now has its own flow, `admins browser`, with the password and the code both
required, and an explicit TOTP policy ([0020](../adr/0020-realm-policies.md)). Five tests in
`AdminMfaTest` sign in through Keycloak's real pages, with codes generated as an authenticator
app does; the two failing ones pass. `SignInTest` no longer signs admins in with a password
alone: each admin sign-in there is a fresh admin who sets up an authenticator, because a code
can't be used twice. 48 Java tests pass. The local realm got the flow through the admin CLI,
keeping its accounts. In the browser, with a real authenticator app: the QR code at the first
sign-in, the admin page, and a code asked again at the next sign-in.

### 2.7 Checks, CI and docs

- The cross-realm tests and the Keycloak tests run in CI (Testcontainers on GitHub's runners).
- README (how to sign in locally, the test users), `.env.example`, the private note
  `.local/notes/phase-2.md`.
- The phase pull request, green.

_You see:_ the pull request with CI green; then you merge.

**Done (2026-12-15).** The Java job already ran the Keycloak tests (Testcontainers works on
GitHub's runners); its description now says so. Images got their own decision
([0023](../adr/0023-image-scanning-and-patching.md)): every image pinned by digest; Trivy fails
CI on fixable HIGH and CRITICAL findings in our two images, and a weekly workflow reports on all
five to the Security tab. The first scan found fixable issues in both of our images (glibc,
OpenSSL, zstd, and old libraries bundled in pip); the runtime stages now install security
updates at build, the gateway drops pip, and both scan clean and pass their health checks.
README, `.env.example` and the private note `.local/notes/phase-2.md` are up to date.

## To decide during this phase

These come up as we reach the step; I'll ask, and each answer gets an ADR if it shapes the
system.

- **Where sessions live (2.4):** decided: Postgres ([0021](../adr/0021-sessions.md)).
- **Session lifetimes (2.2, 2.4):** the actual numbers for applicants and admins.
- **Applicant password policy (2.2):** length and rules.
- **One browser, two roles (2.4):** decided: the second sign-in replaces the first
  ([0021](../adr/0021-sessions.md)).
