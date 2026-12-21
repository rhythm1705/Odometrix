-- Rivian vehicle actions, phone key enrollment metadata, and execution audit log.

CREATE TABLE IF NOT EXISTS odometrix.vehicle_phone_keys (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    vehicle_id uuid NOT NULL UNIQUE REFERENCES odometrix.vehicles(id) ON DELETE CASCADE,
    phone_id text NOT NULL,
    vas_vehicle_id text,
    public_key_pem text NOT NULL,
    vehicle_public_key_pem text,
    encrypted_key_material bytea NOT NULL,
    enrollment_state text NOT NULL DEFAULT 'pending_ble'
        CHECK (enrollment_state IN ('pending_ble', 'paired', 'revoked')),
    enrolled_at timestamptz NOT NULL DEFAULT now(),
    paired_at timestamptz,
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS odometrix.vehicle_command_executions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    vehicle_id uuid NOT NULL REFERENCES odometrix.vehicles(id) ON DELETE CASCADE,
    user_id uuid NOT NULL REFERENCES odometrix.users(id) ON DELETE CASCADE,
    action text NOT NULL,
    params_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    transport text NOT NULL
        CHECK (transport IN ('cloud', 'parallax', 'legacy_gql')),
    rivian_command_id text,
    status text NOT NULL DEFAULT 'queued'
        CHECK (status IN ('queued', 'sent', 'succeeded', 'failed', 'timed_out')),
    error_message text,
    created_at timestamptz NOT NULL DEFAULT now(),
    completed_at timestamptz
);

CREATE INDEX IF NOT EXISTS idx_vehicle_command_executions_vehicle_created
    ON odometrix.vehicle_command_executions (vehicle_id, created_at DESC);
