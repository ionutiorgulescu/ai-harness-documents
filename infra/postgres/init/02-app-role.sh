#!/bin/sh
# The role the Java API connects as (ADR 0015). It may connect to the app's database and, once the
# first migration has run, read and write rows; it can't create or drop tables, and it can't reach
# Keycloak's database. Migrations run as POSTGRES_USER, which owns the schema.
# Runs once, when the data volume is created.
set -eu

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
  -v app_user="${APP_DB_USER:-documents_app}" -v app_password="${APP_DB_PASSWORD:-documents_app}" \
  -v app_db="$POSTGRES_DB" <<'SQL'
CREATE ROLE :"app_user" LOGIN PASSWORD :'app_password';
GRANT CONNECT ON DATABASE :"app_db" TO :"app_user";
SQL
