# Odometrix product context

Odometrix is a self-hosted telemetry platform with a native Android app (`apps/android`) for vehicle owners (EV, ICE, hybrid, PHEV, motorcycles, and e-bikes) and a Rust/Leptos WebAssembly Admin Console (`apps/admin-web`) for operators and administrators, backed by a Rust/Axum API (`apps/api`).

## Product priorities

- Dense operational information should remain calm, legible, and usable on desktop and mobile.
- Account-owned preferences follow the signed-in user across devices.
- Shared seams own behavior across API routes, Android screens, Admin Console pages, and brand surfaces.
- Accessibility includes keyboard operation, focus management, contrast, and usable mobile layouts.

## Theme system constraints

- Appearance mode and theme selection are independent account settings.
- Classic is the compatibility default; RAD is an optional built-in visual direction.
- Built-in and private custom themes share one registry, runtime, chart palette, and asset resolver.
- Custom themes may override validated colors and trusted brand paint slots only. They cannot inject CSS, fonts, layout, motion, scripts, URLs, or arbitrary assets.
- Settings → Appearance is the only theme-selection surface. Theme Studio is a nested authoring experience for private custom themes.
- Documentation-site branding remains static Classic.

## Visual authority

The incumbent tokenized interface, shared primitives, `docs/branding.md`, and approved brand geometry are authoritative. Theme additions extend this system rather than replacing its interaction patterns or information architecture.
