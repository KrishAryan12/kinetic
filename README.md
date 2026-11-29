# Kinetic

Personal Android app (Pixel 10 + Fitbit Air) that treats the body like a production system:
telemetry, SLOs, incidents, postmortems and traces built on the Google Health API v4. All
health data stays on the phone.

**Status:** Phase 6 (food: photo → on-device Gemini Nano → editable confirmation with calorie ranges; barcode via Open Food Facts, opt-in; saved dishes; repeat yesterday) built. See [PHASE6.md](PHASE6.md), [PHASE5.md](PHASE5.md), [PHASE4.md](PHASE4.md).
Earlier: [PHASE1.md](PHASE1.md) (data layer, Data health).
Phase 0 probe: `spike/`, [PHASE0.md](PHASE0.md). See [PLAN.md](PLAN.md) for blockers, questions,
architecture, schema and screen map, and [PROMPT.md](PROMPT.md) for the full brief.

Docs: [DESIGN.md](DESIGN.md) · [DECISIONS.md](DECISIONS.md) · [ASSUMPTIONS.md](ASSUMPTIONS.md) · [METRICS.md](METRICS.md)

## Modules

| Module | Contents |
|---|---|
| `core-model` | Pure Kotlin: data type registry, record models, time/offset handling |
| `analytics` | Pure Kotlin, deterministic: coverage, gaps, recovery, sleep, activity merge/load, relations engine, derived signals, insights |
| `data-health` | Google Health API client, payload parser, filter learning, sync engine, fake data source, sign-in |
| `data-calendar` | Read-only CalendarContract reader, sample calendar for fake mode |
| `data-food` | Gemini Nano food recogniser (ML Kit GenAI Prompt API), Open Food Facts barcode lookup |
| `data-local` | Room + SQLCipher (Keystore-wrapped key), sync store, retention, settings |
| `designsystem` | Tokens v1 (Trace + Slab), tactile controls, charts |
| `feature-today` | Today, Timeline, metric detail, sleep, recovery explanation |
| `feature-explore` | Explore tab (Insights, Links, Trends, Records) and relationship detail |
| `feature-log` | Log tab, log editor, activity detail, tags, write-back switch |
| `feature-system` | Data health screen |
| `app` | Hilt, WorkManager sync, navigation shell |

## Build

JDK 21, Android SDK with platform 37.2. `./gradlew test :app:assembleRelease` (the release build is signed with the debug key; see DECISIONS).
On a Windows account whose path has a space or apostrophe, Robolectric tests use a sandbox home
(default `D:/KineticDev/testhome`, override with `-Pkinetic.testHome=<dir>`).
