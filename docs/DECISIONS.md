# Decisions

| Date | Decision | Why |
|---|---|---|
| 2026-11-29 | Plan before code; Phase 0 spike before architecture is final | PROMPT.md §10, OAuth flow uncertainty |
| 2026-11-29 | Repo is private | Personal health project |
| 2026-11-29 | Per-data-type method table in sync engine | Docs: methods differ (e.g. total-calories rollUp only, floors has no list) |
| 2026-11-29 | Sign-in Plan A: Android AuthorizationClient (no secret, no backend). Plan B: stateless Vercel token broker | Docs: custom-URI/loopback blocked for Android; authorize() re-issues tokens silently |
| 2026-11-29 | If Plan B: refresh token kept on device (Keystore), broker stores nothing | Avoid a server-side database holding health-data credentials; single user |
| 2026-11-29 | Food DB not served from Vercel; IFCT user-imported | Hosting is still redistribution; lookups would leave the phone |
| 2026-11-29 | No badminton scoring; format tag + HR metrics | User: "not a badminton scoring app" |
| 2026-11-29 | Add opt-in on-device location trail ("Places & movement") in Phase 5 | User request; tiles opt-in via MapLibre |
| 2026-11-29 | Phase 0 probe is a standalone Gradle project in `tools/api-probe/` (no Hilt/Room) | Throwaway measurement tool; real modules start in Phase 1 |
| 2026-11-29 | Toolchain: AGP 9.5.3, Gradle 9.9.3, Kotlin 2.4.21, compileSdk 37.2, minSdk 31 | Latest stable; androidx 1.19/Compose BOM 2026.11 require compileSdk 37.1+ |
| 2026-11-29 | Records written by Kinetic identified via `dataSourceFamily=self-sources` | Documented in list(); basis for loop prevention |
| 2026-11-29 | Cloud project `kinetic-personal`: audience **External**, status Testing, 1 test user, 7 googlehealth scopes, Android client for `dev.kinetic.probe` (debug SHA-1) | Console offered only Internal/External; no "Personal" option. Internal needs a Workspace org |
| 2026-11-29 | **No backend.** Phone-only storage with tiered retention: full-resolution detail for a recent window, per-minute/daily aggregates beyond it, older detail re-fetched from Google Health on demand. Encrypted backup to user's Drive appDataFolder deferred to Phase 8 | User chose option 1; Google Health is the system of record; est. 60–100 MB/year on device |
| 2026-11-29 | Raw API payloads kept only for a short window (debug/reprocessing), never forever | 7 days of steps = 7 MB raw JSON vs ~0.4 MB normalised |
| 2026-11-29 | Sync engine learns and persists the working filter field per data type | Live API filter grammar differs from docs examples (camelCase rejected; exercise needs `civil_start_time`) |
| 2026-11-30 | Phase 1 module split: core-model, analytics (pure JVM), data-health, data-local, designsystem, feature-system, app | Deterministic code testable without Android; matches brief §3.4 |
| 2026-11-30 | SQLCipher passphrase: 32 random bytes, AES-256-GCM wrapped by Android Keystore key, stored in `noBackupFilesDir`. Key loss → cache rebuilt from Google Health | Brief §3.3; Google Health is the system of record |
| 2026-11-30 | Fake-data mode uses a separate database file (`kinetic-fake.db`) and a banner | Generated data can never mix with real data |
| 2026-11-30 | Remote session deletions are tombstoned (`deleted=1`), not removed; re-appearing sessions revive | Auditable history; idempotent |
| 2026-11-30 | Android backup and device transfer disabled for all app data | Health data stays on the phone |
| 2026-11-30 | Sync: periodic 1 h (network + battery not low) plus on app open; consent UI only shown while the app is open | Least privilege, permission at first use |
| 2026-11-30 | Testing-mode sign-in expiry shown as an estimate (last consent + 7 d) | Google does not expose the grant expiry to the app |
| 2026-11-30 | App package `dev.kinetic.app`; needs its own Android OAuth client (same debug SHA-1 as the probe) | Package name is part of the Android client identity |
| 2026-11-30 | Android OAuth client "Kinetic (debug)" created for `dev.kinetic.app` with the debug SHA-1 | Needed for sign-in in the real app; Google notes up to a few hours to take effect |
| 2026-11-30 | Phase 2 step 1: three Today directions (A Slab, B Console, C Trace) built as real Compose screens on the Today tab, with SAMPLE data | Brief §6: user picks one before tokens are written |
| 2026-11-30 | Design direction: C "Trace" layout with A "Slab" tactile buttons (user choice) | "Best of all worlds": calm time-first layout, physical press feel only on controls |
| 2026-11-30 | Recovery v1 shipped early (Phase 2) as a documented own heuristic, gated on 14-day baselines | Today needs a real hero number; formula, weights and reference in METRICS.md |
| 2026-11-30 | Baselines use median and MAD (robust), 60-day window excluding today | One illness week must not shift the baseline |
| 2026-11-30 | Sleep minutes come from Google's `summary.minutesAsleep` (verified live), falling back to the stage sum | Matches what Google Health shows; source shown on screen |
| 2026-11-30 | Metrics are computed on read from stored raw series, not persisted | Formula version changes recompute history automatically |
| 2026-11-30 | The encrypted store is opened at app start for the current mode | Fixes Today waiting forever until System had been visited |
| 2026-11-30 | Design system v2 "Soft" replaces v1 (user: v1 felt nerdy/sharp, animations buggy) | Premium, calm look: Google Sans Flex from the device, rounded tonal cards, spring physics; see DESIGN.md |
| 2026-11-30 | Use the device font `google-sans-flex` via DeviceFontFamilyName, not a bundled or downloaded font | No licence or download question, no network; platform sans fallback |
| 2026-11-30 | Chart gestures: one handler; horizontal = scrub, two fingers = zoom, vertical left to the page | v1 consumed vertical drags and fought the page scroll |
| 2026-11-30 | Press feedback is graphicsLayer scale only (no offsets or padding animation) | v1's slab offset changed layout during the animation, which read as jank |
| 2026-11-30 | Write-back is opt-in, off by default; scopes requested only when turned on | Least privilege; logs stay on the phone unless you choose otherwise |
| 2026-11-30 | Write scopes use their own token request (read + write), separate from the read token | Declining write access must never break reading |
| 2026-11-30 | Only exercise, nutrition-log and hydration-log are written; effort (RPE), tags and notes on detected sessions stay local | No matching Google Health fields; keeps the upload to what you logged |
| 2026-11-30 | Creates/patches retry only on 429; a failed create is checked against self-sources before retrying | POST isn't idempotent; avoids duplicate records in Google Health |
| 2026-11-30 | Meal edits delete and re-create | Docs: nutrition logs from anonymous food are not editable |
| 2026-11-30 | Rejecting a detected ride only hides it in Kinetic | Editing or deleting records written by other sources isn't documented as allowed |
| 2026-11-30 | Logged + detected sessions merge at ≥ 50 % overlap, band times win | One session per real activity; the band measured the time and HR, you know the sport |
| 2026-11-30 | Activity load = Edwards zones on personal HRR | Simple, published, explainable; uses your resting and recorded max HR |
| 2026-11-30 | Database v2 via Room auto-migration (log, session_note, tag, tag_mark) | Additive change; tested by building a v1 file from the exported schema |
| 2026-11-30 | Relations use Spearman + weekday adjustment + BH-FDR across every pair and lag | Robust to outliers and skew; handles weekly routines; hundreds of tests would otherwise produce false "insights" |
| 2026-11-30 | Same-night sleep parts aren't correlated with each other | "More awake time means more awakenings" is arithmetic, not a finding; it flooded the list |
| 2026-11-30 | Weekday-bound causes (R² > 0.6) are tested raw and labelled | Adjusting would erase a Mon/Wed/Fri badminton habit entirely |
| 2026-11-30 | Explore computes on device, debounced 1.5 s, off the main thread | Health data never leaves the phone; ~0.6 s per run on a laptop JVM |
| 2026-11-30 | Fake data plants two demo effects (badminton → next-morning RHR/HRV, late bed → later wake) | So Explore has something real to find in fake mode; documented so nobody mistakes it for science |
| 2026-11-30 | ActivityMerge v2 folds duplicate recordings of one session | Likely cause of the ride that wouldn't leave the Timeline after "No": a second copy of the same ride |
| 2026-11-30 | The installed build is a release build (R8, profile installer) signed with the debug key | Debug Compose is several times slower; same key keeps OAuth and in-place updates working |
| 2026-11-30 | Entrance cascade capped at ~210 ms and not replayed on revisits | Felt sluggish; content should be there when you come back |
| 2026-11-30 | Today recomputes when the date changes, not every minute | It rebuilt every query once a minute |
| 2026-11-30 | Calendar read live from CalendarContract; titles never copied into Kinetic's database | Least data: only your corrections (normalised title → category) are stored, encrypted |
| 2026-11-30 | READ_CALENDAR only; no write permission declared at all | "Never create or change events" is enforced by the manifest, not just the code |
| 2026-11-30 | Classification is rules, then attendees, then other; AI classification deferred to Phase 6 | Gemini Nano setup lands with food photos; corrections already win and are remembered |
| 2026-11-30 | Bedtime counts back from tomorrow's first event before 13:00 (60/90 min prep, 15 min to fall asleep) | Simple, explainable; falls back to your usual wake time |
| 2026-11-30 | Event heart rate is compared with that day's resting HR, sport and workouts excluded | A pattern view with sample sizes, explicitly not a stress score |
| 2026-11-30 | Fake mode has a sample calendar that matches the fake band data | Makes the brief and the impact view demonstrable without real calendar access |
| 2026-11-30 | Database v3 adds calendar_rule (auto-migration, tested from v1) | Additive |
| 2026-11-30 | IFCT 2017 and INDB are not bundled | IFCT is "all rights reserved" by ICMR-NIN; INDB has no licence file and its README says its IFCT inputs must be requested from NIN |
| 2026-11-30 | Starter table of approximate values, plus your saved dishes, plus Open Food Facts barcodes | Licence-clean; honest labelling ("approximate", ranges); improves with every correction |
| 2026-11-30 | Gemini Nano via ML Kit GenAI Prompt API 1.0.0-beta4, free-text JSON reply parsed leniently | Structured output is alpha; a parser that never throws is safer; on device only |
| 2026-11-30 | No cloud vision model at all | PROMPT allows one only off by default with your key; not needed while Nano works on the Pixel 10 |
| 2026-11-30 | Barcode lookup off by default; sends only the digits, generic User-Agent | OFF asks for an app User-Agent; no personal details sent |
| 2026-11-30 | Barcode scanning via Google code scanner (Play services UI) | No camera permission needed in Kinetic |
| 2026-11-30 | Meal photos copied into app-private storage; deletable per meal or all at once | "Photos stay in app storage, deletable" |
| 2026-11-30 | Database v4: meal_item, saved_dish, meal_photo (auto-migration, tested from v1) | Additive |
| 2026-11-30 | Experiments are baseline-then-intervention, starting tomorrow, with daily yes/no adherence | Simplest honest N-of-1 design; adherence makes "I mostly did it" visible |
| 2026-11-30 | Results report the difference with a 95 % CI and need ≥ 70 % adherence and ≥ 5 days each side | Size and uncertainty matter more than a p-value; low adherence can't produce a "clear" verdict |
| 2026-11-30 | Prior-day load is controlled via partial Spearman on relationship detail | PROMPT asks to control for prior load; doing it per finding keeps the main run fast |
| 2026-11-30 | Insights stay templated; on-device rephrasing not enabled; number-preservation guard and banned list added | The templates are already plain; the guard makes later rephrasing safe |
| 2026-11-30 | Database v5: experiment, experiment_day (auto-migration, tested from v1) | Additive |
| 2026-11-30 | Live HR uses the standard BLE Heart Rate Service, only while the screen is open | No background service or extra permission; works with any HR strap if the band doesn't share |
| 2026-11-30 | Live sessions are saved as activity logs with a summary note; raw beats aren't stored | Keeps the data model unchanged; the summary is what's useful afterwards |
| 2026-11-30 | Export is a plain zip (CSV + JSON); backup is passphrase-encrypted | Export is for you to open elsewhere; backup is for keeping, so it is encrypted |
| 2026-11-30 | The raw API page cache is excluded from export and backup | Megabytes per row, rebuilt by the next sync; every normalised record is included |
| 2026-11-30 | Widget built with RemoteViews, not Glance | No new dependency for two numbers |
| 2026-11-30 | Widget numbers cached in app-private preferences outside the encrypted database | The widget must draw without opening the database; only two numbers and a time |
| 2026-11-30 | Shortcut and tile intents may only open an allow-listed set of routes | The activity is exported; arbitrary routes from intents aren't accepted |
| 2026-11-30 | Design system v3 "Noir": near-black canvas, hairline-edged flat surfaces, champagne as the single brand accent, small-caps eyebrows, light display figures | v2 read as "cheap": gradient-tinted cards, toy-like button lip, text-glyph back arrows, no icon |
| 2026-11-30 | Rides marked "not a ride" leave the Log list at once, with a 6 s undo bar; "Show hidden" restores them for review | Keeping a greyed row with Undo looked like the action had failed |
| 2026-11-30 | First-run tour (3 pages) and a Guide screen (? on Today; Data tab) with direct links and one-tap widget/tile adding | Features were hard to find (e.g. the Live HR tile) |
| 2026-11-30 | Widget has two responsive sizes (ring; ring plus 4 stats with deltas), ring drawn as a bitmap | More informative without a new dependency |
| 2026-11-30 | Adaptive launcher icon with monochrome layer; dark splash theme | No icon existed; avoids a white flash on launch |
| 2026-12-03 | Record uses location only while recording (foreground service, type location); no background location | Least privilege and battery; "Day in motion" is built from data Kinetic already has |
| 2026-12-03 | Routes drawn on the phone without map tiles | A tile server would learn where you run; the route shape, colours and markers carry the story |
| 2026-12-03 | Profile stored in DataStore on the phone; estimates cite their formula and say what they need | Profile data is personal; every estimate shown as an estimate, not advice |
| 2026-12-03 | Pull to sync runs the fast pass in the foreground and queues a full sync | Fast feedback; slower types (sleep, daily vitals) still arrive |
| 2026-12-03 | SQLCipher raw key (`x'…'`) instead of PBKDF2 on the passphrase; one-time copy-verify-swap migration | The passphrase is already 256 random bits, so PBKDF2 added 1.7 s per cold open and no strength. Copying (not `PRAGMA rekey`) never touches the original until the copy is verified |
| 2026-12-03 | Lost Keystore key sets the database aside instead of deleting it | A transient Keystore error must never cost manual logs |
| 2026-12-06 | Motorcycle is a recording sport but not exercise (no kcal, not in training load) | Riding a motorcycle isn't the effort that load and energy models assume |
| 2026-12-06 | Lean angle is estimated as atan(v·ω/g) from GPS, median-filtered, shown as "est." | No IMU on the bike; the physics is right for steady corners and the label stays honest |
| 2026-12-06 | Road trips are a grouping table (trip, trip_leg); deleting a trip never deletes rides | Rides stay the source of truth; trips can be rearranged freely |
| 2026-12-06 | Share cards hide the first and last 300 m by default | A shared route shouldn't reveal home or where you stayed |
| 2026-12-06 | Live sync reaches back to the newest stored sample (max 6 h) | Watches upload in bursts; a fixed 90-min overlap skipped late uploads, which looked like a stalled heart rate |
| 2026-12-06 | Opening the app runs a live pass first; full sync only if the last is > 30 min old | The full sync on every open held the lock for minutes and blocked live data and pull to refresh |
| 2026-12-06 | Court sports analysed from heart rate only (games, breaks, recovery, fade) | That's what a wrist band can honestly see; no shot detection is claimed |
| 2026-12-06 | Weekly goal % averages goals each capped at 100 % | Beating one goal shouldn't hide missing another; individual rings still show > 100 % |
| 2026-12-06 | Training plan budgets zone minutes, redistributes what's left, caps today by Coach level | Adapts to missed days and recovery without a cloud model; transparent arithmetic |
| 2026-12-06 | Sleep profile needs 14 main sleeps in 30 days; ranges are labelled general adult guidance | Too few nights make consistency and stage shares noise; no medical claims |
| 2026-12-06 | Heart alerts: >high or <low for 10 min, excluding workouts (±), sleep and hours with 300+ steps; once per stretch | Mirrors watch-style notifications while avoiding exercise and sleep false alarms |
| 2026-12-13 | IntervalMerge v2: the best-ranked source owns a minute (band, Fit app, phone) instead of the largest value across sources | Max-of-all ran 4 % above Health Connect (4,298 vs 4,064 steps), the total other apps read; ranking mirrors the order set in Health Connect |
