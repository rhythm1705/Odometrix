---
title: Admin Console
---

# Admin Console

The **Odometrix Admin Console** (`apps/admin-web`) is a Rust + Leptos WebAssembly web application served at `/admin/` (with `/` redirecting to `/admin/`). It is restricted to users with the `admin` or `super_user` role and provides full operational control over your Odometrix installation.

## Signing In

1. Open `https://<your-odometrix-host>/admin/` (or `http://127.0.0.1:8081` during local development).
2. Confirm the **Backend API URL** and environment badge (`STAGING`, `PRODUCTION`, or `CUSTOM / LOCAL`).
3. Sign in with an administrator email and password. If your session expires (`HTTP 401`), the console clears the token and returns you to the login screen.

## Console Sections

All sections support URL hash routing (for example `#overview`, `#fleet`, `#users`, `#backups`, `#security`) and work on both desktop and mobile viewports.

### Overview
- Live API health (`/health`) and running backend version (`/v1/app/version`).
- User, vehicle, and mobile open-signup counters, plus provider breakdown.
- Security posture summary, 24-hour Rivian stewardship totals, recent audit events, and an optional auto-refresh selector (`Off`, `15s`, `30s`).

### Fleet & Ingestion
- Installation-wide vehicle inventory showing owner, provider (`RIVIAN`, `TESLA`, `VOLVO`), collection status, collector `worker_health`, and last-seen timestamps.
- Per-vehicle actions: **Pause / Resume** telemetry collection, trigger **Backfill**, and inspect or run per-vehicle **Maintenance Jobs**.
- 24-hour per-vehicle Rivian stewardship counters (WebSocket messages, reconnects, persisted vs. suppressed writes, collector lock skips).

### Users & Quotas
- Search users by email and open the **Manage** drawer to edit `role` (`user`, `admin`, `super_user`), `plan_tier` (`free`, `pro`, `fleet`, `self_hosted`), `max_vehicles` (1–1000), and account disabled state.
- Grant, update, or remove per-vehicle memberships (`viewer`, `manager`, `owner`) and revoke pending vehicle invites.
- Create **Account Invitations** with optional attached vehicles, expiry window, and allowed authentication methods, with one-click token copying.
- Destructive actions (deleting users, revoking invitations) are protected by confirmation modals.

### Backups & Disaster Recovery
- View runtime readiness (`pg_dump` availability, Restore Agent status, next scheduled backup).
- Configure scheduled backups and S3-compatible storage targets, test the S3 connection, or run an immediate backup.
- Browse backup artifacts, download `.rma.tar.gz` packages directly, delete uploaded artifacts, and run a guided **Restore Preflight** before executing a restore.

### Security & Keys
- Review cryptographic key isolation (`database_key_shared_fate` warning vs. external key) and audit retention window.
- Search and paginate the **Security Audit Log Explorer** by event type or target detail, and export results as CSV.
- Create, copy, rotate, and revoke read-only **Vehicle API Keys**, and browse the **Admin API Catalog**.

### Auth & Signup
- Toggle open mobile email sign-up and email verification requirements, with SMTP configuration status.
- Configure OIDC / Single Sign-On (issuer URL, public base URL, client ID/secret, button label, auto-signup, auto-link) and run **Test OIDC Discovery**.

### System & Ops
- Set the installation timezone and update-check schedule.
- Inspect, test, purge caches, disable optional services, and **Configure** editable **External Connections** (mode, custom URLs, weather precision, private-network CIDR allowlists).
- Trigger and monitor site-wide maintenance jobs.

### Riviamigo Import
- Select a target user and upload a `.json` bundle (or paste JSON) exported via `scripts/export-riviamigo-user-bundle.sh`, then track import job results.

### Demo Fleet
- When `OEM_DEV_API_BASE_URL` is configured, provision a demo client user with 7 simulated vehicles (Rivian, Tesla, Volvo) and control live scenarios, SoC, closures, TPMS, and fault injection for Android testing.
