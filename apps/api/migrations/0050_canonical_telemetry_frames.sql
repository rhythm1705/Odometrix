-- Canonical SI-metric telemetry columns on timeseries.telemetry.
-- Preserves existing Rivian columns and TimescaleDB hypertable compression/retention policies.

ALTER TABLE timeseries.telemetry
    ADD COLUMN IF NOT EXISTS primary_energy_pct double precision,
    ADD COLUMN IF NOT EXISTS secondary_energy_pct double precision,
    ADD COLUMN IF NOT EXISTS primary_range_km double precision,
    ADD COLUMN IF NOT EXISTS energy_rate_kw double precision,
    ADD COLUMN IF NOT EXISTS fuel_flow_lph double precision,
    ADD COLUMN IF NOT EXISTS odometer_km double precision,
    ADD COLUMN IF NOT EXISTS speed_mps double precision,
    ADD COLUMN IF NOT EXISTS battery_12v_v double precision,
    ADD COLUMN IF NOT EXISTS tpms_json jsonb,
    ADD COLUMN IF NOT EXISTS status_flags_json jsonb,
    ADD COLUMN IF NOT EXISTS source_provider text;
