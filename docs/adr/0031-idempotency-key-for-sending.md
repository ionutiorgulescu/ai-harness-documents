# 0031. Sending an application carries an idempotency key

- **Status:** Accepted
- **Date:** 2026-12-16

## Context

An application is sent in one request with all its files ([0027](0027-uploads-through-the-api.md)),
up to about 50 MB. The same application can arrive twice: a double click, or a retry after the
answer was lost, for example when a slow upload times out in the browser after the API has
already saved it. Each copy would be a second application for the agent and the admins, and a
second email.

## Options considered

1. **An idempotency key.** The form makes a random key when it opens and sends it in an
   `Idempotency-Key` header; the API keeps it with the application and answers a repeated key
   with the application already saved. Good: exact, and covers retries, not only clicks. Bad: a
   column, a contract change, and the browser has to keep the key for the form's life.
2. **The button disabled while sending.** Good: no API change. Bad: a lost answer followed by a
   retry or a reload still makes a second application.
3. **The API spots duplicates** (same case type, values and file hashes within a few minutes).
   Good: no browser change. Bad: a guess, which can refuse a real second application and miss a
   changed one.

## Decision

Option 1, with the button also disabled while sending. The key is a UUID, unique per applicant.
A repeat is answered like the first send (`201`, the same application and `Location`), and is
looked up before any file is checked or stored.

## Why

It is the only option that turns a retry into a no-op. A retry after a lost answer is exactly the
case a large upload makes likely.

## Trade-offs accepted

- A repeated key returns the saved application whatever the repeat contains. The key lives as
  long as one opened form; after a successful send the page moves on, and opening the form again
  makes a new key.
- Two copies racing each other both get past the lookup; one insert then fails on the unique key
  and is answered with the other's application. Its files stay in the bucket with no row, which
  [0027](0027-uploads-through-the-api.md) already accepts for a failed save.
- Keys are kept with the application, not expired: one UUID per application.

## Consequences

- `POST /applications` requires an `Idempotency-Key` header; a missing or malformed key is a
  `400` with the other problems.
- Migration V5 adds `applications.idempotency_key`, unique with the applicant.

## Revisit when

Other endpoints take uploads or payments, where the same pattern (and maybe expiry) applies.
