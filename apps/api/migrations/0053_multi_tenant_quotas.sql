-- Phase 2 multi-tenant quotas and ownership scoping:
-- - Per-user plan_tier and max_vehicles quotas
-- - Optional owner_id scoping columns on places and cost_profiles

ALTER TABLE odometrix.users
    ADD COLUMN IF NOT EXISTS plan_tier text NOT NULL DEFAULT 'free',
    ADD COLUMN IF NOT EXISTS max_vehicles integer NOT NULL DEFAULT 5;

ALTER TABLE odometrix.geofences
    ADD COLUMN IF NOT EXISTS owner_id uuid REFERENCES odometrix.users(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_geofences_owner_id
    ON odometrix.geofences (owner_id);

ALTER TABLE odometrix.cost_profiles
    ADD COLUMN IF NOT EXISTS owner_id uuid REFERENCES odometrix.users(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_cost_profiles_owner_id
    ON odometrix.cost_profiles (owner_id);
