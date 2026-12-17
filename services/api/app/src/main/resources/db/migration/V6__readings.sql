-- What a model read from each document of an application (ADR 0034, 0036), and the statuses that
-- show the reading to the applicant (ADR 0037).

-- One reading per document, written once by the worker. What was read per field is personal data
-- and is stored encrypted by the API (ADR 0038); the rest describes the reading and stays plain.
CREATE TABLE readings (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    application_id UUID NOT NULL,
    document_id VARCHAR(50) NOT NULL,
    provider VARCHAR(20) NOT NULL CONSTRAINT readings_provider CHECK (provider IN ('ollama', 'claude', 'fake')),
    model VARCHAR(100) NOT NULL,
    model_version VARCHAR(100) NOT NULL, -- an Ollama digest, or the Claude model that answered
    pages INT NOT NULL CHECK (pages BETWEEN 1 AND 10),
    duration_ms INT NOT NULL CHECK (duration_ms >= 0),
    fields_read INT NOT NULL CHECK (fields_read >= 0),
    fields_not_read INT NOT NULL CHECK (fields_not_read >= 0),
    -- The gateway's per-field results as JSON, encrypted with AES-256-GCM (ADR 0038).
    fields BYTEA NOT NULL,
    read_at TIMESTAMPTZ NOT NULL,
    -- A reading belongs to a document the application has.
    CONSTRAINT readings_document FOREIGN KEY (application_id, document_id)
        REFERENCES application_documents (application_id, document_id),
    -- Read once (ADR 0036): a repeated message finds the reading and doesn't read again.
    CONSTRAINT readings_once UNIQUE (application_id, document_id)
);

REVOKE UPDATE, DELETE ON readings FROM ${appRole};

-- received -> reading -> read, moved forward by the worker only (ADR 0037).
ALTER TABLE applications DROP CONSTRAINT applications_status;
ALTER TABLE applications
    ADD CONSTRAINT applications_status CHECK (status IN ('received', 'reading', 'read'));

-- V4 took UPDATE on applications away; the worker may change the status, and no other column.
GRANT UPDATE (status) ON applications TO ${appRole};
