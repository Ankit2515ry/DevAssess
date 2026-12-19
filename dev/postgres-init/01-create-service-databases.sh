#!/bin/bash
# Creates one database and one user per service (design 05 §1).
# The postgres image runs this once, when its data volume is empty.
set -euo pipefail

for service in identity challenge assessment workspace submission leaderboard notification ai; do
  psql -v ON_ERROR_STOP=1 --username postgres --dbname postgres \
       -v db="$service" -v role="${service}_svc" -v password="$SERVICE_DB_PASSWORD" <<'SQL'
CREATE ROLE :"role" LOGIN PASSWORD :'password';
CREATE DATABASE :"db" OWNER :"role";
-- By default every user may connect to every database. Remove that.
REVOKE CONNECT ON DATABASE :"db" FROM PUBLIC;
SQL
done
