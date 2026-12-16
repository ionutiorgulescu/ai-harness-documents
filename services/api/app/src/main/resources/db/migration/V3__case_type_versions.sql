-- Every case-type version the API has loaded, with the SHA-256 of its file (ADR 0025). A version
-- never changes once published: the API stops if a recorded file's bytes differ or the file is
-- gone, and the app role may only add rows and read them (ADR 0026), so not even a bug in the API
-- can rewrite this history. Applications (phase 4) will refer to a row here.

CREATE TABLE case_type_versions (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    case_type_id VARCHAR(50) NOT NULL CHECK (case_type_id ~ '^[a-z][a-z0-9]*(-[a-z0-9]+)*$'),
    version INT NOT NULL CHECK (version >= 1),
    sha256 CHAR(64) NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    first_loaded_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT case_type_versions_once UNIQUE (case_type_id, version)
);

-- V1's default privileges gave the app role SELECT, INSERT, UPDATE and DELETE; take back the two
-- that would change history.
REVOKE UPDATE, DELETE ON case_type_versions FROM ${appRole};
