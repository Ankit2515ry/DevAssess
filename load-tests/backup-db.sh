#!/bin/bash
# Saves every PostgreSQL database of the dev stack before the end-to-end tests (P3), which add rows.
# The dumps stay in dev/.run/perf-backup/<time>/ (ignored by Git) and only you can read them.
# To restore one database (this replaces its content):
#   docker compose -f dev/compose.yml exec -T postgres pg_restore -U postgres --clean --if-exists -d <db> < <file>.dump
set -euo pipefail
cd "$(dirname "$0")/.."
dir="dev/.run/perf-backup/$(date +%Y%m%d-%H%M%S)"
umask 077
mkdir -p "$dir"
compose=(docker compose -f dev/compose.yml)
dbs=$("${compose[@]}" exec -T postgres psql -U postgres -XAtc \
      "select datname from pg_database where not datistemplate and datname <> 'postgres' order by 1")
for db in $dbs; do
  "${compose[@]}" exec -T postgres pg_dump -U postgres -Fc "$db" > "$dir/$db.dump"
  echo "$db: $(du -h "$dir/$db.dump" | cut -f1)"
done
echo "Saved in $dir"
