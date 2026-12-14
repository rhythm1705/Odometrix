---
title: Connecting Tesla, Volvo & Demo Vehicles
description: Connect real Tesla or Volvo vehicles, Volvo's Developer Portal Demo Car, or the local multi-manufacturer OEM Dev API emulator.
---

# Connecting Tesla, Volvo & Demo Vehicles

Odometrix supports cloud telemetry connections for **Rivian**, **Tesla** (Fleet API + Fleet Telemetry WebSocket), and **Volvo** (Connected Vehicle API v2).

## Volvo Developer Portal Demo Car (Free Official Sandbox)

Volvo provides a free virtual **Demo Car** through the Volvo Cars Developer Portal so you can test against real Volvo cloud responses without owning a Volvo:

1. Sign in at [developer.volvocars.com](https://developer.volvocars.com/) and create an application to obtain your `vcc-api-key`.
2. Open **Test Access Tokens** in the Volvo portal and generate a temporary bearer token for the Demo Car.
3. In Odometrix, open **Add a Vehicle** (`/connect`) and select the **Volvo** tab.
4. Enable **Volvo Developer Portal Demo Car** (no refresh token required), paste your `vcc-api-key` and temporary bearer token, and click **Find Volvo Vehicles**.
5. Select the discovered vehicle to save it and start polling. Use **Sync now** in **Settings → Vehicles** at any time to fetch an immediate snapshot.

## Production Tesla & Volvo Accounts

- **Tesla**: Provide your Fleet API regional base URL (`NA`, `EU`, or `CN`), OAuth access/refresh tokens (or configure `TESLA_OAUTH_CLIENT_ID`, `TESLA_OAUTH_CLIENT_SECRET`, and `TESLA_OAUTH_REDIRECT_URI` for OAuth sign-in), and optionally your Fleet Telemetry WebSocket URL (`wss://...`) for live push streaming.
- **Volvo**: Provide your `vcc-api-key` and OAuth2 access/refresh tokens (or configure `VOLVO_OAUTH_CLIENT_ID`, `VOLVO_OAUTH_CLIENT_SECRET`, `VOLVO_VCC_API_KEY`, and `VOLVO_OAUTH_REDIRECT_URI`).

## Local OEM Dev API Emulator (Rivian R1S/R1T/R2, Tesla & Volvo)

For offline end-to-end development and testing across **Web** and **Android**, Odometrix includes a local emulator (`odometrix-oem-dev-api`) with 7 pre-seeded vehicles:

- **Rivian**: 2025 R1S Tri-Max, 2025 R1T Dual-Max, 2026 R2 Dual-Motor
- **Tesla**: 2025 Model Y Long Range, 2026 Model 3 Performance (active DC fast charging)
- **Volvo**: 2025 EX40 Recharge (BEV), 2025 XC60 Recharge T8 (PHEV)

### Start the stack with the emulator

```bash
pnpm run dev:stack -- --with-oem-api
```

This starts `odometrix-oem-dev-api` on `http://127.0.0.1:3010` and sets `OEM_DEV_API_BASE_URL` on the development API server. (Production servers always ignore `OEM_DEV_API_BASE_URL` and `OEM_DEV_API_AUTOSTART`, and reject non-allowlisted HTTP/local endpoints. In non-production `staging` environments, you can also set `OEM_DEV_API_AUTOSTART=true` with `OEM_DEV_API_BASE_URL=http://127.0.0.1:3010` to embed the emulator inside `odometrix-api`.)

### Provision the Android & Web Demo Client User

1. Open **Odometrix Admin** (`apps/admin-web`) and select the **Demo Fleet** tab.
2. Click **Provision / Sync Demo Fleet (7 Vehicles)** (default email `demo-fleet@odometrix.local`, password `DemoFleet123!`).
3. Sign into the **Android app** or **Web app** with those credentials to browse and switch between all 7 Rivian, Tesla, and Volvo vehicles.
4. Use the **Demo Fleet** tab in Admin Web to trigger **Drive Loop**, **Charge AC**, **Charge DC**, **Refuel** (PHEV), **Sleep**, toggle **Lock/Frunk/Liftgate/Tailgate**, adjust **SoC %**, or inject **429 Rate Limit** / **Expire Token** / **Revoke Token** faults.
