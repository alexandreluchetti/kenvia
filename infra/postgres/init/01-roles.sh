#!/bin/sh
# Runs once, on the first start of an empty Postgres volume (docker-entrypoint-initdb.d).
#  - Creates the runtime role used by the app: LOGIN, not superuser, no BYPASSRLS -> Row-Level Security applies.
#    Grants on tables are given by the Flyway migrations (default privileges).
#  - Creates the database used by Evolution API.
set -e

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<EOSQL
CREATE ROLE "${KENVIA_DB_APP_USER}" LOGIN PASSWORD '${KENVIA_DB_APP_PASSWORD}' NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;
CREATE DATABASE evolution;
EOSQL
