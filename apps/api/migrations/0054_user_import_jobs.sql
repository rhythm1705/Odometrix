-- Phase 3 scoped per-user Riviamigo importer job ledger.

CREATE TABLE IF NOT EXISTS odometrix.user_import_jobs (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    target_user_id uuid NOT NULL REFERENCES odometrix.users(id) ON DELETE CASCADE,
    requested_by uuid REFERENCES odometrix.users(id) ON DELETE SET NULL,
    source_type text NOT NULL DEFAULT 'riviamigo_bundle',
    status text NOT NULL DEFAULT 'running',
    summary_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    error_message text,
    created_at timestamp with time zone NOT NULL DEFAULT now(),
    completed_at timestamp with time zone
);

CREATE INDEX IF NOT EXISTS idx_user_import_jobs_target_user_id
    ON odometrix.user_import_jobs (target_user_id, created_at DESC);
