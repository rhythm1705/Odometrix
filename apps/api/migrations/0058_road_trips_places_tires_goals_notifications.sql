-- Migration 0058: Road Trips, Saved Place auto-tags, Wheels & Tires,
-- Mileage & Lease Goals, and Alert/Notification Engine.

-- 1. Road Trips
CREATE TABLE IF NOT EXISTS odometrix.road_trips (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    vehicle_id      UUID NOT NULL REFERENCES odometrix.vehicles(id) ON DELETE CASCADE,
    user_id         UUID NOT NULL REFERENCES odometrix.users(id) ON DELETE CASCADE,
    title           TEXT NOT NULL,
    notes           TEXT,
    status          TEXT NOT NULL DEFAULT 'completed'
                    CHECK (status IN ('live', 'scheduled', 'completed')),
    keep_open       BOOLEAN NOT NULL DEFAULT FALSE,
    started_at      TIMESTAMPTZ NOT NULL,
    ended_at        TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_road_trips_vehicle_started
    ON odometrix.road_trips (vehicle_id, started_at DESC);

CREATE TABLE IF NOT EXISTS odometrix.road_trip_items (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    road_trip_id    UUID NOT NULL REFERENCES odometrix.road_trips(id) ON DELETE CASCADE,
    item_type       TEXT NOT NULL CHECK (item_type IN ('trip', 'charge')),
    item_id         UUID NOT NULL,
    sort_order      INT NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (road_trip_id, item_type, item_id)
);

-- 2. Saved Places auto-tag defaults
ALTER TABLE odometrix.geofences
    ADD COLUMN IF NOT EXISTS auto_tag_ids UUID[] NOT NULL DEFAULT '{}';

-- 3. Wheels & Tires
CREATE TABLE IF NOT EXISTS odometrix.tire_sets (
    id                          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    vehicle_id                  UUID NOT NULL REFERENCES odometrix.vehicles(id) ON DELETE CASCADE,
    name                        TEXT NOT NULL,
    brand                       TEXT,
    model                       TEXT,
    size_spec                   TEXT,
    rivian_config_key           TEXT,
    is_active                   BOOLEAN NOT NULL DEFAULT TRUE,
    installed_at                TIMESTAMPTZ NOT NULL DEFAULT now(),
    installed_odometer_miles    DOUBLE PRECISION NOT NULL DEFAULT 0,
    removed_at                  TIMESTAMPTZ,
    removed_odometer_miles      DOUBLE PRECISION,
    rotation_interval_miles     DOUBLE PRECISION NOT NULL DEFAULT 7500,
    last_rotated_at             TIMESTAMPTZ,
    last_rotated_odometer_miles DOUBLE PRECISION,
    notes                       TEXT,
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_tire_sets_vehicle_active
    ON odometrix.tire_sets (vehicle_id, is_active);

CREATE TABLE IF NOT EXISTS odometrix.tire_events (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tire_set_id     UUID NOT NULL REFERENCES odometrix.tire_sets(id) ON DELETE CASCADE,
    vehicle_id      UUID NOT NULL REFERENCES odometrix.vehicles(id) ON DELETE CASCADE,
    event_type      TEXT NOT NULL CHECK (event_type IN ('installed', 'rotated', 'removed', 'auto_swap_detected')),
    odometer_miles  DOUBLE PRECISION,
    occurred_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    notes           TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_tire_events_set_occurred
    ON odometrix.tire_events (tire_set_id, occurred_at DESC);

-- 4. Mileage & Lease Goals
CREATE TABLE IF NOT EXISTS odometrix.vehicle_mileage_goals (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    vehicle_id              UUID NOT NULL UNIQUE REFERENCES odometrix.vehicles(id) ON DELETE CASCADE,
    goal_type               TEXT NOT NULL DEFAULT 'lease'
                            CHECK (goal_type IN ('monthly', 'yearly', 'lease')),
    allowance_miles         DOUBLE PRECISION NOT NULL,
    start_odometer_miles    DOUBLE PRECISION NOT NULL DEFAULT 0,
    started_at              TIMESTAMPTZ NOT NULL,
    ends_at                 TIMESTAMPTZ NOT NULL,
    exclude_road_trips      BOOLEAN NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- 5. Alert & Notification Engine
CREATE TABLE IF NOT EXISTS odometrix.notification_rules (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    vehicle_id      UUID NOT NULL REFERENCES odometrix.vehicles(id) ON DELETE CASCADE,
    user_id         UUID NOT NULL REFERENCES odometrix.users(id) ON DELETE CASCADE,
    rule_key        TEXT NOT NULL,
    enabled         BOOLEAN NOT NULL DEFAULT TRUE,
    push_enabled    BOOLEAN NOT NULL DEFAULT TRUE,
    email_enabled   BOOLEAN NOT NULL DEFAULT FALSE,
    config_json     JSONB NOT NULL DEFAULT '{}'::jsonb,
    last_fired_at   TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (vehicle_id, user_id, rule_key)
);

CREATE TABLE IF NOT EXISTS odometrix.notifications (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID NOT NULL REFERENCES odometrix.users(id) ON DELETE CASCADE,
    vehicle_id      UUID REFERENCES odometrix.vehicles(id) ON DELETE CASCADE,
    rule_key        TEXT NOT NULL,
    severity        TEXT NOT NULL DEFAULT 'info'
                    CHECK (severity IN ('info', 'warning', 'critical')),
    title           TEXT NOT NULL,
    body            TEXT NOT NULL,
    deep_link       TEXT,
    read_at         TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_notifications_user_created
    ON odometrix.notifications (user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS odometrix.device_push_tokens (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID NOT NULL REFERENCES odometrix.users(id) ON DELETE CASCADE,
    platform        TEXT NOT NULL DEFAULT 'android_unifiedpush'
                    CHECK (platform IN ('android_unifiedpush', 'android_fcm')),
    token_or_url    TEXT NOT NULL,
    device_name     TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (user_id, token_or_url)
);
