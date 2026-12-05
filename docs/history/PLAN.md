# Kinetic: first-reply plan (pre-Phase 0)

Status: **awaiting approval. No application code yet** (PROMPT.md §10).
Docs checked on 2026-11-29: developers.google.com/health/setup, /scopes, /data-types.

## 1. Blocking findings (docs disagree with PROMPT.md)

| # | PROMPT.md says | Docs say | Impact |
|---|---|---|---|
| B1 | Android app, no backend | The documented OAuth client is **"Web Server"** with a **client secret**; refresh is a POST with `client_secret`. Android/installed-app/PKCE/AuthorizationClient are not mentioned. Use Custom Tabs, never WebView. | A client secret in an APK is not secret. Phase 0 must test whether an **Android** or **iOS/installed** OAuth client (PKCE, no secret) is accepted for `googlehealth.*` scopes. Fallbacks: (a) Web client + secret kept in local.properties (personal build only, never in git); (b) a tiny token-exchange function you host yourself. That breaks "no backend", so you decide. |
| B2 | "Personal" audience option | Setup docs only describe **External + Testing**, with a 100-user cap. They do not mention Personal or Internal. | Expect a forced re-login **every 7 days** in Testing (refresh tokens expire). Phase 0 checks whether Personal is offered for these scopes. **The audience choice cannot be changed later.** |
| B3 | Scopes are "restricted" | The scopes page does not classify them. The verification page says "most" are restricted (CASA, 100-user cap). | Fine for personal use. Matters for Play Store (§9). |
| B4 | Read `steps` | The row was not verified (page truncated). | Check in Phase 0. |
| B5 | `total-calories`, `floors` via list | Docs show `rollUp` / `dailyRollUp` only (floors: no `list`). | The sync engine uses a per-type method table, not one code path. |
| B6 | Linked account | You must link Google Health in the Google Health app before consent. Verify with `GET /v4/users/me/identity`. | Onboarding step. |

Scopes needed (least privilege, requested per feature):
`googlehealth.activity_and_fitness.readonly`, `.health_metrics_and_measurements.readonly`,
`.sleep.readonly`, `.irn.readonly`. Opt-in writes: `.activity_and_fitness.writeonly` (exercise)
and `.nutrition.readonly` / `.nutrition.writeonly` (nutrition-log, hydration-log).
`.location.readonly` only if routes are switched on.

Documented limits: 429/504 need exponential backoff. Page size is capped at 25 for exercise/sleep
and about 10,000 for others. RollUp range is 14 days for heart-rate, active-minutes and
total-calories, and 90 days for the rest. Minimum window is 1 s. (Partly from a summary of the
page: re-verify against the REST reference in Phase 0.)

## 2. Local environment

This PC has **no JDK and no Android SDK**, so nothing can be built here yet.
Install Android Studio (bundled JBR 21 plus SDK 36), or JDK 21 plus command-line tools, before Phase 1.

## 2b. Decisions after your answers (2026-11-29)

**Sign-in (B1): Plan A on the phone, Plan B on Vercel only if A fails.**
- **Plan A (no backend, no secret):** Android `AuthorizationClient.authorize()` (play-services-auth).
  It needs an *Android* OAuth client (package name + SHA-1). The docs say: "in subsequent sessions, and as long as
  the granted permissions are not removed by the user, call the same method to obtain an access token ... without
  any user interaction." So there is no refresh token and nothing to leak. Phase 0 checks three things:
  (1) `googlehealth.*` restricted scopes are accepted, (2) it works from a WorkManager job,
  (3) what the 7-day Testing limit does to a grant made this way.
- **Plan B (fallback):** add `requestOfflineAccess(webClientId)`. That gives a `serverAuthCode`, and a Vercel function
  exchanges it using the Web client secret. The broker is **stateless**: it stores nothing and logs nothing, and
  it only ever sees OAuth codes and tokens, never health data. Health API calls always go straight from the phone
  to `health.googleapis.com`. The refresh token is kept on the phone and encrypted with Keystore. Google advises
  keeping refresh tokens server-side, but that would mean a database on Vercel. For one user, an on-device
  Keystore copy is the smaller risk. (Recorded in DECISIONS.md.)
- Custom-URI and loopback redirects are blocked or deprecated for Android clients, so they are not options.

**Food DB (Q4):** Vercel does not help. Serving IFCT from Vercel is still redistribution, and lookups would
send meals off the phone. Plan: bundle only clearly-licensed data (verify licences in Phase 6: USDA FDC, Indian
Nutrient Databank), offer IFCT as a user-imported file, and keep your own saved dishes. Open Food Facts stays opt-in.

**Badminton:** no scores. Each session gets a format tag (1v1 / 2v1 / 2v2), partners/opponents, and RPE.
Focus on HR metrics: zones, intensity over the hour, TRIMP, recovery. Rally estimate only if Phase 0 sampling allows it.

**Motorcycling:** comes from Google Health auto-detection, and you confirm or reject it in Kinetic.
Phase 0 records which exercise type and source fields it arrives with.

**Calendar:** your Google Calendar via the on-device CalendarContract (no extra OAuth scope).

**New feature 5.10 "Places & movement" (Strava-like day map). Opt-in, on-device:**
- An all-day location trail from the fused location provider, plus Activity Recognition transitions
  (still / walking / in vehicle / on bicycle). This needs `ACCESS_BACKGROUND_LOCATION`, asked only when switched on.
- Visits and places are clustered on device. Spans go into the Timeline trace, so rides and walks get routes.
- Exercise routes from Google Health via `googlehealth.location.readonly`, if you enable it.
- Optional import of a Google Maps Timeline export file. Maps Timeline has no API and is stored on-device only.
- Map tiles need the network. Use MapLibre (BSD) with a tile source you enable. Tile requests reveal the
  approximate area being viewed, so this is opt-in, and an offline "trail only" view is the default.
- Scheduled for Phase 5, with the calendar ("what was I up to all day").

**Working defaults:** metric units, 24 h clock, home time zone Asia/Kolkata, repo private.

## 3. Questions for you (original — answered above)

1. **B1:** If no secret-less client works, which do you prefer: a secret in a personal-only build, a self-hosted token exchange, or stop?
2. Accept the weekly re-login if Personal is not available?
3. Calendars: which accounts? OK to read titles on-device for classification?
4. Food DB: IFCT 2017 (NIN) licence is unclear for redistribution. Is it OK to make it a user-imported file instead of bundled? Open Food Facts (ODbL) is opt-in online.
5. Units and locale: metric, 24 h, IST as home time zone?
6. Badminton: typical session length, and do you want a game/score entry per game or per session?
7. Motorcycling: is it auto-detected today, or logged manually?
8. Repo visibility: I created it **private**. Keep it that way?

## 4. Risks

- OAuth flow (B1/B2): the biggest unknown. It gates everything.
- Real HR sampling rate from Fitbit Air may be too coarse (often around 5 s or worse outside exercise) for rally detection. Feature 5.2 badminton intervals may be dropped.
- BLE HRS broadcast on a screenless band: RR intervals are unconfirmed. HRV test and breathing depend on it.
- Gemini Nano image input: device/feature availability, foreground-only, quota. Indian dish accuracy is unknown until the 20-photo test.
- Sync delay between band, Google Health app and API: unknown until measured.
- Multiple-testing in the relations engine with small n: expect "no clear relationship" often. That is by design.

## 5. Architecture

```
app ──> feature-{today,timeline,explore,log,system,activity,sleep,food,calendar,live}
          │ (ViewModels read Flows from data-local only)
          ▼
designsystem     core-model (pure Kotlin types, units, time)
analytics (pure Kotlin, JVM tests): baselines, recovery, TRIMP, sleep, change points, relations, FDR
ai: Gemini Nano wrapper, number-validator for rephrased insights
data-health: Google Health v4 client (OkHttp + kotlinx.serialization), auth (Custom Tabs + Keystore),
             SyncEngine (per-type method table, backfill cursors, overlap window, backoff)
data-ble: HRS 0x180D client      data-calendar: CalendarContract reader + classifier
data-food: food DB, OFF client (opt-in), photo store
data-local: Room + SQLCipher, DAOs, migrations, raw payload store
WorkManager: periodic sync, recompute derived metrics on formula-version change
```

Rules: the UI reads only from Room. Sync writes raw JSON plus normalised rows with idempotent upserts keyed by
`(dataType, remoteId)`. Local edits use an outbox with states `pending → pushed → confirmed`. A loop is
prevented by storing the remote id and the data-source/app name and skipping echoes of our own writes.
Conflicts: the newest `updateTime` wins for remote edits, except where a local field (tags, RPE, score) is Kinetic-only.
A fake-data source implements the same interface behind a build flag.

## 6. Schema (Room, v1)

| Table | Key columns |
|---|---|
| raw_payload | id, data_type, remote_id, fetched_at, json (compressed) |
| sample | data_type, start_utc, end_utc, zone_offset, value, unit, source, remote_id — PK (data_type, start_utc, source) |
| daily_metric | data_type, local_date, value, unit, source, remote_id |
| sleep_session / sleep_stage | session id, start/end utc, offsets, efficiency; stage type, start, end |
| exercise_session | id, remote_id, origin(local/remote), activity_type, custom_type_id, start/end, offset, calories, distance, auto_detected, deleted, updated_at, sync_state |
| exercise_annotation | session_id, rpe, notes, partners, opponents, games(json) |
| custom_activity_type | id, name, maps_to_remote_type, counts_as_exercise |
| meal / meal_item / photo | meal time, remote_id, sync_state; item name, portion g, kcal_lo/hi, macros, food_ref, confidence; file path |
| food | id, source(IFCT/OFF/user), name, per_100g nutrients, licence |
| hydration | time, ml, remote_id, sync_state |
| journal_entry / tag | time, tag_id, value; tag name, custom |
| calendar_event_cache / event_class | event id, calendar id, start, end, title hash, category, user_override |
| derived_metric | metric_id, version, local_date, value, confidence, inputs(json) |
| slo / incident | target definition; start, end, metrics, postmortem(json) |
| finding / experiment | pair, lag, effect, CI, n, q-value, shown/dismissed; hypothesis, phases, adherence |
| sync_cursor / outbox | data_type, backfilled_to, last_sync, last_error; op, entity, payload, attempts |

## 7. Screen map

- **Today**: recovery hero, SLO strip, today's calendar vs capacity, ≤3 insights, quick log.
- **Timeline**: trace view of a day (spans: sleep, events, workouts, meals, tags), zoom to a week.
- **Explore**: metric detail (console), sleep detail, relations, experiments, records.
- **Log**: activity start/stop/after-the-fact, food photo/barcode/manual, water, journal tags.
- **System**: data health, sync, sign-in expiry, permissions/opt-ins, "How is this calculated?", export/backup, settings.

## 8. Phase 0 checklist (needs you and your Pixel 10)

1. Cloud project, consent screen, test user; try Android/installed OAuth client first (B1).
2. Debug probe app: sign in, pull 7 days of each type, dump sampling interval, gaps, delay.
3. Round trip: badminton logged in Google Health → read; write test exercise and meal → you verify → delete.
4. Auto-detected and motorcycle sessions: inspect the type and source fields.
5. BLE: connect to HRS, log notifications, RR flag bit, battery service.
6. Gemini Nano: availability, `getBaseModelName()`, 20 meal photos scored by you.
7. Go / change / drop table.
