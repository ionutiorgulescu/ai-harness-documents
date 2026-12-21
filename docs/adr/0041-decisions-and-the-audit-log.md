# 0041. Each application is decided once; every step is in an insert-only audit log

- **Status:** Accepted
- **Date:** 2026-12-17

## Context

The agent reaches an outcome ([0039](0039-the-agent-runs-rules-in-code.md)). It must be saved
once, although SQS can deliver a message twice; the applicant must learn of it; and an admin must
later be able to see how it was reached ([0005](0005-rule-kinds.md)). Rule results hold personal
data: the values compared (CNPs, names) and the model's quoted evidence. Applicants see their
application's status ([0037](0037-applicants-see-reading.md)); emails go through the outbox
([0028](0028-outbox-for-messages-and-emails.md)).

## Options considered

For the applicant:

1. **Statuses and an email now.** Good: the applicant learns the outcome as soon as there is one.
   Bad: an email per outcome to write and test in this phase.
2. **Statuses now, emails in phase 8.** Good: less now. Bad: an applicant only learns by looking.
3. **Nothing until phase 9.** Bad: a decision nobody is told about.

For the audit log:

1. **Every step, with values and evidence encrypted.** Good: an admin can see exactly why;
   ids, verdicts and reasons stay queryable. Bad: values can't be searched in SQL.
2. **Verdicts only, nothing personal.** Good: no personal data. Bad: the evidence must be found
   again from the readings, and a model's quote is lost.
3. **Everything in plain columns.** Bad: personal data readable by anyone with database access,
   against [0012](0012-personal-data-posture.md).

## Decision

Statuses and an email now; every step logged, values and evidence encrypted.

- **Statuses.** After `read`: `checking`, then `accepted`, `rejected` or `with-admin`. A status
  only moves forward, from the one expected.
- **Decided once.** A decision is saved per application, enforced by the database: its outcome,
  the case-type version and the reasons. A repeated message finds it and deletes itself.
- **One transaction** saves the decision, its audit steps, the status and the email in the outbox;
  the message is deleted after it commits.
- **Emails.** `accepted`, and `rejected` with every reason, which are the case type's own text and
  hold no personal data. `with-admin` is shown on the application's page only; the admin's
  decision is emailed in phase 8.
- **The audit log** is an application's history, one row per step: each rule's result (its id,
  verdict and reason), each model call (provider, model, version, time), the escalations and the
  outcome. The values compared and the model's evidence are encrypted with the readings' key and
  scheme ([0038](0038-readings-encrypted-in-the-api.md)), bound to their row. The app's database
  role may only insert and read it.

## Why

Telling the applicant at once is the point of an automatic check. An insert-only log that keeps
the evidence lets an admin, or the applicant's complaint, be answered from what the agent saw,
without trusting the code to re-derive it.

## Trade-offs accepted

- An email is sent for a rejection the applicant may disagree with; they send a corrected
  application, as [0033](0033-rule-format.md) says.
- A decision can't be redone. Re-deciding after a model upgrade, if ever wanted, adds a new
  decision next to the old one (phase 8 decides).
- The log grows with every application; how long it is kept is phase 10's.

## Consequences

- A migration adds the decisions and audit tables, the new statuses, and insert-only grants.
- The writes use SQL through JdbcClient, as [0026](0026-data-access-spring-data-jdbc.md) says for
  writes that depend on rows already there.
- The admin page (phase 8) reads the log. Admins' reads and decisions go to an access log of
  their own ([0044](0044-admins-and-personal-data.md)).

## Revisit when

Someone other than the API needs the log (a separate audit store, or legal retention rules).
