-- Admins review the applications the agent sent to a person (ADR 0043), and every view of
-- personal data is recorded (ADR 0044).

-- An admin's decision: one per application, enforced here, so the first one wins. Only a reject
-- has a reason, which the applicant sees. The agent's decision stays in `decisions`, unchanged.
CREATE TABLE reviews (
    application_id UUID PRIMARY KEY REFERENCES applications (id),
    admin_subject VARCHAR(255) NOT NULL, -- the admin's Keycloak user id (`sub`)
    decision VARCHAR(10) NOT NULL CONSTRAINT reviews_decision CHECK (decision IN ('approve', 'reject')),
    reason VARCHAR(1000),
    decided_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT reviews_reason CHECK ((decision = 'reject') = (reason IS NOT NULL AND length(reason) > 0))
);

-- Who saw or decided what, and when: ids only, no personal data, so nothing is encrypted. Written
-- before the data is shown.
CREATE TABLE access_log (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    admin_subject VARCHAR(255) NOT NULL,
    action VARCHAR(20) NOT NULL
        CONSTRAINT access_log_action CHECK (action IN ('opened-application', 'opened-document', 'approved', 'rejected')),
    application_id UUID NOT NULL REFERENCES applications (id),
    document_id VARCHAR(50),
    at TIMESTAMPTZ NOT NULL,
    -- A document is named exactly when one was opened.
    CONSTRAINT access_log_document CHECK ((action = 'opened-document') = (document_id IS NOT NULL))
);
-- "Who saw this application" and "what did this admin see".
CREATE INDEX access_log_by_application ON access_log (application_id, at);
CREATE INDEX access_log_by_admin ON access_log (admin_subject, at);

-- Insert-only, as the audit log is.
REVOKE UPDATE, DELETE ON reviews FROM ${appRole};
REVOKE UPDATE, DELETE ON access_log FROM ${appRole};

-- An admin's queue: applications in a status, by when they were sent.
CREATE INDEX applications_by_status ON applications (status, sent_at);
