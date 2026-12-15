# CLAUDE.md

This is the Claude companion guide for Odometrix. For repo policy and the canonical documentation workflow, start with [`AGENTS.md`](./AGENTS.md).

## Canonical Source Of Truth

- Repo operating rules, doc-update triggers, and workflow policy live in [`AGENTS.md`](./AGENTS.md).
- Human-facing repo onboarding lives in [`README.md`](./README.md).
- Deeper documentation routing lives in [`docs/index.md`](./docs/index.md).

Use this file for command references, architecture reminders, and Claude-oriented execution detail.

## Commands

### Full dev stack

```bash
pnpm run dev:stack
pnpm stop
```

`dev:stack` starts infrastructure services (TimescaleDB, Redis, Garage) via `compose/docker-compose.dev.yml`, builds/runs `odometrix-api` and `odometrix-restore-agent`, and launches the Admin Console dev server (`trunk serve` in `apps/admin-web`).

`pnpm stop` ends this checkout's dev servers (launcher, Trunk, API, restore agent) and leaves Docker services running.

The launcher compiles the host-run Rust targets with the checked-in SQLx query metadata. This allows a fresh database to build before the API applies its embedded migrations; refresh the metadata whenever a compile-time query changes.

### Workspace

```bash
pnpm admin:check
pnpm admin:build
pnpm admin:dev
pnpm test:api
pnpm test:scripts
pnpm docs:check
pnpm docs:build
pnpm docs:dev
pnpm logging:check
```

### Admin Console (`apps/admin-web`)

From `apps/admin-web/`:

```bash
cargo fmt --all --check
cargo check --target wasm32-unknown-unknown
cargo clippy --target wasm32-unknown-unknown -- -D warnings
trunk build --release --public-url /admin/
trunk serve
```

### Backend (`apps/api`)

From `apps/api/`:

```bash
cargo run
cargo test
cargo test -- --ignored
cargo clippy --all-targets --all-features -- -D warnings
cargo fmt --all --check
```

### Database

```bash
pnpm db:migrate
$env:ODOMETRIX_ALLOW_DATABASE_RESET='local-development'
pnpm db:reset -- --yes
pnpm db:rebaseline
pnpm db:drop-test-databases
```

## Architecture Reminders

### Monorepo layout

```text
apps/api/          Rust API, ingestion, auth, storage
apps/admin-web/    Rust + Leptos WebAssembly Admin Console
apps/android/      Native Android app (Kotlin, Jetpack Compose, Material 3 Expressive, Navigation 3)
apps/docs/         Docusaurus documentation site
docs/              Canonical markdown documentation
```

### Key Admin Console seams

- `apps/admin-web/src/main.rs` owns hash routing, auth guard, and the responsive shell.
- `apps/admin-web/src/api/` owns typed API clients and structured `ApiError` parsing.
- `apps/admin-web/src/components/` owns shared UI primitives (`ConfirmModal`, `ToastStack`, `CopyButton`).
- `apps/admin-web/src/pages/` owns each Admin Console tab.

### Key backend seams

- `apps/api/src/routes` owns the HTTP surface.
- `apps/api/src/ingestion` owns vehicle provider connectivity and telemetry flow.
- `apps/api/src/services` owns shared backend business logic.
- `apps/api/migrations` owns schema evolution.

## References

- Primary agent guide: [`AGENTS.md`](./AGENTS.md)
- Published documentation site: [odometrix.app](https://odometrix.app/)
- Docs hub: [`docs/index.md`](./docs/index.md)
- Visual system: [`docs/branding.md`](./docs/branding.md)
- Architecture: [`docs/architecture/overview.md`](./docs/architecture/overview.md)
- Backend data flow: [`docs/architecture/backend-data-flow.md`](./docs/architecture/backend-data-flow.md)
