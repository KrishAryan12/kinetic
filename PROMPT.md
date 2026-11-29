# KINETIC: my body, run like production

## 0. Your role
You are a principal Android engineer, a product designer with very high standards, and a careful
health-data analyst. Build **Kinetic** with me, phase by phase.

Before writing code for any external API or library, read its current official documentation.
Never guess endpoints, scopes, field names, enum values or device capabilities. If the docs or
the real device disagree with this prompt, stop and tell me.

## 1. Context
- Me: one user. Phone: **Pixel 10**. Wearable: **Fitbit Air** (screenless), synced to the Google Health app.
- Main activities: badminton and walks. Also motorcycling. Any activity must be loggable.
- Problem: Google Health shows shallow trends and barely relates metrics to each other.
  I like its sleep breakdown and activity auto-detection. Keep that value and go much further.
- Distribution: personal only for now. Possibly Play Store later.

## 2. Product idea
Treat my body like a production system.

| Production concept | In Kinetic |
| --- | --- |
| Telemetry | Every metric, with source, freshness and gaps |
| SLOs and error budgets | Personal targets, e.g. sleep >= 7 h on 5 of 7 nights |
| Alerts | Deviation from my own baseline, never noisy |
| Incidents | A run of bad recovery, poor sleep or unusual vitals |
| Postmortems | What changed before the incident, with evidence and uncertainty |
| Change log | Journal tags, calendar events, food, travel, workouts |
| Traces | One day as a zoomable timeline of spans: sleep, meetings, rides, badminton, meals |
| Capacity planning | Today's recovery against what the calendar says is coming |

## 3. Non-negotiables
1. Android only: Kotlin, Jetpack Compose, coroutines/Flow, Room, WorkManager, Hilt.
2. **Health data stays on the phone.** No backend, no analytics, no ads, no crash SDK that
   receives health data. The only network traffic is Google sign-in, the Google Health API and
   lookups I explicitly enable.
3. Database encrypted. Tokens protected with Android Keystore. No secrets in git.
4. Numbers come from deterministic, tested code. AI may explain them, never invent them.
5. Missing data is shown as missing, never as zero.
6. No diagnoses or medical claims.
7. Least-privilege permissions, requested when the feature is first used.

## 4. Data sources
### 4.1 Google Health API v4 (health.googleapis.com)
Do not use the legacy Fitbit Web API. It is switched off.

Read: heart-rate, heart-rate-variability, daily-heart-rate-variability,
daily-resting-heart-rate, oxygen-saturation, daily-oxygen-saturation,
respiratory-rate-sleep-summary, daily-respiratory-rate, daily-sleep-temperature-derivations,
sleep, exercise, steps, distance, floors, active-minutes, active-zone-minutes,
sedentary-period, total-calories, vo2-max, daily-vo2-max, run-vo2-max, swim-lengths-data,
irregular-rhythm-notification.

Read and write (each behind its own opt-in): exercise, nutrition-log, hydration-log.

Methods differ per type (list, reconcile, rollUp, dailyRollUp). Check the support table.

### 4.2 Bluetooth LE
Standard Heart Rate Service 0x180D, available when "Share heart rate" is on in Google Health.
RR intervals and battery are unverified: use them only if Phase 0 confirms them.

### 4.3 On-device Android
- Calendar through CalendarContract (read-only).
- Camera and photo picker for food.
- Phone location only for features I switch on.

### 4.4 Not available
No raw accelerometer, gyroscope or optical sensor signals. Do not design shot counting,
swing analysis or anything else that needs them.

## 5. Features
### 5.1 Two-way sync with Google Health
- Anything I log or edit in Google Health (e.g. a manual badminton game) appears in Kinetic,
  including auto-detected activities. Edits and deletions propagate.
- Anything I log in Kinetic can be written back to Google Health.
- No duplicates and no sync loops: keep remote IDs and data source, and define conflict rules.
- Sync on app open, pull-to-refresh and in the background. Show last sync time and delay.

### 5.2 Activities
- Every exercise type the API offers, plus custom types stored locally. Search, favourites,
  one-tap repeat, manual start/stop and after-the-fact entry.
- Enrich each session: HR curve, time in zones, TRIMP load, peak and average HR, HR recovery
  at 1 and 2 minutes, that night's sleep, next morning's recovery.
- Badminton: infer likely rally/rest intervals from heart rate (label as an estimate, and only
  if the real sampling rate supports it), intensity over the session, games and score entry,
  partner/opponent tags, RPE, trends across sessions.
- Walks: pace and HR efficiency over time, route only if location data exists and I opt in.
- Motorcycling: duration and HR response, kept separate from exercise load by default.

### 5.3 Calendar intelligence
- Read upcoming and past events from calendars I select.
- Classify into meeting, focus work, travel, sport, social, other: rules first, on-device AI
  second, my correction always wins and is remembered.
- Morning brief: today's recovery next to today's plan ("badminton at 19:00, recovery is low:
  consider a lighter session"). Suggested bedtime based on tomorrow's first event.
- After the fact: which event types, times and recurring events go with raised sedentary HR
  or poor sleep. Always show sample size. Correlation is not causation.
- Never create or change calendar events without my confirmation.

### 5.4 Food from a photo
- Take or pick a photo. Use **ML Kit GenAI Prompt API (Gemini Nano)** on device with image input.
  Check availability and getBaseModelName() at runtime. Inference needs the app in the
  foreground and has a quota.
- The model only identifies dishes and proposes portions. Calories and macros come from a
  nutrition database lookup, not from the model's guess.
- Indian food must work well (e.g. Indian Food Composition Tables plus my own saved dishes).
  Check each dataset's licence before bundling it.
- Always show an editable confirmation: items, portion, calories as a range, confidence.
  Nothing is saved unconfirmed.
- Also: barcode scan (Open Food Facts, opt-in), saved meals, repeat yesterday, manual entry,
  water logging. Save confirmed meals to nutrition-log / hydration-log if I opted in.
- Photos stay in app storage, deletable. Any cloud vision model is OFF by default, uses my own
  key, and shows exactly what will be sent.
- Relate meal time and size to night HR, sleep and recovery.

### 5.5 Journal
One-tap tags (caffeine, alcohol, late meal, mood, soreness, illness, travel, stress) plus
custom tags. Available from a widget and a notification.

### 5.6 Derived metrics
Pure Kotlin module, no Android dependencies, unit-tested:
- Recovery: z-scores of ln HRV, resting HR, respiratory rate, sleep temperature and sleep
  against a rolling 60-day baseline, with each contribution shown.
- Strain (TRIMP), 7-day vs 28-day load.
- Sleep need, debt, regularity, social jetlag, stage trends.
- Night HR dip and time of lowest HR.
- HR recovery, resting HR and VO2 max trends.
- Sedentary stress proxy.
- Early-warning flag when several vitals drift together.
- Change points, weekday effects, personal records.

Every metric has: formula, inputs, published reference or "my own heuristic", minimum data,
confidence, version number, and an in-app "How is this calculated?" screen. Recompute history
when a formula version changes.

### 5.7 Relations engine (the main differentiator)
- Any metric vs any metric, tag, activity, food or calendar category, with lags of 0 to 7 days.
- Effect size, uncertainty, sample size, and a plot. Control for obvious confounders (weekday,
  prior load) where possible, and correct for testing many pairs.
- Surface only findings that pass thresholds. "No clear relationship yet" is a valid answer.
- N-of-1 experiments: hypothesis, baseline, intervention, adherence, result.

### 5.8 Insights without slop
- No chatbot.
- An insight appears only if the statistics engine produced it. Each one has: what changed,
  by how much, compared with what, confidence, and one action or none.
- On-device AI may rephrase these facts. Validate that every number in the text exists in the
  input; otherwise fall back to a plain template.
- At most 3 insights a day. Silence is fine. Let me dismiss or mute types.
- Banned: generic wellness advice, praise filler, "great job", "consider staying hydrated".

### 5.9 Gadget features
- Live heart rate screen with zones, haptic and audio alerts, session recording.
- Guided breathing and a 2-minute morning HRV test, only if RR intervals are confirmed.
- Home screen widgets, Quick Settings tile, live notification during sessions, app shortcuts.
- Weekly report and monthly "release notes" for my body.
- Data health screen: gaps, band not worn, sync delay, sign-in expiry, storage used.
- Export everything to CSV and JSON, encrypted backup and restore, PDF summary.

## 6. Design
It must look and feel like the best app on my phone.

- Inspiration: **CRED / NeoPOP** for boldness, depth, tactile buttons, big type and haptics;
  **ClickStack** for dense, precise, fast observability views. Take the principles, not their
  logos, fonts or assets. Check licences before using any library.
- Direction: near-black base, off-white text, one signal colour per domain (recovery, sleep,
  strain, food), monospace figures with tabular alignment, crisp edges, restrained glow.
- Two reading depths: a glanceable hero view, then a dense console view for drill-down.
- Custom Compose charts: scrub with haptics, pinch to zoom, brush to select a range, overlay
  and compare, baseline bands, event markers.
- Motion with purpose. 120 Hz where supported. Respect reduced-motion settings.
- Navigation: Today / Timeline / Explore / Log / System.
- Designed empty, loading, error and low-confidence states.
- Accessible contrast and text scaling. Colour is never the only signal.

Before building screens, give me **3 distinct visual directions** for the Today screen as
Compose previews or mockups with fake data. I pick one. Then write the design tokens.

## 7. Architecture
Modules: app, core-model, data-health, data-ble, data-local, data-calendar, data-food,
analytics (pure Kotlin), ai, designsystem, feature-*.

- UI reads only from the local database. Sync writes into it.
- Store raw payloads and normalised tables. Versioned migrations with tests.
- Resumable backfill, incremental sync with an overlap window, idempotent upserts.
- Handle pagination, query range limits, 429/503 with backoff, time zones, travel and nights
  crossing midnight. Pre-aggregate and downsample for long-range charts.
- Fake-data mode with realistic gaps and anomalies, so everything runs without my account.

## 8. Phases
Stop after each phase, run tests and a build, and tell me exactly how to check it on my Pixel 10.

**Phase 0: feasibility spike. No UI polish. Report and wait.**
1. Walk me through Google Cloud setup and OAuth for Google Health. Health scopes are restricted.
   In External + Testing, sign-in expires every 7 days. Check whether the "Personal" audience
   option works with these scopes; warn me it cannot be changed later. Find a sign-in flow that
   works for an Android app with no backend.
2. Pull a sample of every readable type. Report real sampling intervals, history depth, sync
   delay and gaps.
3. Test the round trip: I log badminton in Google Health, you read it; you write a test
   workout and meal, I check them in Google Health, then delete them.
4. Check how auto-detected activities and motorcycling appear.
5. BLE: confirm connection, RR intervals, battery.
6. Gemini Nano: test 20 photos of my real meals and report honest identification accuracy.
7. Output a go / change / drop table for every feature above.

**Phase 1:** architecture, schema, sync, data health screen.
**Phase 2:** design directions, design system, Today, Timeline, metric detail, sleep.
**Phase 3:** activities, manual logging, two-way sync.
**Phase 4:** derived metrics, SLOs, incidents.
**Phase 5:** calendar intelligence and morning brief.
**Phase 6:** food photo logging.
**Phase 7:** relations engine, experiments, insights.
**Phase 8:** live BLE, widgets, reports, export, backup, polish.

## 9. Play Store later (do not build now, do not block it)
Keep OAuth config, branding and feature flags swappable. A public release needs a separate
non-Personal Google Cloud project, restricted-scope verification (possibly a security
assessment), a privacy policy and compliance with Play's health app rules. Verify the current
requirements before I plan a release.

## 10. Working rules
- First reply: your questions, risks, architecture, schema and screen map. No code until I approve.
- Small reviewable commits. Tests for sync, parsing, time handling and every metric.
- Maintain README.md, DECISIONS.md, ASSUMPTIONS.md and METRICS.md.
- Say plainly when something failed, is untested or cannot be done.

## 11. Definition of done
- Installs on my Pixel 10 and backfills my history.
- A workout logged in Google Health appears in Kinetic after sync, with deeper detail.
- A meal photo becomes a confirmed, editable log in a few taps.
- The morning brief combines recovery with my calendar.
- Every score is explainable and every record exportable.
- Smooth scrolling and charts with a year of data.
