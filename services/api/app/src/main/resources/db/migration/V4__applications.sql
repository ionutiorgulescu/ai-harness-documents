-- Applications, the documents sent with them, and what still has to be sent about them: the
-- message to the agent and the "we're processing it" email (ADR 0027, 0028). Every column may hold
-- personal data (ADR 0012); S3 keys never do.

CREATE TABLE applications (
    id UUID PRIMARY KEY,
    -- Who sent it: the Keycloak user id (`sub`) in the applicants realm, never the email, which
    -- can change.
    applicant_subject VARCHAR(255) NOT NULL,
    -- The case-type version it was sent under, and is always checked against (ADR 0025).
    case_type_id VARCHAR(50) NOT NULL,
    case_type_version INT NOT NULL,
    status VARCHAR(30) NOT NULL CONSTRAINT applications_status CHECK (status IN ('received')),
    -- The values by field id, as checked: strings, numbers and booleans (the contract's FieldValues).
    form_values JSONB NOT NULL CONSTRAINT applications_form_values_object CHECK (jsonb_typeof(form_values) = 'object'),
    sent_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT applications_case_type_version FOREIGN KEY (case_type_id, case_type_version)
        REFERENCES case_type_versions (case_type_id, version)
);

-- An applicant's own applications, newest first.
CREATE INDEX applications_by_applicant ON applications (applicant_subject, sent_at DESC);

CREATE TABLE application_documents (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    application_id UUID NOT NULL REFERENCES applications (id),
    document_id VARCHAR(50) NOT NULL, -- the document's id in the case type
    s3_key VARCHAR(255) NOT NULL CONSTRAINT application_documents_s3_key UNIQUE,
    content_type VARCHAR(50) NOT NULL
        CONSTRAINT application_documents_content_type CHECK (content_type IN ('application/pdf', 'image/jpeg', 'image/png')),
    size_bytes BIGINT NOT NULL CHECK (size_bytes > 0),
    sha256 CHAR(64) NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    CONSTRAINT application_documents_once UNIQUE (application_id, document_id)
);

-- Written in the same transaction as the application; a relay sends each row and marks it sent,
-- retrying with a growing wait (ADR 0028).
CREATE TABLE outbox (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    kind VARCHAR(50) NOT NULL
        CONSTRAINT outbox_kind CHECK (kind IN ('application-to-agent', 'application-received-email')),
    payload JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    due_at TIMESTAMPTZ NOT NULL,
    attempts INT NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    last_error TEXT,
    sent_at TIMESTAMPTZ
);

-- What the relay looks for: unsent rows, by when they are due.
CREATE INDEX outbox_due ON outbox (due_at) WHERE sent_at IS NULL;

-- V1's default privileges gave the app role SELECT, INSERT, UPDATE and DELETE. An application and
-- its documents are only added, for now (the agent's status changes come with phase 7); the outbox
-- is updated by the relay but never deleted from by the app (removal comes with retention, phase 10).
REVOKE UPDATE, DELETE ON applications FROM ${appRole};
REVOKE UPDATE, DELETE ON application_documents FROM ${appRole};
REVOKE DELETE ON outbox FROM ${appRole};
