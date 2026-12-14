# 0008. Keycloak with separate realms for applicants and admins

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

Applicants have accounts and see their own applications
([0009](0009-applicant-accounts.md)). Admins review applications and see everyone's personal
data. The admin page must be reachable only by admins.

## Options considered

1. **Keycloak, one realm**, roles `applicant` and `admin`. Good: one setup. Bad: one wrong role
   assignment gives an applicant admin access; same login policies for both.
2. **Keycloak, two realms.** Good: separate users, tokens and policies. Bad: the API must trust
   two token issuers; more setup.
3. **Login built into the app** (hashed passwords, sessions). Good: no extra service. Bad:
   security-critical code written by hand; nothing to show about standard identity setups.
4. **Cognito on LocalStack.** Good: AWS-shaped. Bad: some features need a paid plan.

## Decision

Option 2: Keycloak in Docker, an `applicants` realm and an `admins` realm, login with OpenID
Connect.

## Why

- **Stronger isolation:** an applicant token can never be valid for admin endpoints, even if a
  role is assigned by mistake.
- **Different policies:** admins get stricter rules (no self-registration, MFA, shorter
  sessions); applicants register themselves.
- **Mirrors real setups:** customer identity and staff identity are usually kept apart.

## Trade-offs accepted

- The API validates tokens from two issuers and must map each endpoint to the right one.
- Two realm configurations to keep in the repo and import at start-up.
- One more service to run locally.

## Consequences

- Admin endpoints accept only tokens from the `admins` realm; applicant endpoints only from the
  `applicants` realm. Tests cover both directions.
- Realm settings are exported to the repo so a fresh clone gets the same setup.

## Revisit when

A single person needs to be both applicant and admin, or Keycloak's footprint becomes a problem.
