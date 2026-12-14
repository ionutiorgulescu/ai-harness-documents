-- The app's own role (created by infra/postgres/init/02-app-role.sh) may read and write rows in
-- every table the migrations create, but never create, change or drop tables (ADR 0015).
-- Default privileges apply to objects created later by the role running the migrations.

GRANT USAGE ON SCHEMA public TO ${appRole};

ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO ${appRole};

ALTER DEFAULT PRIVILEGES IN SCHEMA public
    GRANT USAGE, SELECT ON SEQUENCES TO ${appRole};
