-- Phase 1 SaaS multi-provider authentication:
-- - Open email signup toggle + Google OAuth provider configuration
-- - Email verification and password reset single-use tokens
-- - Per-user email_verified_at and signup_source metadata

ALTER TABLE odometrix.authentication_settings
    ADD COLUMN IF NOT EXISTS saas_open_signup boolean NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS email_verification_required boolean NOT NULL DEFAULT false;

ALTER TABLE odometrix.users
    ADD COLUMN IF NOT EXISTS email_verified_at timestamp with time zone,
    ADD COLUMN IF NOT EXISTS signup_source text NOT NULL DEFAULT 'local';

CREATE TABLE IF NOT EXISTS odometrix.auth_providers (
    provider_key text PRIMARY KEY,
    enabled boolean NOT NULL DEFAULT false,
    client_id text,
    client_secret_encrypted bytea,
    native_client_ids text[] NOT NULL DEFAULT ARRAY[]::text[],
    auto_signup boolean NOT NULL DEFAULT true,
    auto_link_verified_email boolean NOT NULL DEFAULT true,
    config_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    updated_by uuid REFERENCES odometrix.users(id) ON DELETE SET NULL,
    updated_at timestamp with time zone NOT NULL DEFAULT now(),
    CONSTRAINT auth_providers_key_check CHECK (provider_key IN ('google', 'oidc'))
);

INSERT INTO odometrix.auth_providers (provider_key, enabled)
VALUES ('google', false)
ON CONFLICT (provider_key) DO NOTHING;

CREATE TABLE IF NOT EXISTS odometrix.email_verification_tokens (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES odometrix.users(id) ON DELETE CASCADE,
    token_hash bytea NOT NULL UNIQUE,
    expires_at timestamp with time zone NOT NULL,
    consumed_at timestamp with time zone,
    created_at timestamp with time zone NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_email_verification_tokens_user_id
    ON odometrix.email_verification_tokens (user_id);

CREATE TABLE IF NOT EXISTS odometrix.password_reset_tokens (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES odometrix.users(id) ON DELETE CASCADE,
    token_hash bytea NOT NULL UNIQUE,
    expires_at timestamp with time zone NOT NULL,
    consumed_at timestamp with time zone,
    created_at timestamp with time zone NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_password_reset_tokens_user_id
    ON odometrix.password_reset_tokens (user_id);
