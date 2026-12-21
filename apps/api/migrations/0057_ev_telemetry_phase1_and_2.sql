-- Migration 0057: EV Telemetry Phase 1 & Phase 2
-- Adds OTA progress/install telemetry, pack temp min/max, camping/trailer/driver
-- fields, charging slowdown reason spans, trip metadata & weather/climate
-- metrics, Free RAN expiry tracking, multi-currency charge fields, and expands
-- odometrix.vehicle_state_periods to support all 10 operational vehicle states.

-- 1. Extend timeseries.telemetry with OTA progress, pack temps, and context flags
ALTER TABLE timeseries.telemetry
    ADD COLUMN IF NOT EXISTS ota_download_progress DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS ota_install_progress DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS ota_install_ready TEXT,
    ADD COLUMN IF NOT EXISTS ota_install_time TEXT,
    ADD COLUMN IF NOT EXISTS ota_install_duration INTEGER,
    ADD COLUMN IF NOT EXISTS ota_install_type TEXT,
    ADD COLUMN IF NOT EXISTS pack_temp_min_c DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS pack_temp_max_c DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS camping_active BOOLEAN,
    ADD COLUMN IF NOT EXISTS trailer_connected BOOLEAN,
    ADD COLUMN IF NOT EXISTS active_driver_name TEXT;

-- 2. Charging slowdown / derate reason spans
CREATE TABLE IF NOT EXISTS timeseries.charge_slowdown_spans (
    id BIGSERIAL PRIMARY KEY,
    vehicle_id UUID NOT NULL,
    session_id UUID,
    started_at TIMESTAMPTZ NOT NULL,
    ended_at TIMESTAMPTZ,
    reason TEXT NOT NULL,
    power_kw DOUBLE PRECISION,
    soc_pct DOUBLE PRECISION,
    pack_temp_max_c DOUBLE PRECISION
);

CREATE INDEX IF NOT EXISTS idx_charge_slowdown_spans_vehicle_started
    ON timeseries.charge_slowdown_spans (vehicle_id, started_at DESC);

CREATE INDEX IF NOT EXISTS idx_charge_slowdown_spans_session_started
    ON timeseries.charge_slowdown_spans (session_id, started_at ASC)
    WHERE session_id IS NOT NULL;

-- 3. OTA progress / install lifecycle events
CREATE TABLE IF NOT EXISTS odometrix.ota_events (
    id BIGSERIAL PRIMARY KEY,
    vehicle_id UUID NOT NULL REFERENCES odometrix.vehicles(id) ON DELETE CASCADE,
    target_version TEXT NOT NULL,
    stage TEXT NOT NULL,
    download_progress DOUBLE PRECISION,
    install_progress DOUBLE PRECISION,
    install_type TEXT,
    install_duration_min INTEGER,
    observed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_ota_events_vehicle_observed
    ON odometrix.ota_events (vehicle_id, observed_at DESC);

-- 4. Trip metadata, notes, soft delete, and derived weather/climate/energy metrics
ALTER TABLE odometrix.trips
    ADD COLUMN IF NOT EXISTS notes TEXT,
    ADD COLUMN IF NOT EXISTS place_override TEXT,
    ADD COLUMN IF NOT EXISTS trailer_active BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS wheel_tire_config TEXT,
    ADD COLUMN IF NOT EXISTS rms_speed_mph DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS downhill_net_gain_wh DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS headwind_mph DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS max_wind_gust_mph DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS defrost_used BOOLEAN,
    ADD COLUMN IF NOT EXISTS steering_wheel_heat_used BOOLEAN,
    ADD COLUMN IF NOT EXISTS cabin_precon_used BOOLEAN,
    ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMPTZ;

CREATE INDEX IF NOT EXISTS idx_trips_active_vehicle_started
    ON odometrix.trips (vehicle_id, started_at DESC)
    WHERE deleted_at IS NULL;

-- 5. Vehicle-level Free RAN expiry and wheel/tire config
ALTER TABLE odometrix.vehicles
    ADD COLUMN IF NOT EXISTS free_ran_expires_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS wheel_tire_config TEXT;

-- 6. Charging session dispensed vs. delivered energy, cable loss, currency & cost confirmation
ALTER TABLE odometrix.charge_sessions
    ADD COLUMN IF NOT EXISTS dispensed_kwh DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS delivered_kwh DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS cable_loss_pct DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS currency TEXT NOT NULL DEFAULT 'USD',
    ADD COLUMN IF NOT EXISTS cost_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS notes TEXT;

-- 7. Expand vehicle_state_periods CHECK constraint to all 10+ operational states
DO $$
DECLARE
    constraint_name TEXT;
BEGIN
    SELECT c.conname INTO constraint_name
    FROM pg_constraint c
    JOIN pg_class t ON c.conrelid = t.oid
    JOIN pg_namespace n ON t.relnamespace = n.oid
    WHERE n.nspname = 'odometrix'
      AND t.relname = 'vehicle_state_periods'
      AND c.contype = 'c'
      AND pg_get_constraintdef(c.oid) ILIKE '%state%';

    IF constraint_name IS NOT NULL THEN
        EXECUTE format(
            'ALTER TABLE odometrix.vehicle_state_periods DROP CONSTRAINT %I',
            constraint_name
        );
    END IF;
END $$;

ALTER TABLE odometrix.vehicle_state_periods
    ADD CONSTRAINT vehicle_state_periods_state_check
    CHECK (state IN (
        'drive',
        'charging',
        'camping',
        'pet_mode',
        'preconditioning',
        'gear_guard',
        'service_mode',
        'updating',
        'idle',
        'ready',
        'sleep',
        'offline',
        'unknown'
    ));
