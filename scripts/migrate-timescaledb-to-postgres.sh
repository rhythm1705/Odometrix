#!/usr/bin/env bash
set -euo pipefail

# Migrate data from a TimescaleDB-backed Riviamigo/Odometrix database (for
# example, running in Docker on a Raspberry Pi) to a plain PostgreSQL database
# (such as Railway's managed PostgreSQL).
#
# Prerequisites:
#   1. Deploy the plain-PostgreSQL Odometrix API against the target database so
#      migrations create the `odometrix` and `timeseries` schemas, then stop/pause
#      the API during the copy.
#   2. Stop the source API container (e.g. `docker stop compose-riviamigo-1`) so
#      no new telemetry or sessions are written while exporting.
#
# Usage:
#   ./scripts/migrate-timescaledb-to-postgres.sh \
#     --source-container compose-timescaledb-1 \
#     --source-user riviamigo \
#     --source-db riviamigo \
#     --target-url "$RAILWAY_DATABASE_URL"

SOURCE_CONTAINER=""
SOURCE_USER="riviamigo"
SOURCE_DB="riviamigo"
SOURCE_URL=""
TARGET_URL="${TARGET_DATABASE_URL:-}"
TRUNCATE_TARGET="false"

usage() {
  cat <<'EOF'
Usage: migrate-timescaledb-to-postgres.sh [options]

Source options (choose either --source-container or --source-url):
  --source-container <name>   Docker container running TimescaleDB (e.g. compose-timescaledb-1)
  --source-user <user>        Postgres user inside container (default: riviamigo)
  --source-db <db>            Database name inside container (default: riviamigo)
  --source-url <url>          Direct PostgreSQL connection URL for source TimescaleDB

Target options:
  --target-url <url>          Target plain PostgreSQL URL (or set TARGET_DATABASE_URL)
  --truncate                  Truncate existing rows in target tables before importing
  -h, --help                  Show this help message
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --source-container) SOURCE_CONTAINER="$2"; shift 2 ;;
    --source-user) SOURCE_USER="$2"; shift 2 ;;
    --source-db) SOURCE_DB="$2"; shift 2 ;;
    --source-url) SOURCE_URL="$2"; shift 2 ;;
    --target-url) TARGET_URL="$2"; shift 2 ;;
    --truncate) TRUNCATE_TARGET="true"; shift ;;
    -h|--help) usage; exit 0 ;;
    *) echo "Unknown argument: $1" >&2; usage; exit 1 ;;
  esac
done

if [[ -z "$TARGET_URL" ]]; then
  echo "Error: --target-url (or TARGET_DATABASE_URL) is required." >&2
  exit 1
fi

if [[ -z "$SOURCE_CONTAINER" && -z "$SOURCE_URL" ]]; then
  echo "Error: either --source-container or --source-url is required." >&2
  exit 1
fi

if ! command -v psql >/dev/null 2>&1; then
  echo "Error: psql is required on the host running this script." >&2
  exit 1
fi

run_source_psql() {
  if [[ -n "$SOURCE_CONTAINER" ]]; then
    docker exec -i "$SOURCE_CONTAINER" psql -U "$SOURCE_USER" -d "$SOURCE_DB" -v ON_ERROR_STOP=1 "$@"
  else
    psql "$SOURCE_URL" -v ON_ERROR_STOP=1 "$@"
  fi
}

run_target_psql() {
  psql "$TARGET_URL" -v ON_ERROR_STOP=1 "$@"
}

echo "Checking target schema..."
TARGET_READY=$(run_target_psql -tAc "SELECT (to_regclass('odometrix.users') IS NOT NULL AND to_regclass('timeseries.telemetry') IS NOT NULL)::text;")
if [[ "$TARGET_READY" != "true" ]]; then
  echo "Error: target database does not have odometrix.users / timeseries.telemetry." >&2
  echo "Boot the Odometrix API once against the target database first so migrations create the schema." >&2
  exit 1
fi

SOURCE_SCHEMA=$(run_source_psql -tAc "SELECT CASE WHEN to_regclass('odometrix.users') IS NOT NULL THEN 'odometrix' WHEN to_regclass('riviamigo.users') IS NOT NULL THEN 'riviamigo' ELSE '' END;")
if [[ -z "$SOURCE_SCHEMA" ]]; then
  echo "Error: could not find odometrix.users or riviamigo.users in source database." >&2
  exit 1
fi
echo "Detected source application schema: $SOURCE_SCHEMA"

WORKDIR=$(mktemp -d)
trap 'rm -rf "$WORKDIR"' EXIT

# Discover base tables in source app schema (excluding _sqlx_migrations) plus timeseries.telemetry.
TABLES=$(run_source_psql -tAc "
  SELECT table_schema || '.' || table_name
  FROM information_schema.tables
  WHERE table_type = 'BASE TABLE'
    AND (
      (table_schema = '$SOURCE_SCHEMA' AND table_name <> '_sqlx_migrations')
      OR (table_schema = 'timeseries' AND table_name = 'telemetry')
    )
  ORDER BY table_schema, table_name;
")

if [[ -z "$TABLES" ]]; then
  echo "Error: no source tables found to migrate." >&2
  exit 1
fi

if [[ "$TRUNCATE_TARGET" == "true" ]]; then
  echo "Truncating target tables before import..."
  TRUNCATE_LIST=""
  for src_table in $TABLES; do
    dst_table="${src_table/#${SOURCE_SCHEMA}./odometrix.}"
    if [[ -n "$TRUNCATE_LIST" ]]; then
      TRUNCATE_LIST+=", "
    fi
    TRUNCATE_LIST+="$dst_table"
  done
  run_target_psql -c "TRUNCATE TABLE $TRUNCATE_LIST RESTART IDENTITY CASCADE;"
fi

echo "Exporting and importing tables..."
for src_table in $TABLES; do
  dst_table="${src_table/#${SOURCE_SCHEMA}./odometrix.}"
  target_exists=$(run_target_psql -tAc "SELECT (to_regclass('$dst_table') IS NOT NULL)::text;")
  if [[ "$target_exists" != "true" ]]; then
    echo "  Skipping $src_table (target $dst_table does not exist)"
    continue
  fi

  # Intersect column names so additive columns on newer schemas default cleanly.
  src_cols=$(run_source_psql -tAc "
    SELECT string_agg(column_name, ',')
    FROM information_schema.columns
    WHERE table_schema = split_part('$src_table', '.', 1)
      AND table_name = split_part('$src_table', '.', 2);
  ")
  dst_cols=$(run_target_psql -tAc "
    SELECT string_agg(quote_ident(column_name), ', ')
    FROM information_schema.columns
    WHERE table_schema = split_part('$dst_table', '.', 1)
      AND table_name = split_part('$dst_table', '.', 2)
      AND column_name = ANY(string_to_array('$src_cols', ','));
  ")

  if [[ -z "$dst_cols" ]]; then
    echo "  Skipping $src_table (no matching columns)"
    continue
  fi

  dump_file="$WORKDIR/${dst_table}.bin"
  echo "  Copying $src_table -> $dst_table"
  run_source_psql -c "\\copy (SELECT $dst_cols FROM $src_table) TO STDOUT WITH (FORMAT binary)" > "$dump_file"

  {
    echo "BEGIN;"
    echo "SET session_replication_role = 'replica';"
    echo "\\copy $dst_table ($dst_cols) FROM '$dump_file' WITH (FORMAT binary)"
    echo "SET session_replication_role = 'origin';"
    echo "COMMIT;"
  } | run_target_psql >/dev/null
done

echo "Resetting target sequences..."
run_target_psql -c "
DO \$\$
DECLARE
  seq_rec record;
  max_val bigint;
BEGIN
  FOR seq_rec IN
    SELECT
      n.nspname AS schema_name,
      c.relname AS table_name,
      a.attname AS column_name,
      pg_get_serial_sequence(format('%I.%I', n.nspname, c.relname), a.attname) AS seq_name
    FROM pg_class c
    JOIN pg_namespace n ON n.oid = c.relnamespace
    JOIN pg_attribute a ON a.attrelid = c.oid
    WHERE n.nspname = 'odometrix'
      AND c.relkind = 'r'
      AND a.attnum > 0
      AND NOT a.attisdropped
  LOOP
    IF seq_rec.seq_name IS NOT NULL THEN
      EXECUTE format('SELECT COALESCE(MAX(%I), 0) FROM %I.%I', seq_rec.column_name, seq_rec.schema_name, seq_rec.table_name)
        INTO max_val;
      IF max_val > 0 THEN
        PERFORM setval(seq_rec.seq_name, max_val, true);
      ELSE
        PERFORM setval(seq_rec.seq_name, 1, false);
      END IF;
    END IF;
  END LOOP;
END
\$\$;
" >/dev/null

echo ""
echo "Row count verification:"
printf "%-32s %12s %12s\n" "Table" "Source" "Target"
printf "%-32s %12s %12s\n" "-----" "------" "------"
for tbl in users vehicles trips charge_sessions dashboards; do
  src_cnt=$(run_source_psql -tAc "SELECT count(*) FROM ${SOURCE_SCHEMA}.${tbl};" 2>/dev/null || echo "n/a")
  dst_cnt=$(run_target_psql -tAc "SELECT count(*) FROM odometrix.${tbl};" 2>/dev/null || echo "n/a")
  printf "%-32s %12s %12s\n" "odometrix.${tbl}" "$src_cnt" "$dst_cnt"
done
src_tel=$(run_source_psql -tAc "SELECT count(*) FROM timeseries.telemetry;" 2>/dev/null || echo "n/a")
dst_tel=$(run_target_psql -tAc "SELECT count(*) FROM timeseries.telemetry;" 2>/dev/null || echo "n/a")
printf "%-32s %12s %12s\n" "timeseries.telemetry" "$src_tel" "$dst_tel"

echo ""
echo "Migration complete."
