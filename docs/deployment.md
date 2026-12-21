---
title: Railway Deployment Pipeline & Rollback Runbook
description: Manage the PR -> main -> Raspberry Pi staging -> Railway production deployment pipeline, database migrations, maintenance binaries, and rollbacks.
sidebar_label: Railway Deployment Pipeline
---

# Railway Deployment Pipeline & Rollback Runbook

Odometrix's hosted API (`apps/api`) and bundled web/docs assets deploy to **Railway** (`production` only) after verification on **Raspberry Pi staging** through a `PR -> main -> Raspberry Pi staging -> Railway production` pipeline.

## 1. Promotion Flow (`PR -> main -> Raspberry Pi staging -> Railway production`)

1. **Pull Request -> `main`**
   - Every PR targeting `main` runs the repository CI checks:
     - `PR Backend` (`.github/workflows/backend.yml`): migration integrity, whitespace, `cargo fmt --all --check`, `cargo sqlx migrate run`, `cargo sqlx prepare --check`, `cargo clippy --all-targets --all-features -- -D warnings`, and `cargo test --all --all-features`.
     - `PR Frontend` (`.github/workflows/frontend.yml`): `pnpm turbo typecheck` and `pnpm test`.
     - `PR Quality` (`.github/workflows/quality.yml`): hygiene, dependency policy, lint, color tokens, logging, docs contract (`pnpm docs:check`), and Compose checks.
     - `Android PR Checks` (`.github/workflows/android-pr.yml`): path-filtered to `apps/android/**`, running `./gradlew testStagingDebugUnitTest testProductionDebugUnitTest assembleStagingDebug assembleProductionDebug`.
2. **Merge to `main` -> Raspberry Pi Staging (GHCR ARM64 Image)**
   - `.github/workflows/build-staging-image.yml` builds `apps/api/Dockerfile.railway` on a native `linux/arm64` runner and publishes `ghcr.io/rhythm1705/odometrix-staging:latest` and `ghcr.io/rhythm1705/odometrix-staging:sha-<sha>`.
   - On the Raspberry Pi, pull and restart the isolated `odometrix-staging` Compose stack (plain PostgreSQL 18 + Redis, matching Railway `production` without incurring Railway staging costs): `docker compose -f docker-compose.staging.yml --env-file .env.staging pull && docker compose -f docker-compose.staging.yml --env-file .env.staging up -d`.
   - Verify the change against demo/emulated vehicles (`OEM_DEV_API_AUTOSTART=true`) and `GET http://<pi-host>:8081/health` before promoting.
3. **Promote `main` -> Railway `production` (Manual Gate)**
   - `.github/workflows/promote-production.yml` triggers only via `workflow_dispatch` with a `git_ref` input (commit SHA, tag, or `main`).
   - The job targets the GitHub `Odometrix / production` environment so required reviewers / deployment protection rules gate every production rollout.
   - It deploys the verified `git_ref` to Railway `production` using `RAILWAY_PRODUCTION_TOKEN` and polls `PRODUCTION_HEALTHCHECK_URL` (defaulting to `https://odometrix-production.up.railway.app/health`) until `200 OK`.

### Required GitHub Configuration

- **GitHub Environments**: Ensure the `Odometrix / production` environment exists in **Settings -> Environments**. Add required reviewers to `Odometrix / production`.
- **GitHub Secrets** (environment-scoped):
  - `RAILWAY_PRODUCTION_TOKEN` in `Odometrix / production` (project token scoped to Railway `production`)
- **GitHub Variables** (optional environment-scoped):
  - `PRODUCTION_HEALTHCHECK_URL` (defaults to `https://odometrix-production.up.railway.app/health`)
- **Railway Auto-Deploy**: Once `RAILWAY_PRODUCTION_TOKEN` is configured in GitHub Actions, disconnect automatic branch deploys on the `production` `Odometrix` service in Railway so only `promote-production.yml` deploys to `production`.

## 2. Environment Topology & Isolation

Railway runs **`production` only** to minimize cloud cost, while **`staging`** runs as an isolated Docker Compose stack on a Raspberry Pi (or local desktop):

| Service | Role | Networking / Config |
|---|---|---|
| `Odometrix` | Rust + Axum API (`apps/api/Dockerfile.railway`) serving bundled web/docs | Root directory `/`, watch paths `apps/api/**`, `apps/web/**`, `packages/**`, `railway.toml`, `package.json`, `pnpm-lock.yaml`, `pnpm-workspace.yaml`; healthcheck `/health` (120s timeout) |
| `Postgres` | Isolated PostgreSQL 18 instance + dedicated volume | Private networking via `${{Postgres.DATABASE_URL}}` |
| `Redis` | Isolated Redis 8.2 instance + dedicated volume (required on API startup) | Private networking via `${{Redis.REDIS_URL}}` |

Environment variables on `Odometrix`:

- `DATABASE_URL=${{Postgres.DATABASE_URL}}`
- `REDIS_URL=${{Redis.REDIS_URL}}`
- `ALLOWED_ORIGINS=https://${{RAILWAY_PUBLIC_DOMAIN}}`
- `ODOMETRIX_ENV=production` (on Railway) or `staging` (on Raspberry Pi staging)
- `TZ=America/Los_Angeles`

### Client Environment Binding

- **Android (`apps/android`)**: Uses the `environment` Gradle product flavor dimension (`staging` and `production`) in `apps/android/app/build.gradle.kts`.
  - `staging` (`app.odometrix.android.staging`, app name **Odometrix Staging**) defaults to `https://pi5.tailfb40bd.ts.net:8443` (with a staging-only backend endpoint switcher on Login and Settings → Account) and can be installed side-by-side with production.
  - `production` (`app.odometrix.android`, app name **Odometrix**) defaults to `https://odometrix-production.up.railway.app`.
  - On startup, `OdometrixSessionRepository` reconciles the built-in `odometrix-default` profile to the build's flavor URL and clears stale tokens if the default server URL changed.
- **Admin Console (`apps/admin-web`)**: Served from `/admin/` by the Railway API container. On non-localhost origins, it binds directly to `window.location.origin` (ignoring stale `localStorage` overrides) and displays a `STAGING` / `PRODUCTION` badge in the login card and sidebar. On `localhost`/`127.0.0.1`, it defaults to `https://odometrix-staging.up.railway.app`.

## 3. Running Migrations & Maintenance Binaries Safely

`apps/api` automatically applies pending SQL migrations from `apps/api/migrations/` on startup via `db::migrations::run_current_migrations`.

When running manual migrations or one-off maintenance binaries (`rebaseline_db`, `odometrix-restore-agent`), **always** pass `--environment` explicitly and verify `railway status` before running:

```bash
# 1. Verify target environment context
railway status

# 2. Apply pending SQL migrations against staging
railway run --environment staging -- cargo sqlx migrate run --source apps/api/migrations

# 3. Inspect migration status against staging
railway run --environment staging -- cargo sqlx migrate info --source apps/api/migrations

# 4. Run a maintenance binary against staging first, then production
railway run --environment staging -- cargo run --manifest-path apps/api/Cargo.toml --bin rebaseline_db
railway run --environment production -- cargo run --manifest-path apps/api/Cargo.toml --bin rebaseline_db
```

> **Note:** Railway's private `*.railway.internal` hostnames are only resolvable inside Railway's network. When running `sqlx` or maintenance binaries locally via `railway run`, ensure you either run inside a Railway shell/SSH session (`railway ssh --environment <env>`) or target an explicit database URL if TCP proxy access is temporarily enabled.

## 4. Rollback Steps in Railway

If a `production` rollout degrades or fails health checks:

1. **Application Rollback (Zero-rebuild)**:
   - Open Railway **Odometrix -> `production` -> `Odometrix` -> Deployments**.
   - Locate the previous `[SUCCESS]` deployment and click **Redeploy** (reuses the already-built container image without rebuilding).
   - Or re-run `.github/workflows/promote-production.yml` via `workflow_dispatch` with the previous known-good commit SHA in `git_ref`.
2. **Verify Recovery**:
   - Confirm `GET https://odometrix-production.up.railway.app/health` returns `200 OK`.
   - Inspect runtime logs in Railway for any startup or database errors.
3. **Database Compatibility**:
   - Keep SQL migrations in `apps/api/migrations/` backward-compatible (expand-and-contract) so an older API binary can still run cleanly if rolled back after a migration has been applied.

## 5. Production Safeguards Audit

Current state observed on `production` (`Postgres` `ce8af509-4e1f-497a-b1ff-cbf434e90a69`, `Redis` `e1e38405-330d-4927-8723-bdbc8333855f`):

- **Point-in-Time Recovery (PITR)**: Not enabled on `Postgres`. Enable PITR in Railway for continuous WAL recovery before onboarding external users.
- **Volume Backup Schedule**: No automated backup schedule configured on `postgres-volume` (500 MB, 22% used). Add a daily/weekly Railway volume backup schedule.
- **High Availability & Pooling**: `Postgres` is a standalone single-replica instance without PgBouncer. Consider HA + PgBouncer if connection counts or uptime SLAs grow.
- **Query Diagnostics**: `pg_stat_statements` is not installed on `Postgres`.
- **Unattached Volume**: An unused 500 MB volume (`redis-volume-sFbF`) exists in `production` and can be reviewed/cleaned up once confirmed unneeded.
