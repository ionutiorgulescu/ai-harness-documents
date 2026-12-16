# 0028. An outbox table sends the queue messages and the emails

- **Status:** Accepted
- **Date:** 2026-12-16

## Context

When an application is saved, two things must follow: a message on the `applications` SQS queue,
so the agent processes it ([0007](0007-sqs-queue-with-dead-letter-queue.md)), and a "we're
processing it" email through Brevo ([0010](0010-email-via-brevo.md)). Postgres, SQS and Brevo
can't share one transaction. If the application is saved and the message is lost, it is never
processed; if the message is sent and the save rolls back, the agent looks for an application
that doesn't exist. [0010](0010-email-via-brevo.md) already asks that no email is sent from
inside a transaction and that a failed send is retried, not lost.

## Options considered

1. **Send after commit.** Save the application, then send the message and the email. Good:
   simplest. Bad: if the API stops, or SQS or Brevo is down, between the commit and the sends,
   the application is saved and nothing follows, with nothing to say so.
2. **An outbox table.** In the same transaction as the application, write one row per thing to
   send. A background relay reads unsent rows, sends them, and marks them sent, retrying until
   each succeeds. Good: a saved application always gets its message and email, eventually; a
   send that fails is visible in a table. Bad: a table and a relay to run; sends happen a moment
   later, and may happen twice.
3. **A queue in Postgres instead of SQS** ([0007](0007-sqs-queue-with-dead-letter-queue.md)'s
   option 2). Good: the application and its message in one transaction. Bad: undoes 0007, and
   still leaves the email outside the transaction.

## Decision

Option 2, **an outbox table** in Postgres, for both the queue message and the email.

- Saving an application writes its outbox rows in the same transaction: one for the SQS message,
  one for the email. Each row says what to send and to whom, not how.
- A relay in the API polls for rows that are due, taking them with `FOR UPDATE SKIP LOCKED` so
  two API instances never take the same row; it sends, then marks the row sent. On failure it
  records the error and the next attempt, waiting longer each time.
- A send can repeat (the relay may stop after sending and before marking the row). The SQS
  message carries the application id, so the agent can ignore a repeat; an email can't be
  recalled, so a rare second email is accepted.
- The email goes to **the account's email address**, the one Keycloak verified at registration,
  read when the application is saved. An email field in a case type's form is form data, not
  where notices go.

## Why

It is the smallest design under which a saved application can't silently miss its processing or
its email, and it keeps SQS as decided in 0007. Postgres is already the source of truth, so
"what still has to be sent" belongs there too, where it can be queried and shown. The verified
account address avoids emailing an address nobody has proven they own.

## Trade-offs accepted

- Messages and emails leave a few seconds after the save, not during the request.
- At-least-once delivery: the agent (phase 7) must treat a repeated application id as already
  handled; an applicant may, rarely, get an email twice.
- The relay polls Postgres; at this scale a poll every few seconds costs nothing, but it is load
  that grows with instances.
- Personal data (the email address) sits in the outbox until it is sent; rows are kept small and
  removed after a while (with retention, phase 10).

## Consequences

- Migration adds `outbox` alongside `applications`; the app role may insert, read and update it.
- An `Emails` interface in the Java service with a Brevo implementation; tests use a fake.
- The relay runs in the API for now; it can move to its own process without changing the table.
- Later events (decisions in phase 7, emails in phase 8) go through the same outbox.

## Revisit when

Send volume makes polling costly (then logical replication or a CDC tool such as Debezium), or the
relay needs to run apart from the API.
