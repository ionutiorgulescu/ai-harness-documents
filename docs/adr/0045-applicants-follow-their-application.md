# 0045. Applicants follow their application: a timeline, updated by polling

- **Status:** Accepted
- **Date:** 2026-12-21

## Context

An applicant sees their applications and a status for each ([0009](0009-applicant-accounts.md),
[0037](0037-applicants-see-reading.md)), and the outcome with its reasons
([0041](0041-decisions-and-the-audit-log.md), [0043](0043-admins-decide-with-admin-applications.md)).
The status is only right when the page loads: after sending, an applicant waits a minute or two
for the documents to be read and checked, and has to reload to see it. Nothing says when each step
happened.

## Options considered

How the page learns of a change:

1. **Polling.** The page asks the API again every few seconds while the application is on its way.
   Good: the endpoint already exists, it works through any proxy, and it is easy to test. Bad:
   requests that mostly answer "nothing new".
2. **Server-sent events.** The API pushes each change. Good: instant, no wasted requests. Bad: a new
   kind of endpoint, one open connection per page, and something to tell the API that a status
   changed in another process (the worker).
3. **No live updates.** Bad: the applicant reloads to find out.

What the timeline shows:

1. **Steps with their times, from rows already stored:** sent, documents read, decided or sent to a
   person, and decided after a person. Good: nothing new is written. Bad: a step the system didn't
   record a time for (reading starting) isn't shown.
2. **A new table of status changes.** Good: every change, exactly. Bad: a second history to keep
   in step with the statuses, for little more than option 1 gives.

Whether the applicant sees who decided:

1. **Not shown:** accepted or not accepted, with the reasons.
2. **The checks or a person.**

## Decision

Polling, a timeline from stored rows, and the outcome without who decided it.

- **The timeline** is part of the application the API answers with: each step it has reached, with
  its time, in order. Sent comes from the application, documents read from the last reading,
  decided or with a person from the decision, and decided after a person from the review.
- **The final step** says accepted or not accepted. "With a person for review" is shown as a step,
  as it is already a status applicants see, but not who decided after it.
- **The page and the list poll** every few seconds while an application is received, reading, read
  or checking, and was sent less than 15 minutes ago. They stop once it is decided or with a person:
  a person can take days, and the email says when it is decided. One still on its way after 15
  minutes is stuck (a worker failed, or it was sent before a step existed); its status shows on the
  next visit instead.

## Why

Reading and checking take a minute or two, so a few seconds' delay is not noticed, and polling for
that long costs a few dozen small requests. It needs nothing new on the server, where push would
need the worker to tell the API about every change. Leaving out who decided keeps the page about
the outcome; the email already says when a person checked it.

## Trade-offs accepted

- Each open page sends a request every few seconds while its application is on its way.
- A change while the application is with a person shows on the next visit, not live.
- So does one that took longer than 15 minutes to read and check.
- The applicant doesn't see when reading started, only when it ended.

## Consequences

- The contract's Application gains its timeline; the list's summaries don't.
- The web app polls through TanStack Query, only while the status is one that still moves.

## Revisit when

Many applicants watch at once, or a step takes long enough that a few seconds matter.
