#!/bin/sh
# Database roles of a microservice (ADR-19, ADR-36). Used by audit-db and context-db.
# The postgres image runs it once, as the container superuser, only when the data volume is
# empty (first start). To run it again: docker compose down -v <service> (deletes its data).
#
#   SERVICE_DB_OWNER : owns the database and the public schema; Flyway migrations run as it.
#   SERVICE_DB_APP   : runtime role of the service. It only gets CONNECT and USAGE here; each
#                      service grants its table privileges in its own migrations (audit-service
#                      gives audit_app only INSERT and SELECT on audit_events, ADR-36).
#
# Passwords come from environment variables (.env), never from this file. Same statements as
# audit-service/src/test/resources/db/init-audit-roles.sql.
set -eu

: "${SERVICE_DB_OWNER:?}" "${SERVICE_DB_OWNER_PASSWORD:?}"
: "${SERVICE_DB_APP:?}" "${SERVICE_DB_APP_PASSWORD:?}"

psql -v ON_ERROR_STOP=1 \
     --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
     -v owner="$SERVICE_DB_OWNER" -v owner_password="$SERVICE_DB_OWNER_PASSWORD" \
     -v app="$SERVICE_DB_APP" -v app_password="$SERVICE_DB_APP_PASSWORD" \
     -v db="$POSTGRES_DB" <<'SQL'
CREATE ROLE :"owner" WITH LOGIN PASSWORD :'owner_password';
CREATE ROLE :"app" WITH LOGIN PASSWORD :'app_password';

ALTER DATABASE :"db" OWNER TO :"owner";
ALTER SCHEMA public OWNER TO :"owner";

GRANT CONNECT ON DATABASE :"db" TO :"app";
GRANT USAGE ON SCHEMA public TO :"app";
SQL
