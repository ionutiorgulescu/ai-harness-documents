# 0012. Synthetic data only, but built to hold real personal data later

- **Status:** Accepted (measures detailed in phase 10)
- **Date:** 2026-12-14

## Context

The app handles identity documents, CNPs, addresses and contracts: personal data under GDPR, some
of it sensitive. For now it is a portfolio project, but it should be possible to use it with real
data later.

## Options considered

1. **Synthetic only, no data-protection work.** Good: faster. Bad: retrofitting protection later
   means changing storage, logging and models.
2. **Synthetic now, built for real data later.** Good: the design is right from the start. Bad:
   more work in every phase.

## Decision

Option 2. Only synthetic documents and fake CNPs are used and committed. The design treats every
field as real personal data.

## Why

So the app could handle real customer data later without a redesign.

## Trade-offs accepted

Every phase carries extra work: encryption, access checks, audit records, and keeping personal
data out of logs, queue messages and emails.

## Consequences

- No personal data in logs, queue messages, S3 object keys or email bodies beyond what is
  strictly needed; messages carry ids only.
- Every read of an application by an admin is recorded, in an access log
  ([0044](0044-admins-and-personal-data.md)).
- Retention and deletion, the legal basis, and agreements with Brevo and the model provider are
  phase 10.
- Synthetic fixtures are generated, never copied from real documents. Generated CNPs are valid in
  format and checksum, so the checks can be tested, but are not taken from any real person.

## Revisit when

Real data is about to be used: phase 10 must be complete first.
