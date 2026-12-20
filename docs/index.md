---
title: Documentation overview
description: Choose the Odometrix documentation path for installing, using, operating, or developing the project.
slug: /
sidebar_label: Overview
pagination_prev: null
pagination_next: guides/features
---

# Odometrix documentation

Odometrix's repository documentation is the source of truth for the application, its operation, and its implementation. This site is built directly from `docs/` whenever a relevant change reaches `main`.

## Choose your path

| If you want to... | Start here |
|---|---|
| Understand the project, privacy model, security posture, or roadmap | **Overview** — continue through this section |
| Prepare, install, connect, and verify a new installation | [Getting Started](./guides/README.md) |
| Use the Android app, Admin Console, or control optional external services | [Using Odometrix](./using-odometrix.md) |
| Update, secure, back up, recover, or troubleshoot an installation | [Operations](./operations.md) |
| Understand architecture or contribute code and documentation | [Development](./development.md) |
| Look up APIs, metrics, or dashboard data contracts | [Reference](./reference.md) |

## Common tasks

| Need | Start here |
|---|---|
| Deploy Odometrix to Railway & use the Admin Console | [Railway & Admin Console](./guides/railway-deployment.md) |
| Operate users, fleet, backups, and security in `/admin/` | [Admin Console](./guides/admin-console.md) |
| Use the native Android app | [Android App](./guides/android-app.md) |
| See what Odometrix currently supports | [Features](./guides/features.md) |
| Understand privacy and external requests | [Privacy](./privacy.md) |
| Review deployment security | [Security](./security.md) |
| Update or recover an installation | [Operations](./operations.md) |
| Understand the repository structure | [Architecture overview](./architecture/overview.md) |
| Choose a log level, add logging, or turn log detail up | [Logging conventions](./architecture/logging.md) |
| Extend app themes or color authoring | [Theme architecture](./architecture/theming.md) |
| Look up APIs, metrics, or dashboard data | [Reference](./reference.md) |

## Canonical entry points

- `README.md` introduces the project and provides the shortest installation summary.
- `AGENTS.md` defines repository policy for Codex and other repo-aware agents.
- `CLAUDE.md` provides companion command and execution guidance.
- `docs/branding.md` defines the shared visual system.
- This documentation site renders the complete `docs/` tree for easy navigation and review.

If behavior, structure, operations, or shared visual language changes, update its canonical document in the same pull request or create explicit tracked documentation debt.
