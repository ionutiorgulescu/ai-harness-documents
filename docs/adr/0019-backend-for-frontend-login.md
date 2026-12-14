# 0019. Sign-in through the API as a backend-for-frontend; no tokens in the browser

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

Applicants and admins sign in with Keycloak over OpenID Connect, each in their own realm
([0008](0008-keycloak-two-realms.md)). Somebody has to hold the tokens Keycloak issues and use
them on every call to the API. The web app shows personal data (names, CNPs, identity documents),
and admins see everyone's ([0012](0012-personal-data-posture.md)). Where the tokens live decides
what a cross-site scripting (XSS) bug could do: one injected script in the page is enough to read
anything the page's JavaScript can read.

The IETF's current advice for this situation is
[RFC 10017, OAuth 2.0 for Browser-Based Applications](https://www.rfc-editor.org/rfc/rfc10017)
(Best Current Practice, 2026). It describes the three options below and ranks them by how much
an attacker who runs code in the page can do.

## Options considered

1. **Single-page app with PKCE.** The React app signs in with Keycloak itself
   (e.g. `oidc-client-ts`), keeps the access token in memory and sends it as a `Bearer` header;
   the API only validates tokens. Good: the most common setup; the API stays stateless. Bad: the
   tokens are in the browser, so an XSS bug can send them to an attacker, who can then call the
   API from anywhere until they expire (longer, with a refresh token).
2. **Token-mediating backend.** The API does the sign-in and keeps the refresh token, but hands
   the access token to the page. Good: no refresh token in the browser. Bad: the access token is
   still exposed to XSS; most of the work of option 3 for part of its benefit.
3. **Backend-for-frontend (BFF).** The Java API does the whole sign-in (authorization code with
   PKCE, as a confidential client), keeps every token on the server, and gives the browser only
   an HttpOnly session cookie that JavaScript can't read. Good: no token can be stolen from the
   page. Bad: the API keeps sessions, and cookie-based requests need CSRF protection.

## Decision

Option 3.

- **The Java API is the OpenID Connect client** (Spring Security `oauth2Login`): one client
  registration per realm, `applicants` and `admins`, each a confidential client in Keycloak with
  its secret in `.env`.
- **The browser holds one cookie:** HttpOnly, `SameSite=Lax`, `Secure` outside local
  development, with an idle timeout per realm (admins shorter).
- **CSRF:** every request that changes something carries a token the web app reads from a
  separate cookie and sends back in a header (Spring's cookie-to-header pattern).
- **Same origin:** the web app and the API are served from one origin (the Vite proxy locally),
  so the cookie needs no cross-site rules and there is no CORS.
- **Which realm, not only which role:** the session records the realm the person signed in to;
  admin endpoints require the `admins` realm, applicant endpoints the `applicants` realm.
- **`GET /me`** tells the web app who is signed in and from which realm; the web app never
  decodes a token.
- **Sign-out** ends the API session and the Keycloak session.

## Why

No token can be stolen from the browser. With personal data and admin access at stake, an XSS
bug should at most act inside an open page, not hand out credentials that work from anywhere.
RFC 10017 recommends this option for exactly this kind of app.

## Trade-offs accepted

- **The API keeps state:** a session per signed-in person. Where sessions live (memory or
  Postgres) is decided in phase 2, step 2.4.
- **CSRF protection** is needed, because the browser sends the cookie on its own; with
  `SameSite=Lax` and the header token, both layers must be kept.
- **More setup in the API:** two client registrations, session settings, and the forwarded
  headers that let the API build redirect URLs through the web app's origin.
- **Other clients** (a mobile app, a partner's system) can't use the cookie; they would need
  bearer tokens, which the API doesn't accept yet.

## Consequences

- The React app has no OpenID Connect library and stores nothing about the login.
- The sign-in, callback and sign-out paths go through the web app's origin, so the Vite proxy
  forwards them to the API.
- Tests sign in against a real Keycloak (Testcontainers) with the repo's realm files.

## Revisit when

A client that isn't this web app needs the API: then the API also accepts bearer tokens for
those clients, and the browser keeps the BFF.
