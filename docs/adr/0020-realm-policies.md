# 0020. Realm policies: TOTP for admins, verification email through Brevo, default login pages

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

[0008](0008-keycloak-two-realms.md) decided two realms with different rules: admins use a
second factor, applicants register themselves and verify their email
([0009](0009-applicant-accounts.md)). Three details were left open: which second factor, which
mail service sends Keycloak's emails, and whether the login pages look like the app.

## Options considered

Second factor for admins:

1. **Authenticator app (TOTP).** Six-digit codes from any authenticator app, set up at the
   first sign-in. Good: works with any phone, built into Keycloak, easy to show. Bad: a code
   can be phished by a fake login page.
2. **Passkeys (WebAuthn).** Good: phishing-resistant, the modern choice. Bad: harder to test
   automatically and to demo on another machine.

Mail service for verification emails:

1. **Brevo SMTP relay.** Good: one mail service for everything
   ([0010](0010-email-via-brevo.md)); real delivery is tested. Bad: needs an account, a verified
   sender and an SMTP key, even locally.
2. **Mailpit locally.** A local mail catcher with a web inbox. Good: no account, nothing leaves
   the machine. Bad: Keycloak's emails would go one way and the app's another, against 0010.

Login pages:

1. **Keycloak's default theme.** Good: no work. Bad: the pages don't look like the app.
2. **A custom theme now.** Good: one look throughout. Bad: a step of cosmetic work and
   Keycloak's theme tooling to learn, before the app's own look exists.

## Decision

- **Admins: TOTP, required.** Set up at the first sign-in and required at every sign-in after.
  The admins realm has its own browser flow, `admins browser`, where the password and the code
  are both **required** (added in step 2.6). Keycloak's default flow asks for a code only from
  people who already have an authenticator, so an admin whose authenticator was deleted, or
  whose "set up TOTP" action was cleared, got in with a password alone. With the code required,
  such an admin must set up a new authenticator first. The TOTP policy is written out: 6 digits,
  30 seconds, HMAC-SHA1 (what authenticator apps expect), and a code can't be used twice.
- **Applicants' verification email: Brevo's SMTP relay.** The SMTP key is only in `.env`.
- **Default login pages** for now.

## Why

- TOTP is the second factor any admin can set up today, and it's straightforward to demo.
- One mail service for every email keeps 0010's reason: delivery is tested for real.
- The app's own look is designed later (phases 4 and 9), so a theme now would be redone then.

## Trade-offs accepted

- TOTP can be phished, unlike passkeys.
- Every local setup needs a Brevo account and SMTP key before an applicant can register.
- Signing in leaves the app's look for Keycloak's.

## Consequences

- Tests sign in through Keycloak's real pages with generated codes (`AdminMfaTest`): a new admin,
  and the repo's own test admin, must set up an authenticator; every later sign-in needs a code
  and refuses a wrong one; an admin whose setup was cleared, or whose authenticator was deleted,
  can't get in with a password alone. The last two failed with Keycloak's default flow.
- An admin who loses their phone can't sign in until someone removes the old authenticator in
  the console; at the next sign-in they set up a new one. There are no recovery codes yet.
- `.env.example` lists the Brevo SMTP settings with an empty key. Brevo's SMTP key (used here)
  is a different credential from its API key (the app's own emails, phase 4).

## Revisit when

Admins need phishing-resistant sign-in (passkeys); the app's look is settled (a theme).
