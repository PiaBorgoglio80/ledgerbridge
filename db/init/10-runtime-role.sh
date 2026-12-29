#!/bin/sh
# Only the disposable PostgreSQL initialization process receives both passwords.
set -eu
: "${APP_DATABASE_PASSWORD:?Runtime database password required}"
if [ "$APP_DATABASE_PASSWORD" = "$POSTGRES_PASSWORD" ]; then
    echo "Owner and application database passwords must differ." >&2
    exit 1
fi
psql --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" --set ON_ERROR_STOP=1 --set app_password="$APP_DATABASE_PASSWORD" <<'SQL'
CREATE ROLE ledgerbridge_app LOGIN PASSWORD :'app_password'
    NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;
REVOKE CONNECT ON DATABASE ledgerbridge FROM PUBLIC;
GRANT CONNECT ON DATABASE ledgerbridge TO ledgerbridge_app;
SQL
