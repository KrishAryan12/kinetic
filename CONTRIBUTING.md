# Contributing to Kinetic

Thanks for taking the time. Kinetic is a small, opinionated app, so a short read here saves everyone a round trip.

## Ground rules

These are product rules, not style preferences. A change that breaks one won't be merged.

1. **Health data never leaves the phone.** No backend, analytics, crash reporting or third-party SDKs that phone home.
   The only network calls are Google Health API sync and Open Food Facts barcode lookups (barcode only).
2. **Missing is not zero.** A gap in the data is shown as a gap. Never fill it with zero or an estimate.
3. **Show the working.** Every score must be explainable from its inputs. New metrics need a versioned entry in
   [`docs/METRICS.md`](docs/METRICS.md).
4. **No medical claims.** Kinetic describes; it does not diagnose. Insight wording goes through `InsightText`.
5. **Least privilege.** Ask for a permission at the moment it is needed, and keep the app working when it is declined.
6. **Read-only calendar.** Kinetic never creates or edits calendar events.

## Getting set up

You need JDK 21 and the Android SDK with platform 37.2. See [Build](README.md#build).

```bash
./gradlew :app:assembleDebug
./gradlew testDebugUnitTest :analytics:test :core-model:test
```

Without your own Google Cloud OAuth client the app runs on its built-in fake data source, which is enough for most UI
and analytics work.

## Where things live

| Path | What |
|---|---|
| `app/` | Application shell: Hilt, navigation, WorkManager, widget, tile, shortcuts |
| `core/` | `model`, `analytics` (pure Kotlin, deterministic) and `designsystem` (Noir) |
| `data/` | One module per source (`health`, `ble`, `calendar`, `food`) plus `local` (Room + SQLCipher) |
| `feature/` | The `today`, `explore`, `log` and `system` screens |
| `docs/` | Metrics spec, decisions log, design language, build history |
| `tools/` | The Phase 0 API probe and the launch film source |

Gradle project paths are flat (`:data-local`, `:feature-today`) and mapped to these folders in `settings.gradle.kts`.

## Making a change

1. Open an issue first for anything bigger than a bug fix, so we can agree on the approach.
2. Branch from `main`. Keep each pull request to one idea.
3. Analytics code stays pure Kotlin with unit tests. Formula changes bump the metric's version in `docs/METRICS.md`.
4. UI uses the Noir tokens and components from `core/designsystem`: no hard-coded colours or one-off components.
5. Record any non-obvious choice as a row in [`docs/DECISIONS.md`](docs/DECISIONS.md).
6. Run the tests before you push, and fill in the pull request template.

## Commit messages

A short imperative subject (`Add sleep debt to Today`), with a body explaining the why when it isn't obvious.

## Code of conduct

By taking part you agree to the [Code of Conduct](CODE_OF_CONDUCT.md).
