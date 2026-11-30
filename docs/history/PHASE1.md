# Phase 1: data layer and Data health screen

## What was built

- **Sync engine** (`data-health`): incremental sync for all 25 data types, then a resumable backfill that
  walks backwards in 30-day chunks and stops after 120 empty days or 3 years.
  - Overlap windows: sessions and daily data 72 h, samples 6 h.
  - Idempotent upserts on natural keys.
  - Learns which filter field each data type accepts and remembers it.
  - Marks a session deleted when it disappears remotely; only checked where the window was fully fetched, with a 24 h margin.
  - Retries 429/5xx with 1, 2, 4, 8 s backoff. A 401/403 stops the sync and shows "sign-in needed".
- **Encrypted storage** (`data-local`):
  - Room on SQLCipher. The key is random and wrapped by Android Keystore.
  - Tiered retention: heart rate at full detail for 90 days, then per-minute aggregates. Raw API pages are deleted after 3 days.
- **Fake-data mode:** a generator shaped like the real API, with gaps (charging hour, missing days and nights) and illness periods.
  It uses a separate database.
- **Data health screen** (System tab):
  - Sign-in state and the estimated Testing-mode expiry.
  - Last sync, Sync now, and the fake-data switch.
  - Band-not-worn gaps in the last 24 h.
  - Storage used.
  - Per data type: status (OK / STALE / ERROR / NO DATA / PENDING / UNSUPPORTED), record count, age of the newest point, and a 7-day coverage strip.
    Tap a row for the learned filter, backfill progress, the last error, and whether the payload shape was verified.
- The other tabs (Today, Timeline, Explore, Log) are placeholders until Phase 2.

## Test results (2026-11-30)

44 unit tests, 0 failures: core-model 7, analytics 6, data-health 18, data-local 4 (Robolectric + Room),
feature-system 9. `:app:assembleDebug` builds.

Verified on the Pixel over adb:
- The app starts with no crash.
- The sync worker runs.
- `kinetic.db` is encrypted: its header is random bytes, not `SQLite format 3`.
- The Keystore-wrapped key exists in `no_backup/`.

**Not yet verified:**
- **Real sign-in in this app.** The Google consent screen opens and then fails, because the Cloud project has no
  Android OAuth client for package `dev.kinetic.app` yet. The probe's client covers `dev.kinetic.probe` only.
- Real-data sync of heart rate, HRV, SpO2 and other types whose filters and fields were never seen live. They will show
  ERROR or UNSUPPORTED with the exact API message until confirmed.
- SQLCipher is not covered by unit tests. The tests use plain Room; encryption was checked on the device only.

## Pixel checks

1. Open **Kinetic**. The System tab opens first.
2. **Fake mode:** turn on *Fake data*.
   - A yellow banner appears.
   - After about 10–30 s most rows say OK. Heart rate has about 7 days at 60 s resolution.
   - Exercise shows MOTORCYCLE and BADMINTON sessions.
   - Floors and other types the fake does not produce say NO DATA, not 0.
   - The band-worn card lists the 18:00–19:00 charging gap.
3. Tap a row such as `exercise`. The filter should read `interval.civil_start_time`.
4. Turn fake mode off. The real database is separate, so nothing from fake mode appears.
5. **Real sign-in:** possible once the OAuth client exists (see below). Tap *Sign in* and consent. Rows then fill
   from Google Health; backfill continues in 30-day chunks on each sync.
