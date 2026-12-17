# 0036. A worker in the API reads each application once and saves the readings

- **Status:** Accepted
- **Date:** 2026-12-17

## Context

When an application is saved, its id goes to the `applications` SQS queue through the outbox
([0028](0028-outbox-for-messages-and-emails.md)); the queue sends a message to the dead-letter
queue after five failed receives ([0007](0007-sqs-queue-with-dead-letter-queue.md)). Phase 6 reads
the documents ([0034](0034-reading-documents-with-a-vision-model.md)); phase 7 runs the rules on
what was read. SQS delivers a message at least once, so a message can come twice. Reading a
document takes seconds locally, and costs money through Claude.

## Options considered

1. **A worker in the API reads and saves.** It takes the message, loads the application and its
   case-type version, reads each file from S3, sends it to the gateway and saves the readings.
   Good: the service that owns S3, SQS and Postgres does it ([0002](0002-stack-and-service-split.md));
   phase 7 runs rules on saved readings, so a rule change never reads a document again. Bad: the
   API now runs background work as well as requests.
2. **The gateway reads from S3 and writes the results.** Good: the API stays thinner. Bad: the
   gateway gets state, credentials and the database, against [0002](0002-stack-and-service-split.md).
3. **Read inside phase 7's agent, not saved.** Good: less to build now. Bad: every run of the
   rules reads again; nothing to show or measure in between.

## Decision

Option 1.

- A **reading** is saved per document of an application: the provider, the model, its digest,
  how long it took, and per field either the value with its evidence and page, or "not read" with
  why.
- An application is **read once**: one reading per document, enforced by the database. A
  repeated message finds the readings and deletes itself; a document already read isn't sent
  again.
- The worker deletes the message only after the readings are saved. If the gateway or S3 fails,
  the message isn't deleted: SQS gives it again after its visibility timeout, and after the fifth
  time it goes to the dead-letter queue. The visibility timeout is longer than reading an
  application takes.
- Messages are taken one batch at a time, and a few documents are read at once, so a slow local
  model isn't overloaded.
- The worker is switched off in tests that don't need it, as the outbox relay is, and run by hand
  in those that do.

## Why

Saving what was read separates reading (slow, costly, sometimes wrong) from judging (fast,
exact, repeatable): phase 7 and the evals can run the rules many times on one reading. Reading
once makes a repeated message harmless, which at-least-once delivery requires.

## Trade-offs accepted

- Readings hold personal data in Postgres (names, CNPs): how long they are kept is phase 10's.
  They are encrypted from the start ([0038](0038-readings-encrypted-in-the-api.md)).
- An application whose message reaches the dead-letter queue stays unread until someone replays
  it; the admin page (phase 8) will show those.

## Consequences

- A table for readings, written only by the worker, read by phase 7 and later by the admin page.
- The worker's own settings: how many messages and documents at once, the gateway's address and
  time limit.
- Applicants see a "reading" status ([0037](0037-applicants-see-reading.md)).

## Revisit when

Reading must happen again on purpose (a better model, a fixed prompt): then a new reading next to
the old one, with the one used recorded, instead of "read once".
