# 0004. Processes are case types, defined as versioned files in the repo

- **Status:** Accepted (file format: YAML or JSON, decided in phase 3)
- **Date:** 2026-12-14

## Context

The first process is a car sale: an ID document and a sale contract. Later, other processes
should be possible (other documents, other checks) without changing code. Past decisions must
stay explainable after the rules change.

## Options considered

Where definitions live:

1. **Files in the repo**, validated by a schema, changed by pull request. Good: reviewed,
   versioned by git, tested in CI. Bad: changing a rule needs a deploy.
2. **An admin editor now**, definitions in Postgres. Good: no deploy to change rules. Bad: much
   more work early; rule changes are not reviewed like code.

What applications are checked against:

1. **The version they were submitted under.** Good: every decision can be reproduced. Bad: old
   versions must stay loadable.
2. **Always the latest.** Good: simpler. Bad: past decisions can't be reproduced.

## Decision

A **case type** describes one process: required documents, form fields, fields to read from each
document, and rules ([0005](0005-rule-kinds.md)). Case types are files in the repo, validated
against a schema. Each application stores the case type and **version** it was submitted under
and is always checked against that version.

## Why

- Files first: rule changes are reviewed and tested like code, and the format can later be
  edited by an admin editor without changing it.
- Pinned versions: a clear audit trail; any past decision can be re-run and explained.

## Trade-offs accepted

- A rule change needs a pull request and a deploy.
- Every published version must stay loadable for as long as its applications are kept.
- The code must stay generic: nothing may refer to "car" or "CNP" outside a case type and the
  checks it names.

## Consequences

- The applicant form is built from the case type, not hard-coded.
- The schema of case-type files becomes a contract and needs its own tests.

## Revisit when

Rules need to change faster than a deploy, or people who don't write code must change them:
then build the admin editor on the same format.
