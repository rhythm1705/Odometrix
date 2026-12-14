#!/usr/bin/env bash
set -euo pipefail

# Export a self-hosted Riviamigo/Odometrix user bundle JSON file from a
# Raspberry Pi TimescaleDB container for scoped import into a single SaaS user
# via the Odometrix Admin Dashboard (`POST /v1/admin/users/{id}/import-riviamigo`).
#
# Usage:
#   ./scripts/export-riviamigo-user-bundle.sh \
#     --container compose-timescaledb-1 \
#     --user riviamigo \
#     --db riviamigo \
#     --out riviamigo-bundle.json

CONTAINER="compose-timescaledb-1"
DB_USER="riviamigo"
DB_NAME="riviamigo"
OUT_FILE="riviamigo-bundle.json"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --container) CONTAINER="$2"; shift 2 ;;
    --user) DB_USER="$2"; shift 2 ;;
    --db) DB_NAME="$2"; shift 2 ;;
    --out) OUT_FILE="$2"; shift 2 ;;
    -h|--help)
      echo "Usage: $0 [--container compose-timescaledb-1] [--user riviamigo] [--db riviamigo] [--out riviamigo-bundle.json]"
      exit 0
      ;;
    *) echo "Unknown argument: $1" >&2; exit 1 ;;
  esac
done

SCHEMA=$(docker exec -i "$CONTAINER" psql -U "$DB_USER" -d "$DB_NAME" -tAc \
  "SELECT CASE WHEN to_regclass('odometrix.vehicles') IS NOT NULL THEN 'odometrix' WHEN to_regclass('riviamigo.vehicles') IS NOT NULL THEN 'riviamigo' ELSE '' END;")
if [[ -z "$SCHEMA" ]]; then
  echo "Error: could not find odometrix.vehicles or riviamigo.vehicles in $CONTAINER" >&2
  exit 1
fi

echo "Exporting bundle from schema '$SCHEMA' in $CONTAINER to $OUT_FILE..."
docker exec -i "$CONTAINER" psql -U "$DB_USER" -d "$DB_NAME" -tAc "
SELECT json_build_object(
  'vehicles', COALESCE((
    SELECT json_agg(json_build_object(
      'id', id,
      'vin', vin,
      'model', model,
      'name', name
    )) FROM ${SCHEMA}.vehicles
  ), '[]'::json),
  'trips', COALESCE((
    SELECT json_agg(json_build_object(
      'id', id,
      'vehicle_id', vehicle_id,
      'started_at', started_at,
      'ended_at', ended_at,
      'start_lat', start_lat,
      'start_lng', start_lng,
      'end_lat', end_lat,
      'end_lng', end_lng,
      'distance_miles', distance_miles,
      'duration_seconds', duration_seconds,
      'soc_start', soc_start,
      'soc_end', soc_end,
      'efficiency_wh_per_mile', efficiency_wh_per_mile,
      'max_speed_mph', max_speed_mph,
      'drive_mode', drive_mode,
      'outside_temp_c', outside_temp_c,
      'avg_speed_mph', avg_speed_mph,
      'energy_wh', energy_wh,
      'regen_wh', regen_wh
    )) FROM ${SCHEMA}.trips
  ), '[]'::json),
  'charge_sessions', COALESCE((
    SELECT json_agg(json_build_object(
      'id', id,
      'vehicle_id', vehicle_id,
      'started_at', started_at,
      'ended_at', ended_at,
      'location_lat', location_lat,
      'location_lng', location_lng,
      'is_home', is_home,
      'charger_type', charger_type,
      'kwh_added', kwh_added,
      'soc_start', soc_start,
      'soc_end', soc_end,
      'max_charge_rate_kw', max_charge_rate_kw,
      'avg_charge_rate_kw', avg_charge_rate_kw,
      'duration_minutes', duration_minutes,
      'cost_usd', cost_usd
    )) FROM ${SCHEMA}.charge_sessions
  ), '[]'::json),
  'telemetry', COALESCE((
    SELECT json_agg(json_build_object(
      'ts', ts,
      'vehicle_id', vehicle_id,
      'latitude', latitude,
      'longitude', longitude,
      'speed_mph', speed_mph,
      'battery_level', battery_level,
      'distance_to_empty_mi', distance_to_empty_mi,
      'power_state', power_state,
      'charger_state', charger_state,
      'odometer_miles', odometer_miles,
      'outside_temp_c', outside_temp_c,
      'cabin_temp_c', cabin_temp_c,
      'power_kw', power_kw,
      'trip_id', trip_id,
      'charge_session_id', charge_session_id
    )) FROM timeseries.telemetry
  ), '[]'::json),
  'cost_profiles', COALESCE((
    SELECT json_agg(json_build_object(
      'name', name,
      'billing_type', billing_type,
      'rate', rate,
      'session_fee', session_fee,
      'currency', currency
    )) FROM ${SCHEMA}.cost_profiles
  ), '[]'::json)
)::text;
" > "$OUT_FILE"

echo "Done: $OUT_FILE"
