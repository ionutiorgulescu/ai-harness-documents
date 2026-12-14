#!/bin/sh
# Keycloak gets its own database and user in the same Postgres instance (ADR 0014). Neither
# database accepts connections from roles that weren't granted them, so the keycloak user can't
# reach the app's database. Runs once, when the data volume is created.
#
# POSTGRES_USER is the instance's superuser, used only for setup and migrations; the app itself
# will connect as its own non-superuser role (phase 1, step 1.5).
set -eu

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
  -v kc_password="$KEYCLOAK_DB_PASSWORD" -v app_db="$POSTGRES_DB" <<'SQL'
CREATE ROLE keycloak LOGIN PASSWORD :'kc_password';
CREATE DATABASE keycloak OWNER keycloak;
REVOKE ALL ON DATABASE keycloak FROM PUBLIC;
REVOKE ALL ON DATABASE :"app_db" FROM PUBLIC;
SQL
