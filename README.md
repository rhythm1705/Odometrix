# Odometrix

**Multi-vehicle, self-hosted telemetry for cars, motorcycles, and e-bikes across EV, ICE, hybrid, and PHEV powertrains.**

Odometrix is a self-hosted telemetry, trip, energy-session, and custom dashboard platform built to run on hardware you control. There is no hosted account, subscription, or third-party product analytics service in the middle. Your vehicle history lives in your own PostgreSQL / TimescaleDB database, your backups go where you choose, and you decide who can access the installation.

## Supported Vehicles & Ingestion Modes

- **Cloud vehicle providers:** pluggable `CloudProvider` adapters for **Rivian**, **Tesla Fleet Telemetry** (streaming-first to minimize REST polling costs), and **Volvo Connected Vehicle v2** (OAuth2 + `vcc-api-key`).
- **Client-push telemetry (`POST /api/v1/vehicles/{vehicle_id}/telemetry/batch`):** gzip-compressed canonical `TelemetryFrame` batch ingestion from mobile clients connected to **BLE OBD-II** dongles (including Euro-5 6-pin motorcycle adapters) and **BLE e-bike** controllers.
- **Capability-aware UI & API:** per-vehicle capability matrices (`has_hv_battery`, `has_fuel_tank`, `has_charging`, `has_phantom_drain`, `has_tpms`, `has_closures`, `supports_live_stream`) adapt dashboards, charging/refuel sessions, and `/api/v1/openapi.json` + read-only `/api/v1/mcp` tools to each powertrain.

## What Odometrix does

- **Vehicle overview:** Track energy state (SoC % or fuel %), estimated range, charging or refuel status, lock state, tire pressure, cabin details, and live navigation/route maps.
- **Battery, fuel, and health:** Monitor high-voltage battery SoC, fuel tank level, range, charging limits, phantom drain, and vehicle health signals.
- **Energy sessions:** Review both EV/PHEV charging sessions (`kWh`, `peak_kw`, `avg_kw`) and ICE/hybrid refueling logs (`gallons`/`liters`, cost, location).
- **Trips and efficiency:** Browse trip history, route context, odometer mileage, driving efficiency (mi/kWh or MPG), and longer-term trends.
- **Custom dashboards:** Use the built-in dashboards, edit installation-wide defaults, or make personal copies with the widgets and charts you care about.
- **Sharing & roles:** Invite other people to your installation with owner, manager, and viewer roles scoped per vehicle.
- **Desktop, Admin Console, and Mobile:** Native Android app (with future iOS support) for end users, paired with a responsive **Rust/Leptos WebAssembly Admin Dashboard** (`apps/admin-web`) that works on both desktop and phone browsers.

## Quick deploy (Railway)

Odometrix runs natively on **Railway** with managed **PostgreSQL 18** (no TimescaleDB required) and **Redis**, configured via [`railway.toml`](./railway.toml) and [`apps/api/Dockerfile.railway`](./apps/api/Dockerfile.railway). See the [Railway & Admin Console guide](./docs/guides/railway-deployment.md) for environment variables, first-owner setup, and migrating data from a self-hosted Raspberry Pi instance.

## Documentation

The [Odometrix documentation site](https://odometrix.app/) publishes the complete canonical `docs/` tree through six functional sections: Overview, Getting Started, User Guide, Operations, Development, and Reference.

- [Getting Started](https://odometrix.app/docs/getting-started/): install, verify, secure, and protect Odometrix.
- [Prerequisites](https://odometrix.app/docs/getting-started/prerequisites/): check the host, Docker, storage, browser, and network requirements.
- [Deployment and updates](https://odometrix.app/docs/operations/deployment-and-updates/): configure gateways, update the stack, inspect logs, and recover an installation.
- [Configuration](https://odometrix.app/docs/getting-started/configuration/): prepare production environment variables and secrets.
- [Backup and restore](https://odometrix.app/docs/operations/backup-and-restore/): create, download, verify, and restore complete recovery packages.
- [Development](https://odometrix.app/docs/development/): review architecture, implementation references, runbooks, and governance.

## Privacy

Odometrix does not include product analytics, tracking pixels, or metrics sent to any hosted service. Your dashboard data stays in the database and backups you operate. Read the [privacy details](./docs/privacy.md) before choosing where and how to host it.

## License

Odometrix is licensed under [GPL-3.0-only](./LICENSE). You can use, modify, and share it, and distributed derivative work must remain open source under the same license. See the [GNU GPL v3](https://www.gnu.org/licenses/gpl-3.0.html) for the plain-language details.

## Developing Odometrix

If you want to contribute or run the developer stack, [`CLAUDE.md`](./CLAUDE.md) is the concise developer setup and command guide. The [repository docs hub](./docs/index.md) routes you to the architecture, dashboard, API, security, and contributor references.
