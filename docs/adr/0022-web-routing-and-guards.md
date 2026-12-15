# 0022. Web pages: React Router loaders check the session before a page renders

- **Status:** Accepted
- **Date:** 2026-12-15

## Context

The web app has three kinds of page: the public home page, the applicant area and the admin
area. Which one a visitor may see depends on whether they are signed in and to which realm
([0008](0008-keycloak-two-realms.md)). The browser holds no token
([0019](0019-backend-for-frontend-login.md)), so the only way to know is to ask the API
(`GET /me`). The API enforces every rule itself; the web app's guards decide only what to show.

Three smaller questions came with it: where applicants land after signing in, how "Register"
reaches Keycloak's registration form, and what `/admin` shows to someone who isn't an admin.

## Options considered

Guards:

1. **React Router's data mode: loaders.** Each route's loader asks `/me` (through the TanStack
   Query cache) before the page renders, and redirects when the realm is wrong. Good: no flash of
   the wrong page or of a loading state; the guard is one function per route, like a NestJS guard
   in front of a controller. Bad: the router is created with the query cache, and route
   definitions are objects rather than JSX.
2. **Guard components** (`<RequireRealm>` around a page, calling `useQuery`). Good: plain
   `<Routes>`, familiar. Bad: every guarded page first renders a loader, then the page or a
   redirect; guards live in the component tree, where they are easier to forget.

Register: the button opens Keycloak's sign-in page, which links to registration (no API change);
or the API adds OpenID Connect's `prompt=create` when asked (`?register`), which opens the
registration form directly.

`/admin` for non-admins: an automatic redirect to the admins realm's sign-in; or a page with a
"Sign in as admin" button, and an explanation for applicants.

## Decision

- **Loaders** (option 1), with React Router 8 in data mode. `/me` is cached for 10 seconds, so a
  change of page within that time doesn't ask again, and an expired session is noticed on the
  next one. The header reads the same cache.
- **Pages:** `/` is public; a signed-in visitor is sent to their area. Applicants land on
  `/applications` (the API's landing path for the realm), admins on `/admin`.
- **Register** sends the browser to `/api/oauth2/authorization/applicants?register`; the API adds
  `prompt=create`, for the applicants realm only.
- **`/admin`** is not linked from public pages. Signed out, it shows a "Sign in as admin" button;
  to an applicant, it explains the area is for admins and offers sign-out. Nothing redirects to
  Keycloak on its own.
- If `/me` fails for any reason other than 401, the page shows an error, not the signed-out view.

## Why

A guarded page should never appear, even briefly, to the wrong person, and the check should sit
in one obvious place per route. Loaders give both. The registration form directly is one click
fewer for the people we most want to keep. An `/admin` that redirects to a login page on its own
would advertise the admin sign-in to anyone who types the address.

## Trade-offs accepted

- Each page change may wait for `/me` (at most every 10 seconds); the request is small and local.
- `prompt=create` is a newer OpenID Connect extension. Keycloak supports it, and a test signs in
  against the real Keycloak to prove it; another provider might not.
- The admin page is public at a guessable address. It shows only a sign-in button; the admins
  realm's own protections (MFA, brute-force limits) do the rest.

## Consequences

- New pages are added in `src/app/routes.tsx` with a loader; `requireRealm` covers the usual case.
- Tests render the real routes with a memory router and a stubbed API, one case per guard
  (signed out, wrong realm, right realm).

## Revisit when

The app needs server rendering, or page changes become slow enough that waiting for `/me` shows.
