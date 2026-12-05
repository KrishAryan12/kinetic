# Kinetic: agent entry

Kinetic is a private Android health app (Kotlin, Compose, Hilt, Room + SQLCipher) that syncs a Fitbit band's data
from the Google Health API into an encrypted on-phone database and analyses it there. No backend.

This file only routes. Rules live in [CONTRIBUTING.md](CONTRIBUTING.md#ground-rules); read them before changing
anything. Each module folder has a `CONTEXT.md` contract: what it owns, what it may depend on, how it is tested.

## Where things live

| Folder | Gradle path | Job |
|---|---|---|
| [core/model](core/model/CONTEXT.md) | `:core-model` | Health data types and record shapes |
| [core/analytics](core/analytics/CONTEXT.md) | `:analytics` | Every calculation: pure Kotlin, deterministic, unit tested |
| [core/designsystem](core/designsystem/CONTEXT.md) | `:designsystem` | Noir tokens and shared Compose components |
| [data/health](data/health/CONTEXT.md) | `:data-health` | Google Health API client and the sync engine |
| [data/local](data/local/CONTEXT.md) | `:data-local` | Encrypted database, repositories, settings |
| [data/ble](data/ble/CONTEXT.md), [data/calendar](data/calendar/CONTEXT.md), [data/food](data/food/CONTEXT.md) | `:data-ble` … | One small source each |
| [feature/today](feature/today/CONTEXT.md), [log](feature/log/CONTEXT.md), [explore](feature/explore/CONTEXT.md), [system](feature/system/CONTEXT.md) | `:feature-*` | Screens and their view models |
| [app](app/CONTEXT.md) | `:app` | Shell: navigation, sync scheduling, services, widget |
| [docs](docs/README.md) | – | Formulas, decisions, design language, history |
| [docs/map](docs/map/CONTEXT.md) | – | What else to change when you change something |
| `tools/` | – | The Phase 0 API probe and the launch film source (not part of the app) |

## Go to

| Task | Start at |
|---|---|
| Change or add a calculation | [core/analytics/CONTEXT.md](core/analytics/CONTEXT.md), then [docs/METRICS.md](docs/METRICS.md) |
| Change a database table or column | [docs/map/effects/CONTEXT.md](docs/map/effects/CONTEXT.md#database-table-or-column) |
| Sync problems (missing or late data) | [data/health/CONTEXT.md](data/health/CONTEXT.md), then [app/CONTEXT.md](app/CONTEXT.md) |
| A screen | The feature folder's `CONTEXT.md`; routes are in `app/src/main/kotlin/dev/kinetic/app/AppShell.kt` |
| Look and feel | [docs/DESIGN.md](docs/DESIGN.md) and [core/designsystem/CONTEXT.md](core/designsystem/CONTEXT.md) |
| Why something is the way it is | [docs/DECISIONS.md](docs/DECISIONS.md) |
| Ship a version | [docs/map/effects/CONTEXT.md](docs/map/effects/CONTEXT.md#a-release) |

## Build and check

```bash
./gradlew testDebugUnitTest :analytics:test :core-model:test   # what CI runs
./gradlew :app:assembleDebug
```

Low-memory machines: add `-Pkotlin.compiler.execution.strategy=in-process`. Machine-specific setup (SDK paths, a
test phone) stays out of this public repo.

## Status

Current version and what changed: [CHANGELOG.md](CHANGELOG.md). Status is what's on disk; nothing here tracks it.
