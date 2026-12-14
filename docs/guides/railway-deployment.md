---
title: Deploy to Railway and use the Admin Dashboard
description: Run Odometrix on Railway with plain PostgreSQL 18, manage SaaS auth via the Leptos Admin Dashboard, and import self-hosted Riviamigo data.
sidebar_label: Railway & Admin Console
---

# Deploying Odometrix to Railway & Using the Admin Dashboard

> For the `PR -> main -> staging -> production` GitHub Actions promotion workflow, migrations, and rollback procedures, see the [Railway Deployment Pipeline & Rollback Runbook](../deployment.md).

Odometrix runs natively on **Railway** using plain **PostgreSQL 18** (no TimescaleDB extension required) and **Redis**, paired with:

- **End-user mobile clients:** Native **Android** app (and upcoming **iOS** app) supporting Email + Password authentication.
- **Admin-only web console (`apps/admin-web`):** A responsive Rust + Leptos WebAssembly dashboard designed for both desktop and phone browsers.

## 1. Railway Services & Environment Variables

1. Create a Railway project from `rhythm1705/Odometrix` (it automatically uses `railway.toml` and `apps/api/Dockerfile.railway`).
2. Add **PostgreSQL** (`+ Create -> Database -> Add PostgreSQL`) and **Redis** (`+ Create -> Database -> Add Redis`).
3. Generate a public domain on the Odometrix service (**Settings -> Networking -> Public Networking -> Generate Domain**, target port `3001`).
4. Set these variables on the Odometrix service:

```env
DATABASE_URL=${{Postgres.DATABASE_URL}}
REDIS_URL=${{Redis.REDIS_URL}}
ALLOWED_ORIGINS=https://${{RAILWAY_PUBLIC_DOMAIN}}
TZ=America/Los_Angeles
```

Optional SMTP variables for SaaS email verification and password reset:

```env
SMTP_HOST=smtp.example.com
SMTP_PORT=587
SMTP_USERNAME=apikey-or-user
SMTP_PASSWORD=secret
SMTP_FROM=Odometrix <noreply@odometrix.app>
```

## 2. First-Time Admin Setup

When deploying to a fresh PostgreSQL database:

1. Temporarily set `ODOMETRIX_SETUP_TOKEN` (32+ random characters) in Railway Variables.
2. Create the initial `super_user` account via `POST /v1/auth/register` with `setup_token`.
3. Open the **Odometrix Admin Dashboard** and sign in with that `super_user` account (regular `user` accounts are rejected).
4. Remove `ODOMETRIX_SETUP_TOKEN` once setup is complete.

## 3. Admin Dashboard Capabilities

- **Overview:** Total/active users, vehicles by provider (`rivian`, `tesla`, `volvo`, `ble_obd2`, `ble_ebike`), signup status, and recent security events.
- **Users & Quotas:** Search accounts, inspect vehicle usage vs. `max_vehicles` quota, and enable/disable users.
- **Auth & Signup:** Toggle open mobile email sign-up (`saas_open_signup`), email verification requirement, and check SMTP status.
- **Riviamigo Import:** Import a self-hosted Raspberry Pi Riviamigo export into a single SaaS user account without affecting other tenants.

## 4. Importing Self-Hosted Riviamigo Data

On your Raspberry Pi 5 (with `compose-riviamigo-1` stopped so it does not double-poll):

```bash
./scripts/export-riviamigo-user-bundle.sh \
  --container compose-timescaledb-1 \
  --user riviamigo \
  --db riviamigo \
  --out riviamigo-bundle.json
```

Then open the **Riviamigo Import** tab in the Admin Dashboard, choose the target SaaS user, paste the generated JSON bundle, and run the import. All vehicle, trip, charge session, and telemetry IDs are remapped cleanly into that user's account.

## 5. Full TimescaleDB-to-PostgreSQL Migration

If you are migrating an entire self-hosted TimescaleDB instance (all users, vehicles, trips, charge sessions, dashboards, and `timeseries.telemetry`) into a fresh Railway plain-PostgreSQL database rather than importing a single-user bundle:

1. Deploy the Odometrix API once against the target Railway PostgreSQL database so migrations create the `odometrix` and `timeseries` schemas, then pause/stop the target API during the copy.
2. Stop the source self-hosted API container so no new telemetry or sessions are written while exporting.
3. Run `scripts/migrate-timescaledb-to-postgres.sh`:

```bash
./scripts/migrate-timescaledb-to-postgres.sh \
  --source-container compose-timescaledb-1 \
  --source-user riviamigo \
  --source-db riviamigo \
  --target-url "$RAILWAY_DATABASE_URL"
```

The script copies matching base tables in binary format, resets `odometrix` sequences, and prints source vs. target row-count comparisons.
