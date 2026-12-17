-- The key a form sends with an application, so a repeated send is answered with the application
-- already saved instead of making a second one (ADR 0031). Unique per applicant. Rows saved before
-- V5 have none; Postgres lets several NULLs share a unique index.
ALTER TABLE applications ADD COLUMN idempotency_key UUID;

ALTER TABLE applications
    ADD CONSTRAINT applications_idempotency_key UNIQUE (applicant_subject, idempotency_key);
