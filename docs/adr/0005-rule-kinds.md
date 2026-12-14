# 0005. Three kinds of rules: fixed checks, model checks, escalation rules

- **Status:** Accepted (rule syntax decided in phase 3)
- **Date:** 2026-12-14

## Context

A case type ([0004](0004-case-types-as-versioned-files.md)) must say what the agent checks. Some
checks are exact (a CNP checksum, an expiry date); some need judgement ("the contract is signed
by both parties"); and some decide who decides (the agent or an admin).

## Options considered

1. **Fixed checks only.** Good: exact, cheap, explainable. Bad: can't express checks that need
   reading or judgement.
2. **Model checks only.** Good: anything can be written in plain language. Bad: less reliable,
   costly, harder to explain; exact checks would be done badly.
3. **Fixed checks + model checks + escalation rules.**

## Decision

Option 3:

- **Fixed checks** run in code on extracted fields and form fields.
- **Model checks** are plain-language checks the model judges; each answer must cite its
  evidence from the document.
- **Escalation rules** say when to send the application to an admin instead of deciding alone.

## Why

Use code wherever a check can be exact, the model only where judgement is needed, and make the
hand-over to a human an explicit, reviewable rule rather than a side effect.

## Trade-offs accepted

- Three rule types to design, validate and test.
- Model checks can be wrong; escalation rules and evals (phase 11) are the guard.

## Consequences

- The set of fixed checks is a library in code that case types refer to by name; a new kind of
  fixed check needs code, a new combination doesn't.
- Every rule result (pass, fail, unsure, evidence) is stored for the audit log and the admin
  page.

## Revisit when

A case type needs a check none of the three kinds can express.
