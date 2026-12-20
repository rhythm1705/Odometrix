# Release Images

This runbook describes Odometrix's container images and local/CI verification workflows.

## Active container images

- **Unified self-hosted app image (`compose/Dockerfile`):** Packages the Rust API (`riviamigo-api` and `riviamigo-restore-agent`), built web frontend, nginx reverse proxy, and backup/restore tooling on `postgres:18.7-trixie`. `compose/docker-compose.yml` defaults to `${ODOMETRIX_IMAGE:-${ODOMETRIX_IMAGE_REGISTRY:-ghcr.io/rhythm1705}/odometrix:${IMAGE_TAG:-latest}}`.
- **Railway / Staging API image (`apps/api/Dockerfile.railway`):** Configured by `railway.toml` for deploying the API against managed Railway PostgreSQL 18 and Redis without TimescaleDB. Supports both `linux/amd64` (Railway `production`) and `linux/arm64` (Raspberry Pi `staging`).

`.github/workflows/build-staging-image.yml` builds and publishes the `linux/arm64` staging image to `ghcr.io/rhythm1705/odometrix-staging:latest` (and `:sha-<sha>`) on pushes to `main` and manual `workflow_dispatch`. On the Raspberry Pi staging stack, update with `docker compose -f docker-compose.staging.yml --env-file .env.staging pull && docker compose -f docker-compose.staging.yml --env-file .env.staging up -d`. Self-hosters who want to build the unified TimescaleDB image from source on `linux/amd64` or `linux/arm64` can use `compose/docker-compose.build.yml` (`compose/Dockerfile`).

## Local and CI image verification

- **Local single-platform build check:** Run `pnpm verify:image` (`node ./scripts/verify-release-image.mjs --platforms linux/amd64`). It builds `compose/Dockerfile` locally without pushing and enforces a 45-minute timeout.
- **Multi-platform build check:** Run `pnpm verify:release-image -- --all-platforms` to build both `linux/amd64` and `linux/arm64` locally. Add `--no-cache` when diagnosing a cold build.
- **Fresh-install Compose verification (`.github/workflows/fresh-install.yml`):** Manually dispatched workflow that validates Compose contracts and runs `pnpm verify:fresh-install` with `--source-build` (`compose/docker-compose.build.yml`).
- **Runtime contract (`.github/workflows/runtime.yml`):** Scheduled/manual workflow that checks migration integrity (`node tools/migration-integrity.mjs`), runs migrations on a fresh PostgreSQL 18 database, runs `node scripts/verify-populated-upgrade.mjs`, probes `GET /health`, validates Compose config, and inspects the `ghcr.io/rhythm1705/odometrix:candidate-<sha>-amd64` manifest.
- **Image security scan (`.github/workflows/security.yml`):** Scheduled/manual workflow that builds `compose/Dockerfile` and runs a blocking Trivy scan for fixable `HIGH` and `CRITICAL` vulnerabilities.

## Source and Compose overlays

- Standard Compose deployments use `compose/docker-compose.yml`.
- Source builds use the `compose/docker-compose.build.yml` overlay alongside `compose/docker-compose.yml`.
- Production deployments should pin a specific `IMAGE_TAG` or digest-qualified `ODOMETRIX_IMAGE` rather than relying on a moving `:latest` tag.

## Charge identity upgrade acceptance

The release candidate must preserve the unified app-container topology. The
charge identity migration is an expand step: the app must become healthy
without waiting for a full-table rewrite, and the resumable backfill then runs
in-process in the background. Validate this with a disposable database
containing synthetic charge payloads, checking that the health probe succeeds
first, the worker makes progress, retries remain safe, and the final identity
state is complete and idempotent. Never use real telemetry in the fixture.

The runtime workflow constructs this populated pre-upgrade ledger with the
CI-only `verify:populated-upgrade` harness (`scripts/verify-populated-upgrade.mjs`).
The harness requires an explicit loopback `UPGRADE_DATABASE_URL` whose database
name starts with `riviamigo_upgrade`; it never falls back to `DATABASE_URL`.
This database is dropped and recreated, so it must remain disposable.
