# Architecture Overview

## Audience

Engineering contributors making structural changes across the monorepo.

## Source Of Truth

This document is canonical for the repo-level architecture map. Update it when ownership, app boundaries, or major seams change.

## Repo Shape

```text
apps/
  api/          Rust API, ingestion, auth, database access, operational routes
  admin-web/    Rust + Leptos WebAssembly Admin Console (served at /admin/)
  android/      Native Kotlin + Jetpack Compose (Material 3 Expressive) Android app
  docs/         Docusaurus site built directly from the canonical docs tree
compose/        production image, Compose topology, nginx, and development infrastructure
docs/           canonical documentation published through Docusaurus
scripts/        dev/build/docs utilities
```

## Structural Seams

- `apps/api` owns runtime truth, persistence, ingestion, and HTTP contracts.
- `apps/android` is the native mobile client for vehicle owners and end users.
- `apps/admin-web` is the operator and administrator console compiled to WebAssembly via Trunk and served at `/admin/`.
- `compose/Dockerfile` owns the unified production image containing the API, built Admin Console (`/app/admin-dist`), nginx, backup tools, and the local restore supervisor. Extended Parallax acquisition runs as an integrated, isolated Tokio subsystem inside each vehicle worker; there is no second image or container. During an in-app restore nginx and the supervisor remain available while the API/ingestion process is replaced; development keeps infrastructure in `compose/docker-compose.dev.yml` while `scripts/dev.mjs` runs the API, restore supervisor, and `trunk serve` as managed host processes.
- The container `TZ` setting is limited to runtime/container behavior. Odometrix stores a separate global IANA application timezone in `system_config`; it drives user-facing date formatting, local-day grouping, and backup scheduling.
- Runtime logs use the common `[riviamigo][LEVEL]` key-value prefix, with levels and fields defined in [Logging conventions](./logging.md). Docker supplies the outer timestamp; nginx emits only failed edge requests so successful health, static, and proxied traffic is not duplicated.

## Change Triggers

Update this doc when:

- a new app is added
- a responsibility moves between apps
- a shared seam changes ownership
- a new canonical contributor entrypoint is introduced

## Adjacent Docs

- [`backend-data-flow.md`](./backend-data-flow.md)
- [`../guides/admin-console.md`](../guides/admin-console.md)
- [`../branding.md`](../branding.md)
- [`../contributing.md`](../contributing.md)
