# 0038. Readings are encrypted by the API before they are saved

- **Status:** Accepted
- **Date:** 2026-12-17

## Context

A reading holds what a model read from a document: names, CNPs, a car's VIN, with the text they
were read from ([0034](0034-reading-documents-with-a-vision-model.md)). [0036](0036-readings-and-the-worker.md)
left encrypting it to phase 10, with the other personal data. Encrypting it from the start keeps
the most sensitive values out of any copy of the database, its backups and its logs.

## Options considered

1. **Leave it to phase 10.** One design for every personal column at once. Bad: readings sit in
   plain text until then.
2. **Postgres encrypts (pgcrypto).** Bad: the key travels to the database with every query, where
   statement logs can catch it.
3. **The API encrypts, as it does sessions** ([0021](0021-sessions.md)): AES-256-GCM, a key from
   the API's configuration, never in the database.

## Decision

Option 3.

- What was read per field (values, evidence, pages, reasons) is stored as one encrypted value:
  JSON, then AES-256-GCM, in the same format as sessions (a version byte, a random 12-byte nonce,
  the ciphertext and its tag).
- **Its own key**, `READINGS_ENCRYPTION_KEY`, not the sessions' key: one can be replaced without
  the other, and a leaked session key doesn't open readings.
- **Bound to its row:** the application and document ids are the cipher's associated data, so a
  reading copied onto another document fails to decrypt instead of being read as that one's.
- What isn't personal stays plain, for queries and the admin page: provider, model, its version,
  pages, duration, and how many fields were read and not read.
- A reading that fails to decrypt is an error, never treated as absent: it would mean a wrong key
  or a changed row.

## Why

It is the scheme the API already uses and tests for sessions, so nothing new is learnt or trusted.
Keeping the key out of the database means a copy of the database alone reveals nothing read.

## Trade-offs accepted

- Values can't be searched or compared in SQL; phase 7 decrypts the readings it checks, which are
  few per application.
- Replacing the key needs every reading re-encrypted (or re-read); phase 10 decides how keys are
  rotated, for sessions and readings alike.

## Consequences

- A new setting with a public default for local development only, as the session key has.
- Phase 10 still covers the other personal columns (form values, emails) and key rotation.

## Revisit when

Phase 10 chooses one scheme for every personal column, or keys move to a key service (KMS).
