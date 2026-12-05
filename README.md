<div align="center">

# K I N E T I C

### Your body, read closely.

A private health app for **Pixel 10 + Fitbit Air**. It explains every number it shows, finds what actually moves
your sleep and HRV, and keeps your data on your phone.

[![Platform](https://img.shields.io/badge/Android-12%2B-0E0E10?style=for-the-badge&logo=android&logoColor=E6CF9F)](#build)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4-0E0E10?style=for-the-badge&logo=kotlin&logoColor=E6CF9F)](#tech-stack)
[![Compose](https://img.shields.io/badge/Jetpack_Compose-Noir-0E0E10?style=for-the-badge&logo=jetpackcompose&logoColor=E6CF9F)](docs/DESIGN.md)
[![Tests](https://img.shields.io/badge/tests-144_passing-0E0E10?style=for-the-badge&logo=checkmarx&logoColor=6ED9B4)](#tests)
[![Privacy](https://img.shields.io/badge/data-never_leaves_the_phone-0E0E10?style=for-the-badge&logo=letsencrypt&logoColor=E6CF9F)](#privacy)
[![CI](https://img.shields.io/github/actions/workflow/status/KrishAryan12/kinetic/ci.yml?branch=main&style=for-the-badge&label=CI&color=0E0E10)](https://github.com/KrishAryan12/kinetic/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-MIT-0E0E10?style=for-the-badge&logoColor=E6CF9F)](LICENSE)

<br />

<a href="docs/media/kinetic-film.mp4">
  <img src="docs/media/kinetic-film.webp" alt="Kinetic launch film: recovery ring, links, meal photo and live heart rate" width="880" />
</a>

<sub>Silent preview · 🔊 <a href="docs/media/kinetic-film.mp4">Watch the full film with sound</a> · made in HTML with HyperFrames, source in <a href="tools/launch-film"><code>tools/launch-film</code></a></sub>

<br />

[Features](#features) · [Privacy](#privacy) · [Methods](#methods) · [Architecture](#architecture) · [Build](#build) · [Docs](docs) · [Contributing](CONTRIBUTING.md)

</div>

---

## Why Kinetic

Most health apps give you a score and no explanation. Kinetic treats your body the way an engineer treats a
production system. Every signal gets a baseline, every score shows its working, and every claim can be traced back to
your own data.

|   | Kinetic does this | Most apps do this instead |
|---|---|---|
| **Scores** | Every score lists its inputs, weights and how far each sits from **your** 60-day baseline | Give you a single number with no explanation |
| **Missing data** | Shows it as missing, never as zero | Fill the gap with zero or an estimate |
| **Patterns** | Within-person correlations, controlled for the previous day's load | Use population averages |
| **Experiments** | Runs N-of-1 A/B tests on your own habits | Tell you that you should sleep more |
| **Food** | Names dishes **on-device** (Gemini Nano), and you confirm each one | Upload your photo to a server |
| **Your data** | Stays in an encrypted SQLCipher database, and you can export or back it up with your own passphrase | Sends it to the vendor's cloud and keeps it |

## Features

<table>
<tr>
<td width="50%" valign="top">

### ◐ Today
- **Recovery ring**, 0–100, with a plain-language reason for every point
- **Sleep against your need**, not against a generic 8 hours
- HRV, resting HR, respiratory rate and skin-temperature deltas against your own baseline
- **Daily brief**: one sentence on how to approach the day
- Timeline of the day, hour by hour
- **Day in motion**: the whole day on one animated 24-hour dial you can scrub
- **Trends** for every metric: Day, Week, Month, 6 months, Year
- **Profile**: your details drive zones, energy and targets; pull down anywhere to sync

</td>
<td width="50%" valign="top">

### ⌁ Explore
- **Insights**, each with its evidence attached
- **Links**: "Badminton after 21:00 → HRV next morning, −8 ms", with ρ, n and a prior-load control
- **Trends and records**
- **Tests**: N-of-1 experiments with a check-in on Today
- A filter that removes insight text which overclaims

</td>
</tr>
<tr>
<td valign="top">

### ✚ Log
- Badminton and other sessions, with auto-detected rides you can confirm or reject (with undo)
- **Meal from a photo** (on-device AI), a barcode (Open Food Facts) or text
- Tags, notes, and optional write-back to Health
- **Live heart rate** over Bluetooth, with zones from your heart-rate reserve and RMSSD that skips artefacts
- **Record** runs, walks, hikes and rides with GPS: live pace, auto-pause, splits, elevation, best efforts and PRs,
  and routes drawn on the phone (no map tiles, so no map service learns where you went)

</td>
<td valign="top">

### ▣ Data
- **Data health**: coverage, gaps and freshness for every data type
- **Weekly and monthly reports**, plus a one-page PDF summary
- CSV and JSON export, and **AES-256-GCM** encrypted backup and restore
- Retention controls and photo deletion
- Read-only calendar context (Kinetic never writes events)

</td>
</tr>
</table>

**On your phone, outside the app**
- Home-screen widget in two sizes: a ring, or a ring with four stats and their deltas
- **Live HR** Quick Settings tile
- Launcher shortcuts for Meal, Activity and Live
- A three-page first-run tour, and a Guide (the **?** on Today) with one-tap buttons to add the widget and the tile

## Privacy

> **Health data never leaves the phone.** There is no backend, no analytics and no crash reporter.

- **Network use.** The app makes only two kinds of request: Google Health API sync (OAuth, read scopes plus an
  optional write scope) and Open Food Facts barcode lookups. Barcode lookups send the barcode only.
- **Encryption at rest.** The database uses SQLCipher (AES-256) with a random 256-bit key wrapped by the Android Keystore.
- **Backups.** These are encrypted with PBKDF2-SHA256 (310 k iterations) and AES-256-GCM, using a passphrase only you
  know.
- **Food recognition.** Gemini Nano runs on-device through AICore, so photos never leave the phone.
- **Location.** Used only while you record an activity, in a foreground service with a visible notification.
  There is no background location and no map-tile service; routes are drawn on the phone.
- **Least privilege.** Every permission is requested at the moment it is needed, and declining always leaves a working
  app.
- **No medical claims.** Kinetic describes your data; it does not diagnose. Generated insight wording is
  checked against a banned-phrase list (`InsightText` in `analytics`).

## Methods

Every number comes from deterministic, unit-tested, pure-Kotlin code in [`core/analytics`](core/analytics). Each formula is
written down, versioned and recomputed on read.

| Metric | How it is computed |
|---|---|
| **Baseline v1** | Median and robust σ (1.4826 × MAD) over the previous 60 days, with at least 14 days of data |
| **Recovery v1** | A weighted z-score blend of ln HRV, resting HR, sleep, respiratory rate and skin temperature, mapped to 0–100 |
| **Links** | Spearman ρ on complete pairs at lags of 0–7 days, with a partial correlation that controls for prior-day load |
| **Live zones** | Karvonen heart-rate reserve from your own resting and maximum HR, with a 5 s gap cap |

The full specification is in **[docs/METRICS.md](docs/METRICS.md)**. Design rationale is in **[docs/DECISIONS.md](docs/DECISIONS.md)**,
and the visual language is in **[docs/DESIGN.md](docs/DESIGN.md)**.

## Architecture

```mermaid
flowchart LR
  subgraph Sources
    GH[Google Health API v4]
    BLE[Fitbit Air · BLE 0x180D]
    CAL[Calendar · read-only]
    CAM[Camera · Gemini Nano]
  end
  GH --> DH[data-health]
  BLE --> DB[data-ble]
  CAL --> DC[data-calendar]
  CAM --> DF[data-food]
  DH & DB & DC & DF --> DL[(data-local<br/>Room + SQLCipher)]
  DL --> AN[analytics<br/>pure Kotlin]
  AN --> FT[feature-today]
  AN --> FE[feature-explore]
  AN --> FL[feature-log]
  AN --> FS[feature-system]
  FT & FE & FL & FS --> APP[app<br/>shell · widget · tile]
  DS[designsystem · Noir] -.-> FT & FE & FL & FS & APP
```

```text
kinetic/
├── app/                 Application shell: Hilt, WorkManager sync, navigation, widget, tile, shortcuts
├── core/
│   ├── model/           Pure Kotlin: data-type registry, record models, time and offset handling
│   ├── analytics/       Pure Kotlin, deterministic: baselines, recovery, sleep, load, relations, experiments, live zones
│   └── designsystem/    Noir: tokens, type, components, icons, brand mark
├── data/
│   ├── health/          Google Health API client, payload parser, sync engine, fake data source, sign-in
│   ├── ble/             Heart Rate Profile scan and connect, 0x2A37 parser, artefact-safe RMSSD
│   ├── calendar/        Read-only CalendarContract reader
│   ├── food/            Gemini Nano food recogniser (ML Kit GenAI), Open Food Facts lookup
│   └── local/           Room + SQLCipher, sync store, retention, encrypted backup, widget cache
├── feature/
│   ├── today/  explore/  log/  system/
├── docs/                Metrics spec, decisions, design language, build history, media
└── tools/
    ├── api-probe/       Phase 0 feasibility probe (standalone Gradle build)
    └── launch-film/     HyperFrames source of the README film
```

Gradle project paths stay flat (`:data-local`, `:feature-today`, …) and are mapped to these folders in
[`settings.gradle.kts`](settings.gradle.kts).

## Tech stack

**Kotlin 2.4** · **Jetpack Compose** (BOM 2026.11) · **Hilt** · **Room 2.8 + SQLCipher 4.20** · **WorkManager** ·
**kotlinx.serialization** · **ML Kit GenAI (Gemini Nano)** · **Android BLE** · **AGP 9.5** · minSdk 31 · targetSdk 36

## Build

Requirements: **JDK 21** and the Android SDK with platform 37.2.

```bash
./gradlew :app:assembleDebug            # debug build
./gradlew test                          # all unit tests
./gradlew :app:assembleRelease          # release (signed with the debug key; see DECISIONS)
```

To sync real data you need your own Google Cloud OAuth client for the Google Health API; [docs/history/PLAN.md](docs/history/PLAN.md) explains
how to set it up. Without one, the app runs on a built-in **fake data source**, so every screen works out of the box.

> On Windows, if your account path contains a space or an apostrophe, Robolectric tests need a sandbox home. Pass
> `-Pkinetic.testHome=<dir>` (default `D:/KineticDev/testhome`).

## Tests

There are **144 unit tests** across `core/analytics`, `core/model`, `data/ble`, `data/local` and the app. They cover the
following:

- Baselines and recovery
- The relations engine and prior-load control
- The experiment lifecycle
- Reports
- Heart Rate Measurement parsing and RMSSD across artefacts
- Live zones
- Backup round-trips
- Deep-link route allow-listing

```bash
./gradlew testDebugUnitTest :analytics:test :core-model:test
```

## Project history

Kinetic was built in nine phases, from an API feasibility probe to the Noir redesign. Each phase has a write-up in
[`docs/history`](docs/history), indexed in [docs/README.md](docs/README.md), and releases are summarised in the
[CHANGELOG](CHANGELOG.md).

## Contributing

Issues and pull requests are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) first: Kinetic has a few hard rules
(nothing leaves the phone, missing is never zero, no medical claims). Report security issues privately as described in
[SECURITY.md](SECURITY.md).

## License

[MIT](LICENSE). Music in the launch film is "Happy Beats / Business Moves" by [ende.app](https://ende.app/en), via the brag asset library, and is not covered by this licence.

<div align="center">
<br />
<sub>Built for one body. Private by design.</sub>
</div>
