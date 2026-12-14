# 0007. Submitted applications go to the agent through SQS, with a dead-letter queue

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

Checking an application takes time (reading PDFs, model calls), so it must not happen inside the
upload request. Work must survive restarts and failures, and an application that keeps failing
must not block the others.

## Options considered

1. **SQS on LocalStack**, with a dead-letter queue. Good: AWS-shaped, built-in retries and
   dead-letter queue, fits with S3 already on LocalStack. Bad: the queue and the database are
   separate, so "save the application and send the message" is not one transaction.
2. **A queue table in Postgres** (`SKIP LOCKED`, as in `ai-harness-lab`). Good: transactional
   with the application row; fewer services. Bad: retries and dead-lettering are our code; less
   AWS-shaped.

## Decision

Option 1.

## Why

To practise an AWS-shaped design with a real message queue, and to get retries and a dead-letter
queue from the queue itself.

## Trade-offs accepted

- Saving to Postgres and sending to SQS can't share a transaction. A crash between them could
  lose or duplicate a message. How we handle it (e.g. an outbox table) is decided in phase 4.
- SQS delivers at least once, so the worker must handle the same message twice safely.

## Consequences

- The worker is idempotent: processing the same application twice gives the same result.
- Messages in the dead-letter queue are visible to admins and can be replayed.

## Revisit when

The outbox needed for consistency grows more complex than a Postgres queue would be.
