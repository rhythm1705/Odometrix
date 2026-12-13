---
title: Android App
description: Connect and use the native Riviamigo Android app with your self-hosted Riviamigo server.
sidebar_label: Android App
---

# Native Android App

Riviamigo includes a native Android frontend under `apps/android` built with Jetpack Compose, **Material 3 Expressive**, and Jetpack Navigation 3. It targets feature parity with the web application while adapting naturally to phones, foldables, and tablets.

## Connecting to Your Server

1. Open Riviamigo on Android and enter the origin URL of your self-hosted server (for example, `https://riviamigo.example.com` or `https://pi5.local`).
2. Riviamigo verifies `/health`, `/v1/auth/setup`, and `/v1/auth/config` before moving to sign-in.
3. **Private / Local CA TLS (Caddy, Step-CA, mkcert):** Riviamigo Android automatically trusts user-installed CA certificates via `network_security_config.xml`. You can also paste a private Root CA PEM or pin a SHA-256 certificate fingerprint directly in **Private / Caddy Local CA Options** on the server setup screen.

## Authentication

- **Password login & first-owner setup:** Works out of the box with both unmodified Riviamigo servers (via Android Keystore Tink-encrypted refresh-cookie rotation) and updated servers supporting opt-in `X-Riviamigo-Auth-Mode: native-token`.
- **OIDC / SSO:** Uses Chrome Custom Tabs with PKCE (`S256`) and a short-lived one-time code exchange (`POST /v1/auth/oidc/exchange`) returning to `riviamigo://auth/oidc-callback`.
- **Account invitations:** Open `/activate#<token>` links or paste an invitation token to activate a new account.

## Theming & Material 3 Expressive

- Account-backed themes (**Classic**, **RAD**, and published **Theme Studio** revisions) sync automatically through `/v2/auth/preferences/theme` and map onto Material 3 Expressive color schemes, shapes, and motion.
- Android also exposes an optional device-local **Material You Dynamic Color** toggle in **Settings → Appearance** (Android 12+) while keeping semantic status and chart series colors accessible.

## Offline Read-Only Mode

Recent telemetry snapshots, vehicle status, trips, charging sessions, and dashboards are cached locally in Room per signed-in user for up to **24 hours**. When your server is unreachable, Riviamigo enters offline read-only mode with a top status banner and automatically reconnects using exponential backoff (`5s` to `60s`) or when you tap **Retry now**.
