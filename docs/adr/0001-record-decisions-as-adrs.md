# 0001. Record every significant decision as an ADR

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

This app will be presented at the end: what it does, how it is built, and why it is built that
way. A design is easy to show; the reasons behind it are lost unless they are written down when
the decision is made. Several choices here are trade-offs (cost vs privacy, isolation vs setup
effort), and the rejected options matter as much as the chosen one.

## Options considered

1. **ADRs in `docs/adr`.** One short file per decision, numbered, kept forever. Good: each
   decision has its own history and can be superseded visibly. Bad: many small files.
2. **One design document.** Good: one place to read. Bad: it gets rewritten, so the reasons for
   old choices disappear.
3. **Pull request descriptions only.** Good: no extra files. Bad: scattered, hard to present.

## Decision

Option 1. Every decision that shapes the system gets an ADR, written in the same pull request as
the change it describes. The plan (`docs/plan/plan.md`) links to them. Superseded ADRs are kept
and marked, never deleted.

Each ADR follows [`template.md`](template.md): context, options considered, decision, **why**,
**trade-offs accepted**, consequences, and when to revisit it.

## Why

The goal is to be able to explain each decision, including what was given up. Separate,
append-only records keep that history intact.

## Trade-offs accepted

Writing an ADR takes time on every significant change.

## Consequences

- The ADR index ([`README.md`](README.md)) doubles as the outline of the final presentation.
- A decision that is not yet settled is written as **Proposed** and only becomes **Accepted**
  once it is.

## Revisit when

Never, unless the presentation needs a different format.
