-- Odometrix multi-vehicle registry, encrypted provider connections, and unified energy sessions.
-- Keeps physical schema `riviamigo` during transition so live installations upgrade with zero breakage.

-- 1. Generalize vehicles registry for cars, motorcycles, and e-bikes across EV, ICE, hybrid, and PHEV.
ALTER TABLE riviamigo.vehicles
    ALTER COLUMN rivian_vehicle_id DROP NOT NULL,
    ADD COLUMN IF NOT EXISTS provider text NOT NULL DEFAULT 'rivian'
        CHECK (provider IN ('rivian', 'tesla', 'volvo', 'ble_obd2', 'ble_ebike')),
    ADD COLUMN IF NOT EXISTS provider_vehicle_id text,
    ADD COLUMN IF NOT EXISTS vehicle_type text NOT NULL DEFAULT 'car'
        CHECK (vehicle_type IN ('car', 'motorcycle', 'ebike')),
    ADD COLUMN IF NOT EXISTS powertrain text NOT NULL DEFAULT 'ev'
        CHECK (powertrain IN ('ev', 'ice', 'phev', 'hybrid')),
    ADD COLUMN IF NOT EXISTS connection_mode text NOT NULL DEFAULT 'cloud'
        CHECK (connection_mode IN ('cloud', 'client_push')),
    ADD COLUMN IF NOT EXISTS display_name text,
    ADD COLUMN IF NOT EXISTS capabilities jsonb NOT NULL DEFAULT '{
        "has_hv_battery": true,
        "has_fuel_tank": false,
        "has_charging": true,
        "has_phantom_drain": true,
        "has_tpms": true,
        "has_closures": true,
        "supports_live_stream": true
    }'::jsonb;

UPDATE riviamigo.vehicles
SET provider_vehicle_id = COALESCE(provider_vehicle_id, rivian_vehicle_id),
    display_name = COALESCE(display_name, name, model)
WHERE provider_vehicle_id IS NULL OR display_name IS NULL;

CREATE UNIQUE INDEX IF NOT EXISTS idx_vehicles_user_provider_ext_id
    ON riviamigo.vehicles (user_id, provider, provider_vehicle_id)
    WHERE provider_vehicle_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_vehicles_user_connection_mode
    ON riviamigo.vehicles (user_id, connection_mode, provider);

-- 2. Encrypted per-vehicle provider connections (NULL credentials allowed for client_push vehicles).
CREATE TABLE IF NOT EXISTS riviamigo.vehicle_connections (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    vehicle_id uuid NOT NULL UNIQUE REFERENCES riviamigo.vehicles(id) ON DELETE CASCADE,
    user_id uuid NOT NULL REFERENCES riviamigo.users(id) ON DELETE CASCADE,
    provider text NOT NULL CHECK (provider IN ('rivian', 'tesla', 'volvo', 'ble_obd2', 'ble_ebike')),
    connection_mode text NOT NULL CHECK (connection_mode IN ('cloud', 'client_push')),
    encrypted_credentials bytea,
    key_version smallint NOT NULL DEFAULT 1,
    token_expires_at timestamp with time zone,
    oauth_scopes text[],
    last_refreshed_at timestamp with time zone,
    status text NOT NULL DEFAULT 'connected'
        CHECK (status IN ('connected', 'needs_reauth', 'paused', 'client_push_ready', 'error')),
    last_error text,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT vehicle_connections_creds_mode_check CHECK (
        connection_mode = 'client_push' OR encrypted_credentials IS NOT NULL
    )
);

CREATE INDEX IF NOT EXISTS idx_vehicle_connections_user_status
    ON riviamigo.vehicle_connections (user_id, provider, status);

INSERT INTO riviamigo.vehicle_connections
    (vehicle_id, user_id, provider, connection_mode, encrypted_credentials, last_refreshed_at, status)
SELECT vc.vehicle_id, v.user_id, v.provider, v.connection_mode, vc.encrypted_tokens, vc.last_refreshed_at, 'connected'
FROM riviamigo.vehicle_credentials vc
JOIN riviamigo.vehicles v ON v.id = vc.vehicle_id
ON CONFLICT (vehicle_id) DO NOTHING;

-- 3. Unified energy sessions (EV/PHEV charging + ICE/hybrid/PHEV refueling) with Peak >= Avg validation.
CREATE TABLE IF NOT EXISTS riviamigo.energy_sessions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    vehicle_id uuid NOT NULL REFERENCES riviamigo.vehicles(id) ON DELETE CASCADE,
    user_id uuid NOT NULL REFERENCES riviamigo.users(id) ON DELETE CASCADE,
    session_kind text NOT NULL CHECK (session_kind IN ('charge', 'refuel')),
    started_at timestamp with time zone NOT NULL,
    ended_at timestamp with time zone,
    latitude double precision,
    longitude double precision,
    location_name text,
    geofence_id uuid REFERENCES riviamigo.geofences(id) ON DELETE SET NULL,
    primary_energy_start_pct double precision,
    primary_energy_end_pct double precision,
    energy_added_kwh double precision,
    energy_used_kwh double precision,
    peak_kw double precision,
    avg_kw double precision,
    charger_type text,
    fuel_added_liters double precision,
    fuel_grade text,
    odometer_km double precision,
    total_cost double precision,
    currency_code text DEFAULT 'USD',
    legacy_charge_session_id uuid UNIQUE REFERENCES riviamigo.charge_sessions(id) ON DELETE SET NULL,
    metadata jsonb NOT NULL DEFAULT '{}'::jsonb,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT energy_sessions_peak_ge_avg_check CHECK (
        peak_kw IS NULL OR avg_kw IS NULL OR peak_kw >= avg_kw
    )
);

CREATE INDEX IF NOT EXISTS idx_energy_sessions_user_vehicle_started
    ON riviamigo.energy_sessions (user_id, vehicle_id, started_at DESC);
