<div align="center">

# K I N E T I C

### Your body, read closely.

A private health app for **Pixel 10 + Fitbit Air**. It explains every number it shows, finds what actually moves
your sleep and HRV, and keeps your data on your phone.

[![Platform](https://img.shields.io/badge/Android-12%2B-0E0E10?style=for-the-badge&logo=android&logoColor=E6CF9F)](#build)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4-0E0E10?style=for-the-badge&logo=kotlin&logoColor=E6CF9F)](#tech-stack)
[![Compose](https://img.shields.io/badge/Jetpack_Compose-Noir-0E0E10?style=for-the-badge&logo=jetpackcompose&logoColor=E6CF9F)](DESIGN.md)
[![Tests](https://img.shields.io/badge/tests-144_passing-0E0E10?style=for-the-badge&logo=checkmarx&logoColor=6ED9B4)](#tests)
[![Privacy](https://img.shields.io/badge/data-never_leaves_the_phone-0E0E10?style=for-the-badge&logo=letsencrypt&logoColor=E6CF9F)](#privacy)

<br />

<a href="brag-output/brag.mp4">
  <img src="brag-output/brag.jpg" alt="Kinetic launch film: click to play" width="880" />
</a>

<sub>▶ <a href="brag-output/brag.mp4">Watch the 24-second film</a> · made in HTML with HyperFrames, source in <a href="brag-output/composition"><code>brag-output/composition</code></a></sub>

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
- **Encryption at rest.** The database uses SQLCipher, with its key wrapped by the Android Keystore.
- **Backups.** These are encrypted with PBKDF2-SHA256 (310 k iterations) and AES-256-GCM, using a passphrase only you
  know.
- **Food recognition.** Gemini Nano runs on-device through AICore, so photos never leave the phone.
- **Least privilege.** Every permission is requested at the moment it is needed, and declining always leaves a working
  app.
- **No medical claims.** Kinetic describes your data; it does not diagnose. Generated insight wording is
  checked against a banned-phrase list (`InsightText` in `analytics`).

## Methods

Every number comes from deterministic, unit-tested, pure-Kotlin code in [`analytics`](analytics). Each formula is
written down, versioned and recomputed on read.

| Metric | How it is computed |
|---|---|
| **Baseline v1** | Median and robust σ (1.4826 × MAD) over the previous 60 days, with at least 14 days of data |
| **Recovery v1** | A weighted z-score blend of ln HRV, resting HR, sleep, respiratory rate and skin temperature, mapped to 0–100 |
| **Links** | Spearman ρ on complete pairs at lags of 0–7 days, with a partial correlation that controls for prior-day load |
| **Live zones** | Karvonen heart-rate reserve from your own resting and maximum HR, with a 5 s gap cap |

The full specification is in **[METRICS.md](METRICS.md)**. Design rationale is in **[DECISIONS.md](DECISIONS.md)**,
and the visual language is in **[DESIGN.md](DESIGN.md)**.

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

| Module | Responsibility |
|---|---|
| `core-model` | Pure Kotlin: the data-type registry, record models, and time and offset handling |
| `analytics` | Pure Kotlin and deterministic: baselines, recovery, sleep, load, relations, experiments, reports, live zones |
| `data-health` | Google Health API client, payload parser, sync engine, fake data source, sign-in |
| `data-ble` | Heart Rate Profile scan and connect, 0x2A37 parser, artefact-safe RMSSD |
| `data-calendar` | Read-only CalendarContract reader |
| `data-food` | Gemini Nano food recogniser (ML Kit GenAI), Open Food Facts lookup |
| `data-local` | Room + SQLCipher, sync store, retention, encrypted backup, widget cache |
| `designsystem` | The **Noir** design system: tokens, type, components, icons, brand mark |
| `feature-*` | Today, Explore, Log (including Live) and Data screens |
| `app` | Hilt, WorkManager sync, navigation, widget, Quick Settings tile, shortcuts |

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

To sync real data you need your own Google Cloud OAuth client for the Google Health API; [PLAN.md](PLAN.md) explains
how to set it up. Without one, the app runs on a built-in **fake data source**, so every screen works out of the box.

> On Windows, if your account path contains a space or an apostrophe, Robolectric tests need a sandbox home. Pass
> `-Pkinetic.testHome=<dir>` (default `D:/KineticDev/testhome`).

## Tests

There are **144 unit tests** across `analytics`, `core-model`, `data-ble`, `data-local` and the app. They cover the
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

Kinetic was built in phases, and each one is documented:

| Phase | Document | What it added |
|---|---|---|
| 0 | [PHASE0.md](PHASE0.md) | API probe (`spike/`) |
| 1 | [PHASE1.md](PHASE1.md) | Data layer and Data health |
| 2 | [PHASE2.md](PHASE2.md) | Design system, Today, Timeline, metric detail and sleep |
| 3 | [PHASE3.md](PHASE3.md) | Logging, tags, activities, badminton and write-back |
| 4 | [PHASE4.md](PHASE4.md) | Explore and deeper activity detail |
| 5 | [PHASE5.md](PHASE5.md) | Calendar context and the morning brief |
| 6 | [PHASE6.md](PHASE6.md) | Food: photo, barcode and text |
| 7 | [PHASE7.md](PHASE7.md) | N-of-1 experiments |
| 8 | [PHASE8.md](PHASE8.md) | Live HR, reports, backup, widget and tile |
| v0.9 | [DESIGN.md](DESIGN.md) | **Noir** redesign, icon, guide and tour |

The original brief is in [PROMPT.md](PROMPT.md), the plan is in [PLAN.md](PLAN.md), and the assumptions are in
[ASSUMPTIONS.md](ASSUMPTIONS.md).

<div align="center">
<br />
<sub>Built for one body. Private by design.</sub>
</div>
