# 0021. Sessions: encrypted in Postgres, one realm per browser, ended by the API or Keycloak

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

With the backend-for-frontend ([0019](0019-backend-for-frontend-login.md)), the API holds each
person's Keycloak tokens in a server-side session, and the browser only has a cookie. Four
things were left open: where those sessions are stored and in what form, what happens when one
browser signs in to both realms, how the realms' lifetimes ([0020](0020-realm-policies.md):
applicants 30 minutes idle and 10 hours at most, admins 15 minutes and 8 hours) are enforced,
and whether ending a session in Keycloak ends it in the API too.

## Options considered

Where sessions live:

1. **In the API's memory.** Good: nothing to set up. Bad: everyone is signed out when the API
   restarts, and a second instance wouldn't know the first's sessions.
2. **In Postgres (Spring Session JDBC).** Good: sessions survive restarts and deploys, and any
   instance can serve any request, with the database already running. Bad: two queries per
   request, and a table that holds tokens.
3. **In Redis.** Good: fast, and built for data that expires. Bad: one more service to run,
   secure and back up, for traffic this app won't have.

One browser, two realms:

1. **One session, one realm.** Signing in to the other realm replaces the session.
2. **A session per realm.** Two cookies, so the same browser can be an applicant and an admin
   at once. Bad: every request has to say which one it means, and an admin page could act
   with an applicant's tokens.

What a stored session looks like:

1. **Spring Session's default:** Java serialization, readable by anyone with the table. Bad:
   tokens and personal data in plain form, and a changed row is turned back into Java objects,
   a well-known way to make a service run someone else's code.
2. **JSON, encrypted with a key kept outside the database.** Good: a copy of the table shows
   nothing, and a changed row is refused. Bad: a key to manage, and a little code.

Lifetimes:

1. **Keycloak's session settings alone.** Bad: the API only asks Keycloak when it refreshes a
   token, so an active API session could outlive Keycloak's maximum.
2. **The API enforces both itself.** The idle timeout is the session's own; the maximum is
   checked on every request.

Sessions ended in Keycloak (an admin signs someone out, or a person signs out elsewhere):

1. **Nothing.** The API session lives on until it times out.
2. **Back-channel logout** (OpenID Connect): Keycloak posts a signed logout token to the API,
   which ends the sessions from that Keycloak session. Spring Security's own version keeps a list
   of sessions in memory; the sessions are already in Postgres, indexed by person, so the API
   looks them up there.

## Decision

- **Sessions in Postgres**, through Spring Session JDBC. The table is created by a Flyway
  migration copied from Spring Session's own schema, not by Spring Session at start-up, so the
  app's database role still can't change the schema ([0015](0015-java-service-foundations.md)).
- **Each attribute stored as JSON, then encrypted** with AES-256-GCM, with a key from the
  API's configuration (`SESSION_ENCRYPTION_KEY`). JSON is read back only into the classes
  Spring Security's Jackson modules allow. A row that doesn't decrypt or doesn't match counts as
  absent: that session is signed out. Keycloak's tokens are kept in the session too, not in
  Spring Boot's default in-memory map, so they end with it.
- **One session, one realm per browser.** Every sign-in gives the session a new id (against
  session fixation) and drops the other realm's tokens.
- **Back-channel logout** from both realms, matched by Keycloak session (`sid`): ending one
  Keycloak session ends only the API session that came from it.
- **The API enforces both lifetimes.** Signing in sets the session's idle timeout to its
  realm's. The time of sign-in is kept in the session, and a filter ends the session once the
  realm's maximum has passed, however active it was. The cookie is `SESSION`: HttpOnly,
  SameSite=Lax, and Secure wherever the app is served over HTTPS.

## Why

- Postgres is the senior default here: it's already running and backed up, restarts don't sign
  everyone out, and the API can scale out later without changing anything.
- A session that can only belong to one realm makes "which realm is this?" a single answer,
  which is what the realm rule ([0008](0008-keycloak-two-realms.md)) checks.
- A maximum the API enforces itself holds whatever Keycloak's token settings are.
- Encryption makes the session table no more useful to someone with a copy of the database
  than to anyone else, and JSON removes the deserialization risk.
- Back-channel logout makes Keycloak the place to end a session, as an admin would expect.

## Trade-offs accepted

- Each request reads, and often writes, the session row: two small queries.
- **Session ids are stored as they are, not hashed.** Someone who can read the live table can
  still put an id in a cookie and act as that person until the session ends. Hashing them
  needs a custom wrapper around Spring Session; reading the live database already means being
  deep inside. The short lifetimes limit the window.
- Changing the encryption key signs everyone out. The default key in `application.yaml` is
  public and only for local development.
- Back-channel logout needs Keycloak to reach the API. Locally that's
  `host.docker.internal:8091`; on Linux the API then has to listen on more than 127.0.0.1.
- Someone who is an applicant and an admin has to sign in again to switch.

## Consequences

- `V2__sessions.sql` creates `SPRING_SESSION` and `SPRING_SESSION_ATTRIBUTES`; upgrading Spring
  Session means checking its schema for changes.
- Tests check the idle timeout per realm in the table, the maximum with a clock moved forward,
  that signing in to the other realm leaves only its own tokens, that the stored rows show no
  tokens or personal data, that a changed row or another key is refused, and that ending one
  Keycloak session ends only that API session.
- The realm files set each client's back-channel logout URL from `${API_BACKCHANNEL_URL}`.

## Revisit when

Requests are frequent enough that the session queries show up in latency (Redis); people need
to be applicants and admins at once; the app is deployed (keys from a key service, hashed session
ids).
