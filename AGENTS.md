# Odometrix Agent Guide

This is the primary bootstrap for Codex and other repo-aware agents working in Odometrix.

## What Odometrix Is

Odometrix is a self-hosted multi-vehicle telemetry platform with two front ends and one Rust backend:

- `apps/api`: Rust + Axum API, ingestion, auth, PostgreSQL/TimescaleDB access, operational routes
- `apps/android`: Native Kotlin + Jetpack Compose (Material 3 Expressive) Android app for end users
- `apps/admin-web`: Rust + Leptos WebAssembly Admin Console for operators and administrators
- `apps/docs`: Docusaurus documentation site built directly from `docs/`

## Canonical Document Hierarchy

Use these entrypoints in this order:

1. `AGENTS.md`
   Codex-first operating rules, repo map, workflow expectations, and doc-update triggers.
2. `CLAUDE.md`
   Companion guide for Claude-specific workflow and command detail. If guidance overlaps, prefer this file for repo policy and `CLAUDE.md` for tool-oriented execution detail.
3. `README.md`
   Human-facing project overview and quick start.
4. `docs/index.md`
   Routing hub for deeper documentation by audience and subsystem.

## Mandatory Working Rules

### Shared seams first

- Preserve shared behavior by changing the shared seam before patching route-local or screen-local code.
- In `apps/admin-web`, keep pages thin under `src/pages/`, route HTTP calls through `src/api/`, and reuse shared components in `src/components/`.
- In `apps/android`, keep feature screens aligned with shared state, theme tokens, and repository seams.
- In `apps/api`, keep route handlers thin and place business logic in `src/services/` and database queries in `src/db/`.

### Visual consistency is not optional

- `docs/branding.md` is the canonical visual system reference.
- Reuse existing primitives and design tokens before inventing local UI chrome.
- Do not add raw scattered colors. Use design tokens / CSS variables only.
- If a UI change alters a reusable pattern, update `docs/branding.md` in the same change.
- New or changed UI surfaces must be mobile-friendly by default and validated at small-screen breakpoints in the same change.

### Backend and API discipline

- New routes, config knobs, env vars, migrations, or auth flows must update the relevant docs in the same PR unless a tracked doc-debt follow-up is explicitly created.
- Keep docs aligned with actual runtime behavior; do not document intended behavior as if it is already shipped.
- Prefer compile-time-checked and typed seams over ad hoc shape widening.

### Testing expectations

- **Mandatory local compile & test before `git push`:** Never push code to a remote branch without first compiling and running tests locally for every modified subsystem:
  - **Backend (`apps/api`):** Run `SQLX_OFFLINE=true cargo fmt --all --check`, `SQLX_OFFLINE=true cargo clippy --all-targets --all-features -- -D warnings`, and `SQLX_OFFLINE=true cargo test --lib`.
  - **Admin Console (`apps/admin-web`):** Run `cargo fmt --all --check`, `cargo check --target wasm32-unknown-unknown`, `cargo clippy --target wasm32-unknown-unknown -- -D warnings`, and `trunk build --release`.
  - **Android (`apps/android`):** Run `./gradlew testStagingDebugUnitTest testProductionDebugUnitTest assembleStagingDebug assembleProductionDebug` locally.
  - **Docs (`apps/docs` & `docs/`):** Run `pnpm docs:check` and `pnpm docs:build`.
- Open pull requests with `pnpm pr:create -- <gh pr create args>`, not `gh pr create` directly. It runs `pnpm verify:ci` first, the local CI-parity gate that includes the database-backed API tests against an isolated `odometrix-ci-local` database, and only opens the PR when that passes.
- Install the repository hooks once per clone with `pnpm hooks:install`. Commits run the fast hygiene gate; a push whose branch changes `apps/api` also runs Rust format, SQLx metadata, Clippy, and the database-backed API tests. `SKIP_LOCAL_CI=1` is an emergency bypass only.

## Documentation System

Repo docs are canonical. The [Odometrix documentation site](https://odometrix.app/) is built directly from `docs/` and published to GitHub Pages after relevant changes reach `main`.

### Doc ownership

- `README.md`: overview, quick start, links out
- `AGENTS.md`: agent operating model and repo workflow
- `CLAUDE.md`: companion execution guide, commands, conventions
- `docs/index.md`: routing hub into deeper docs
- `docs/branding.md`: canonical visual language and UI rules
- `docs/architecture/*`: stable architecture and data-flow guidance
- `docs/runbooks/*`: operational playbooks and recurring maintenance
- `docs/guides/*`: curated user-facing and operator-facing material

### When docs must be updated

Update docs in the same change when you modify:

- shared UI patterns, Admin Console workflows, or Android UX
- routes, endpoints, auth flows, config, env vars, migrations, or publishing workflow
- troubleshooting steps, deployment behavior, backup behavior, or operational expectations

### Publishing model

- Author all documentation in `docs/`; keep user and operator guides in `docs/guides/`.
- Run `pnpm docs:check` and `pnpm docs:build` before merging documentation-site changes.
- Relevant commits to `main` are built and published automatically to GitHub Pages.

## Useful Commands

```bash
pnpm run dev:stack
pnpm stop
pnpm admin:check
pnpm admin:build
pnpm docs:check
pnpm docs:build
pnpm verify:ci
pnpm hooks:install
pnpm pr:create -- --base dev --title "..." --body-file <file>
```
