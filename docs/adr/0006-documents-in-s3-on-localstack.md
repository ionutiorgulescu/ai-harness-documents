# 0006. Uploaded documents in a private, encrypted S3 bucket on LocalStack

- **Status:** Accepted (encryption and upload method decided in phase 4)
- **Date:** 2026-12-14

## Context

Applicants upload PDFs with personal data. They must be stored securely, outside the database,
and the app runs locally.

## Options considered

1. **S3 on LocalStack.** Good: real AWS APIs, the same code would run on AWS. Bad: needs a
   LocalStack account and token.
2. **Files in Postgres.** Good: one store. Bad: large rows, not how documents are usually stored.
3. **Local disk.** Good: simplest. Bad: nothing transfers to a real deployment.

## Decision

Option 1: a private bucket (public access blocked), encryption at rest, documents read only
through the API or short-lived signed links.

## Why

Store files the way a real system would, with AWS APIs, while staying local.

## Trade-offs accepted

- LocalStack now needs a free account and an auth token, and the free Hobby plan is for
  non-commercial use only (found while building `ai-harness-lab`). Phase 1 must confirm that the
  plan covers the services used here.
- LocalStack emulates encryption; it proves the code path, not real key protection.

## Consequences

- Object keys contain no personal data (no names or CNPs), only generated ids.
- Phase 10 decides how long documents are kept and how they are deleted.

## Revisit when

LocalStack's terms change, or the app is deployed to real AWS.
