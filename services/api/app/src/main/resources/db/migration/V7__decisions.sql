-- The agent's decisions (ADR 0039, 0041): the statuses after reading, one decision per
-- application, and the audit log of every step that led to it.

-- Where the decision emails go: the account's verified address, as the "received" email uses
-- (ADR 0028), saved with the application so the worker can email it later. Empty when the
-- account had none, as the "received" email is then skipped too. Applications sent before this
-- migration take it from their "received" email's outbox row.
ALTER TABLE applications ADD COLUMN applicant_email VARCHAR(320);
UPDATE applications AS a
SET applicant_email = o.payload ->> 'to'
FROM outbox AS o
WHERE o.kind = 'application-received-email'
  AND o.payload ->> 'applicationId' = a.id::text;

-- received -> reading -> read -> checking -> accepted, rejected or with-admin, moved forward by
-- the worker only (ADR 0041).
ALTER TABLE applications DROP CONSTRAINT applications_status;
ALTER TABLE applications
    ADD CONSTRAINT applications_status
        CHECK (status IN ('received', 'reading', 'read', 'checking', 'accepted', 'rejected', 'with-admin'));

-- Decided once, enforced here: a repeated message finds the decision and doesn't decide again.
-- The reasons are the case type's own text and hold no personal data, so they stay plain.
CREATE TABLE decisions (
    application_id UUID PRIMARY KEY REFERENCES applications (id),
    outcome VARCHAR(20) NOT NULL CONSTRAINT decisions_outcome CHECK (outcome IN ('accepted', 'rejected', 'with-admin')),
    -- The case-type version whose rules decided, always the application's own (ADR 0025).
    case_type_id VARCHAR(50) NOT NULL,
    case_type_version INT NOT NULL,
    reasons JSONB NOT NULL CONSTRAINT decisions_reasons_array CHECK (jsonb_typeof(reasons) = 'array'),
    escalations JSONB NOT NULL CONSTRAINT decisions_escalations_array CHECK (jsonb_typeof(escalations) = 'array'),
    decided_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT decisions_case_type_version FOREIGN KEY (case_type_id, case_type_version)
        REFERENCES case_type_versions (case_type_id, version)
);

-- An application's history, one row per step, in order: each rule's result, each model call,
-- the outcome. `detail` says what the step was and never holds personal data; `sealed` holds the
-- values compared and the model's evidence, encrypted like the readings and bound to this
-- application and step (ADR 0038, 0041).
CREATE TABLE audit_steps (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    application_id UUID NOT NULL REFERENCES applications (id),
    step INT NOT NULL CHECK (step >= 1),
    kind VARCHAR(20) NOT NULL CONSTRAINT audit_steps_kind CHECK (kind IN ('fixed-rule', 'model-call', 'model-rule', 'outcome')),
    rule_id VARCHAR(50),
    result VARCHAR(20) CONSTRAINT audit_steps_result CHECK (result IN ('passed', 'failed', 'unsure', 'not-run')),
    detail JSONB NOT NULL CONSTRAINT audit_steps_detail_object CHECK (jsonb_typeof(detail) = 'object'),
    sealed BYTEA,
    at TIMESTAMPTZ NOT NULL,
    CONSTRAINT audit_steps_once UNIQUE (application_id, step),
    -- A rule's step names the rule and its result; the others name neither.
    CONSTRAINT audit_steps_rule CHECK ((kind IN ('fixed-rule', 'model-rule')) = (rule_id IS NOT NULL AND result IS NOT NULL))
);

-- Insert-only: a decision and its history are never changed or removed by the app.
REVOKE UPDATE, DELETE ON decisions FROM ${appRole};
REVOKE UPDATE, DELETE ON audit_steps FROM ${appRole};

-- The decision emails go through the outbox too (ADR 0028).
ALTER TABLE outbox DROP CONSTRAINT outbox_kind;
ALTER TABLE outbox
    ADD CONSTRAINT outbox_kind
        CHECK (kind IN ('application-to-agent', 'application-received-email', 'application-decided-email'));
