# 0037. Applicants see their documents being read

- **Status:** Accepted
- **Date:** 2026-12-17

## Context

The worker ([0036](0036-readings-and-the-worker.md)) reads an application's documents some time
after it is sent: seconds with Claude, a minute or more with a local model, longer if a provider is
away. Until now an application had one status, `received`, and its row was never changed
([0026](0026-data-access-spring-data-jdbc.md)). Phase 7 adds the statuses that come
from checking.

## Options considered

1. **Keep `received` until phase 7 decides.** Nothing changes for applicants or the table. Bad:
   the applicant can't tell a waiting application from one being worked on.
2. **`received`, then `reading`, then `read`.** The worker moves the status as it goes. Good: the
   applicant sees progress. Bad: the applications table is no longer insert-only.

## Decision

Option 2.

- `received`: sent and stored, not yet taken by the worker.
- `reading`: the worker has taken it; set before the first document goes to the gateway.
- `read`: every document with fields to read has a reading. Phase 7's statuses follow this one.
- The status moves only forward, and only the worker moves it: each update names the status it
  expects (`WHERE status = 'received'`), so a repeated message can't move it back.
- The app's database role may change the `status` column of `applications` and no other.

## Why

Reading is the slowest step, and the one most likely to wait (a model busy or away); showing it
tells the applicant their application is being worked on. A column-level grant keeps every other
column of an application as unchangeable as before.

## Trade-offs accepted

- An application whose reading keeps failing stays `reading` until someone replays its message
  (the dead-letter queue, [0036](0036-readings-and-the-worker.md)); the applicant isn't told it
  failed.

## Consequences

- The contract's `ApplicationStatus` gains `reading` and `read`; the web app labels each.
- Phase 7 adds its statuses after `read`.

## Revisit when

Applicants need to know about failures, or phase 7's statuses make `read` one too many.
