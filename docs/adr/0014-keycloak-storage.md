# 0014. Keycloak stores its data in its own database in the app's Postgres

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

Keycloak ([0008](0008-keycloak-two-realms.md)) needs storage for realms, users and sessions. The
app already runs a Postgres instance. Applicant and admin accounts must survive restarts, and
the app must not be able to read Keycloak's data (password hashes, sessions), nor the reverse.

## Options considered

1. **Its own database and user in the same Postgres instance.** Good: survives restarts, one
   container less, separated by database and role. Bad: shares the instance's resources and its
   superuser.
2. **A separate Postgres container.** Good: the strongest separation, as in production. Bad: more
   memory, one more service.
3. **Keycloak's built-in development storage.** Good: no setup. Bad: not supported for
   production, lost when its volume is reset, nothing to show about a real setup.

## Decision

Option 1. A setup script creates the `keycloak` role and database when the Postgres volume is
first created, and removes the default `CONNECT` right on both databases, so each role can only
reach its own.

## Why

Durable accounts and a real database setup, without another container, and with each side
unable to reach the other's data.

## Trade-offs accepted

- Postgres's superuser can read both databases. It is used only for setup and migrations; the
  app connects as its own non-superuser role (step 1.5).
- A heavy load on one side slows the other; irrelevant locally.
- `pnpm infra:reset` deletes the Keycloak data too. Realms are imported from files in the repo
  (phase 2), so they come back on the next start.

## Consequences

- Checked on 2026-12-14: the `keycloak` user is refused by the app's database ("does not have
  CONNECT privilege"), and Keycloak created its tables in its own database.

## Revisit when

The app is deployed: then Keycloak gets its own database server.
