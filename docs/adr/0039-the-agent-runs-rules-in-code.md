# 0039. The agent runs a case type's rules in code, then decides as ADR 0033 says

- **Status:** Accepted
- **Date:** 2026-12-17

## Context

Phase 6 reads each application's documents and saves the readings
([0036](0036-readings-and-the-worker.md)). Phase 7 turns them into a decision: accepted, rejected
or sent to an admin. A case type holds three kinds of rules ([0005](0005-rule-kinds.md)): fixed
checks run in code, model checks the model answers, and escalations. How they combine into an
outcome is settled ([0033](0033-rule-format.md)). Still open: what drives the rules, and what the
model is allowed to decide. The default model is a 9B one running locally
([0035](0035-providers-and-models-for-reading.md)).

## Options considered

1. **A pipeline in code.** The API runs every fixed check, asks every model question through the
   gateway, and computes the outcome from the results. Good: the same readings always give the
   same fixed results; every step is known in advance, so it can be logged, timed and tested;
   the model only answers questions and never chooses what to do. Bad: no flexibility beyond what
   the case type lists, and it is less of an "agent" in the loose sense of the word.
2. **A model-driven loop.** The model gets tools (get a field, run a fixed check, ask about a
   document) and decides which to call and when it is done; the harness limits the steps and the
   tools. Good: it could handle what the case type didn't foresee. Bad: a different path each
   run, hard to test and to explain to an applicant; a 9B local model plans poorly; a document's
   text reaches the part that decides what to do next.
3. **A pipeline, and the model writes a summary.** Option 1, plus a short text for the admin
   written by the model from the rule results. Good: easier reading for the admin. Bad: one more
   model call per application, and a text that can say what the results don't. The admin page
   (phase 8) can show the results themselves.

## Decision

Option 1. The harness around it:

- **Order.** Load the application, its case-type version, its form values and its readings; run
  every fixed rule; ask each document's model questions, a few documents at once as reading does;
  then apply the escalations and compute the outcome. Every rule runs, even after one has failed,
  so the audit log and the reasons are complete.
- **A result per rule:** passed, failed, unsure, or not run (a field it needs wasn't read). A
  fixed check is unsure only where it can't tell (`same-name` for the same words in another
  order).
- **Never accepted on a guess.** A rule that is unsure or not run never counts as passed. The
  escalations say why it goes to an admin (`any-unsure`, `field-not-read`); a case type that lists
  none still sends it to an admin rather than accepting it.
- **Outcome**, as [0033](0033-rule-format.md) says: any failed `reject` rule rejects, with every
  reason; otherwise any failed `admin` rule or escalation sends it to an admin; otherwise it is
  accepted.
- **Where it runs.** In the same worker, for the same queue message, right after reading. Readings
  are saved first and read once, so a retry goes straight to deciding.
- **Limits.** The model calls are known before the first one: one per document with questions.
  Each has the gateway's time limit; a failure leaves the message for SQS to give again, as
  reading does ([0036](0036-readings-and-the-worker.md)).
- The rules and the outcome are plain Java in `core`, with no Spring and no I/O, tested rule by
  rule; the worker in `app` loads, calls and saves.

## Why

Applications are rejected for reasons an applicant must be able to read and an admin must be able
to check. A fixed path gives the same answer for the same documents, and every step can be shown.
The model does what code can't (judge a signature, recognise a document) and nothing more.

## Trade-offs accepted

- Every model question is asked even when a fixed rule has already rejected the application: more
  calls, a cost with the Claude API, in exchange for a complete record.
- What the case type doesn't foresee goes to an admin, never to the model's judgment.

## Consequences

- `core` gains the rule runner and the outcome; `app` gains the deciding step of the worker.
- Model checks need their own gateway endpoint ([0040](0040-model-checks.md)); the decision and
  its audit log are saved once ([0041](0041-decisions-and-the-audit-log.md)).

## Revisit when

Case types need judgment a list of rules can't hold, and a model plans reliably enough to be
trusted with the path, under a harness that limits and records each step.
