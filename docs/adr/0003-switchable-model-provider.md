# 0003. The model gateway switches between Ollama and the Claude API

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

The agent reads Romanian identity documents and car sale contracts, often scanned images, and
judges plain-language rules. That needs a model with good vision and Romanian. The documents
hold sensitive personal data (CNP, ID scans), and the app is built so it could handle real data
later ([0012](0012-personal-data-posture.md)).

## Options considered

1. **Local only (Ollama).** Good: documents never leave the machine; free. Bad: local vision
   models read scans and Romanian less accurately, and are slower.
2. **Claude API only.** Good: strong vision and Romanian. Bad: documents are sent to a third
   party; paid per call.
3. **Both, chosen by configuration.** Good: either is available. Bad: two adapters to build and
   test; results differ by provider.

## Decision

Option 3. The Python gateway exposes one API; a setting chooses the provider. The Java harness
never knows which provider answered, except through the recorded metadata.

## Why

As a **privacy option**: with real personal data, it must be possible to keep every document on
our own machines by running local only, without changing the harness.

## Trade-offs accepted

- Two provider adapters to maintain, and prompts that must work on both.
- Accuracy will differ between providers; the evals (phase 11) must run per provider.
- In local-only mode, accuracy is lower, so more applications may go to an admin.

## Consequences

- Every model call records the provider and model used, so each decision can be traced.
- When the Claude API is used with real data, a data processing agreement and a legal basis are
  needed; that is part of phase 10.

## Revisit when

A local model reaches acceptable accuracy on the evals, or the privacy need goes away.
