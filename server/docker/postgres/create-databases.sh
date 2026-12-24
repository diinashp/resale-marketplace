#!/bin/sh
set -eu
for database in marketplace_users marketplace_listings marketplace_reservations marketplace_notifications; do
    psql --host=postgres --username="$POSTGRES_USER" --dbname=postgres \
        --set=ON_ERROR_STOP=1 --set=db="$database" <<'SQL'
SELECT format('CREATE DATABASE %I', :'db')
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = :'db')
\gexec
SQL
done
