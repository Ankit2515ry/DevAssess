#!/bin/bash
# Local PostgreSQL backup & restore drill (design 08 §10.3).
# Dumps each core database, restores into a temporary _drill_tmp_<db> database,
# verifies table counts match, prints elapsed time, and drops ONLY the temporary database.
set -euo pipefail
cd "$(dirname "$0")/.."

DBS=(identity challenge assessment workspace submission)
PSQL=(docker compose -f dev/compose.yml exec -T postgres psql -U postgres -v ON_ERROR_STOP=1 -At)
DUMP=(docker compose -f dev/compose.yml exec -T postgres pg_dump -U postgres -Fc)
RESTORE=(docker compose -f dev/compose.yml exec -T postgres pg_restore -U postgres --no-owner --no-acl)

TMP_DIR=$(mktemp -d)
cleanup() {
  for db in "${DBS[@]}"; do
    "${PSQL[@]}" -d postgres -c "DROP DATABASE IF EXISTS \"_drill_tmp_${db}\";" >/dev/null 2>&1 || true
  done
  rm -rf "$TMP_DIR"
}
trap cleanup EXIT

count_tables_and_rows() {
  local db=$1
  "${PSQL[@]}" -d "$db" -c "
    SELECT count(*) || ':' || coalesce(sum((xpath('/row/cnt/text()',
      query_to_xml(format('SELECT count(*) AS cnt FROM %I.%I', schemaname, tablename), false, true, '')))[1]::text::int), 0)
    FROM pg_tables WHERE schemaname = 'public';"
}

echo "=== PostgreSQL backup & restore drill ==="
start_all=$(date +%s)
for db in "${DBS[@]}"; do
  tmp_db="_drill_tmp_${db}"
  dump_file="$TMP_DIR/${db}.dump"
  t0=$(date +%s)
  "${DUMP[@]}" "$db" > "$dump_file"
  "${PSQL[@]}" -d postgres -c "DROP DATABASE IF EXISTS \"${tmp_db}\";" >/dev/null
  "${PSQL[@]}" -d postgres -c "CREATE DATABASE \"${tmp_db}\";" >/dev/null
  "${RESTORE[@]}" -d "$tmp_db" < "$dump_file"
  src=$(count_tables_and_rows "$db")
  dst=$(count_tables_and_rows "$tmp_db")
  size=$(du -h "$dump_file" | cut -f1)
  elapsed=$(( $(date +%s) - t0 ))
  if [ "$src" != "$dst" ]; then
    echo "[FAIL] $db: source ($src) != restored ($dst)"
    exit 1
  fi
  echo "[PASS] $db: tables:rows=$dst, dump=$size, time=${elapsed}s"
done
echo "Drill complete in $(( $(date +%s) - start_all ))s. All temporary databases dropped; live data untouched."
