# 0043. Admins decide the applications sent to a person; the first decision wins

- **Status:** Accepted
- **Date:** 2026-12-21

## Context

The agent sends an application to a person when a rule says so, an answer is unsure or a field
couldn't be read ([0039](0039-the-agent-runs-rules-in-code.md)). Its own accepted and rejected are
final ([0041](0041-decisions-and-the-audit-log.md)). Admins sign in to their own realm, with an
authenticator app ([0008](0008-keycloak-two-realms.md), [0020](0020-realm-policies.md)). Two of
them may open the same application at once, and the applicant must learn the outcome, with a
reason when it isn't accepted ([0033](0033-rule-format.md)).

## Options considered

What an admin can decide:

1. **Only `with-admin`.** Good: the agent's outcomes stay final, so the applicant never gets two
   contradicting emails. Bad: an agent mistake that rejected someone can only be fixed by a new
   application.
2. **Any application, overriding the agent.** Good: an admin can fix any mistake. Bad: no outcome
   is final, and the audit has two answers to "why".

What comes with a decision:

1. **A reason on reject only.** Good: one field, where the applicant needs it. Bad: an approval
   leaves no note of why.
2. **A reason always.** Good: every decision explained. Bad: a note nobody reads on approvals.
3. **No reason.** Bad: a person's rejection the applicant can't act on.

Two admins at once:

1. **The first decision wins.** Good: nothing to manage. Bad: the second admin may have spent time
   on it for nothing.
2. **Claim, then decide.** Good: clear ownership. Bad: claims left hanging need releasing.

## Decision

Only applications `with-admin` are decided by an admin; any application can be looked at. Approve
needs nothing; reject needs a written reason, shown to the applicant. The first decision wins.

- **A review** is its own insert-only row: the application, the admin's id, approve or reject,
  the reason, and when. One per application, enforced by the database. The agent's decision stays
  as it was, so both are on record.
- **One transaction** saves the review, moves the status from `with-admin` to `accepted` or
  `rejected`, and puts the email in the outbox. A second decision finds the status already moved
  and gets a conflict; nothing changes.
- **Emails** are the agent's two, through the outbox: accepted, or not accepted with the admin's
  reason.
- **No sending back** to the agent to be decided again; that waits for the evals (phase 11).

## Why

A person is the last word only where the agent asked for one. Keeping the agent's decision next to
the admin's shows where they differ, which is what the evals will measure.

## Trade-offs accepted

- The reject reason is free text from an admin, emailed and shown to the applicant: admins must
  write it without other people's data. Nothing checks it.
- An agent mistake in a final outcome is fixed only by the applicant sending again.
- A second admin can lose their work to the first.

## Consequences

- A migration adds the reviews table, insert-only.
- The applicant's page shows the admin's reason when an admin rejects.
- Every review is also in the access log ([0044](0044-admins-and-personal-data.md)).

## Revisit when

Admins need to fix final outcomes, or more than a few admins share the queue.
