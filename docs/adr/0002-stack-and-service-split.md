# 0002. Stack: React web app, Java API and agent harness, Python model gateway

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

The app has a web UI (applicant and admin pages), an API that stores applications and files,
a worker that runs the agent and its checks, and calls to language models that read PDFs. The
project is a public portfolio piece.

## Options considered

1. **Same stack as `ai-harness-lab`:** React + Vite web app (TypeScript), Java / Spring Boot for
   the API and the agent harness, a Python service as the model gateway. Good: three languages
   each used where they are strong; the harness patterns were already practised. Bad: three
   toolchains, more setup.
2. **TypeScript only** (e.g. NestJS backend). Good: one language, faster to build. Bad: shows one
   ecosystem; weaker PDF/OCR libraries than Python.
3. **Python backend only.** Good: best model and OCR libraries. Bad: shows less; the durable
   control plane would be built in a less familiar stack.

## Decision

Option 1. Only the tooling and conventions are taken from `ai-harness-lab`; no code is copied.

## Why

To show Java, Python and TypeScript working together in one system, each behind a clear
contract.

## Trade-offs accepted

- More moving parts: three build tools, three test setups, one CI job each.
- Contracts between services (OpenAPI) must be kept in sync; contract-first design and
  generated clients reduce the drift.

## Consequences

- The Java service owns all state (Postgres, S3, SQS). The Python gateway is stateless and only
  talks to models and reads documents.
- The web app talks only to the Java API.

## Revisit when

Running three services slows development more than it teaches.
