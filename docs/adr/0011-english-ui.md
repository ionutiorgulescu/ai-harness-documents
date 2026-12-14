# 0011. The app and its emails are in English; documents are in Romanian

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

The documents are Romanian. The app's users and the audience of the final presentation may not
be.

## Options considered

1. **Romanian.** Good: matches the documents and local applicants. Bad: harder to present
   widely.
2. **English.** Good: simpler, readable by any reviewer of the portfolio. Bad: Romanian
   applicants read a foreign-language UI.
3. **Both, switchable.** Good: serves both. Bad: every page and email written twice.

## Decision

Option 2.

## Why

Simpler to build and to present as a portfolio piece.

## Trade-offs accepted

Romanian applicants use an English interface. Romanian field names from documents (e.g. CNP)
keep their original names.

## Consequences

- Messages the agent writes for admins and applicants are in English, even when they quote
  Romanian text from a document.

## Revisit when

The app is used by real Romanian applicants: then add i18n.
