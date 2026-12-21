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
