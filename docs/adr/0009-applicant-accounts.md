# 0009. Applicants have accounts

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

After submitting, an applicant needs to know what happens to the application, and may need to
act on it.

## Options considered

1. **Email only.** Good: simplest. Bad: no way to check status or fix a document.
2. **A private status link** in the email. Good: no account. Bad: anyone with the link sees
   personal data; links leak.
3. **An account** (Keycloak, [0008](0008-keycloak-two-realms.md)). Good: the applicant sees all
   their applications and their status, behind a login. Bad: registration step before applying.

## Decision

Option 3.

## Why

Applicants can see all their applications and the status of each, behind a real login instead
of a shareable link.

## Trade-offs accepted

An applicant must register (and verify the email) before applying.

## Consequences

- Every application belongs to an applicant account; the API only returns an applicant's own
  applications.
- The email address on the account and the one in the form may differ; which one is used for
  notifications is decided in phase 4.

## Revisit when

Registration turns out to stop people from applying.
