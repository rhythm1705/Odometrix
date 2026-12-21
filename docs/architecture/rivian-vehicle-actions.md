# Rivian Vehicle Actions & Phone Key Architecture

Odometrix supports remote vehicle actions modeled after `home-assistant-rivian`, with first-class **Rivian R2** Parallax transport support and model-aware capabilities.

## Two-Tier Action Model

| Tier | Auth Requirement | Examples |
| --- | --- | --- |
| `cloud` (Tier A) | Existing Rivian account login only | `refresh_state`, `precondition_now`, `send_location` |
| `signed` (Tier B) | Paired digital phone key (`enrollment_state = 'paired'`) | `lock`, `unlock`, `open_frunk`, `open_liftgate`, `open_charge_port`, `climate_on`, `start_charging`, `stop_charging`, etc. |

### Model Capabilities

- **R2:** `transport = "parallax"`. Omits remote windows (`vent_windows`, `close_windows`), powered tonneau, and side bins.
- **R1S:** Supports windows; omits tonneau and side bins.
- **R1T:** Supports windows, tonneau, and side bins.
- **Demo vehicles:** All actions are disabled.

## API Routes

All routes require authentication. Mutations require vehicle `owner` or `manager` role.

- `GET /v1/vehicles/{id}/actions` — returns `VehicleActionCapabilities` and per-action availability.
- `POST /v1/vehicles/{id}/actions` — validates params/capabilities, executes the action, records an audit row in `odometrix.vehicle_command_executions`, and returns `202 Accepted`.
- `GET /v1/vehicles/{id}/actions/history` — latest 25 executions.
- `GET /v1/vehicles/{id}/actions/{execution_id}` — status of a single execution.
- `GET /v1/vehicles/{id}/rivian/phone-key` — phone-key enrollment/pairing status (never exposes private key material).
- `POST /v1/vehicles/{id}/rivian/phone-key/enroll` — generates a P-256 keypair, calls Rivian `enrollPhone`, and stores `age`-encrypted private key material.
- `POST /v1/vehicles/{id}/rivian/phone-key/confirm-pairing` — records the vehicle public key and `age`-encrypted shared secret from one-time BLE pairing, transitioning state to `paired`.
- `DELETE /v1/vehicles/{id}/rivian/phone-key` — best-effort `disenrollPhone` and local key removal.

## Security Model

- Private P-256 keys and ECDH shared secrets are encrypted at rest using the server's `age` identity (`odometrix.vehicle_phone_keys.encrypted_key_material`).
- Every execution is logged in `odometrix.vehicle_command_executions` without logging secrets or tokens.
- Tier B actions fail validation until the phone key is `paired`.


## Phase 1 & Phase 2 EV Telemetry Extensions (Migration `0057`)

Migration `apps/api/migrations/0057_ev_telemetry_phase1_and_2.sql` adds:

- `timeseries.telemetry`: optional OTA progress/install columns (`ota_download_progress`, `ota_install_progress`, `ota_install_ready`, `ota_install_time`, `ota_install_duration`, `ota_install_type`), `pack_temp_min_c`, `pack_temp_max_c`, `camping_active`, `trailer_connected`, and `active_driver_name`.
- `timeseries.charge_slowdown_spans`: spans capturing slowdown/derate reasons during charging.
- `odometrix.ota_events`: lifecycle history for the 4-stage OTA tracker (`flagged → downloading → preparing → installing → complete`).
- `odometrix.trips`: `notes`, `place_override`, `trailer_active`, `wheel_tire_config`, `rms_speed_mph`, `downhill_net_gain_wh`, `headwind_mph`, `max_wind_gust_mph`, climate flags (`defrost_used`, `steering_wheel_heat_used`, `cabin_precon_used`), and `deleted_at` (soft delete).
- `odometrix.vehicles`: `free_ran_expires_at` and `wheel_tire_config`.
- `odometrix.charge_sessions`: `dispensed_kwh`, `delivered_kwh`, `cable_loss_pct`, `currency`, `cost_confirmed`, and `notes`.
- Expanded `odometrix.vehicle_state_periods` CHECK constraint for all 10 operational states (`drive`, `charging`, `camping`, `pet_mode`, `preconditioning`, `gear_guard`, `service_mode`, `updating`, `idle`, `sleep` plus legacy compatibility aliases `ready`, `offline`, `unknown`).

### New API Endpoints

- `GET /v1/battery/charge-level-history` — daily min/max/avg SoC buckets with 20–80% target band.
- `GET /v1/vehicles/{id}/records` — Personal Bests (longest trip, best efficiency, peak charge rate, largest energy charge, longest charge).
- `GET /v1/vehicles/{id}/ev-insights` — cold-weather reserve, `mode_ranges_km`, pack temp bounds, Free RAN status, and 4-stage OTA tracker state.
- `GET /v1/vehicles/{id}/daily-timeline` — unified 10-state timeline with aligned SoC curve (≤ 10 days) and daily/weekly/monthly stacked bars (> 10 days).
- `PATCH /v1/trips/{id}` & `DELETE /v1/trips/{id}` — trip metadata/notes editing and soft deletion.
- `GET /v1/vehicles/{vehicle_id}/trip-gaps` — unrecorded odometer gap detection (> 1.5 mi).
- `GET /v1/charging/{id}/diagnostics` — slowdown reason bands, dispensed vs. delivered cable loss breakdown, and DCFC missing-cost flag.
- `GET /v1/charging/currency-summary` — multi-currency grouped totals, unconfirmed DCFC count, and Free RAN status.
- `PATCH /v1/vehicles/{vehicle_id}/free-ran` — update Free RAN expiry timestamp.

> Note: Existing Parallax protobuf structs (`HvBatteryState`, `ChargingStatus`, `TireStates`) in `apps/api/src/parallax.rs` do not yet have verified wire tags for slowdown reason, pack temp min/max, or wheel/tire config. Those wire tags are intentionally left unmapped until confirmed from a live R2 frame capture.
