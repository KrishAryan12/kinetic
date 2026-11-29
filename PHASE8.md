# Phase 8: Live, reports, your data, home screen

## What to look at
1. **Log → Live heart rate.**
   - Tap "Find my band". Kinetic asks for Nearby devices the first time, then lists devices that advertise the
     standard heart-rate service (0x180D). Tap yours.
   - You get a big live number coloured by zone and a two-minute trace. "Start session" adds time in each zone,
     average, peak and RMSSD (when the band sends beat-to-beat intervals).
   - The phone buzzes once when you enter zone 5, and the screen stays on during a session.
   - Saving makes an activity log (badminton or other) with the summary in its notes.
   - Nothing runs once you leave the screen.
2. **System → Reports, export & backup.**
   - Last week and last month ("release notes") compared with the period before, with highlights. Save them as a
     PDF.
   - Export every record as CSV and JSON (zip).
   - Encrypted backup and restore with a passphrase.
   - Delete all meal photos.
3. **Home screen widget** "Kinetic" (3×2): recovery and last night's sleep, updated whenever Today is open.
4. **Quick Settings tile** "Live HR": edit your Quick Settings tiles and drag it in. It opens Live.
5. **App shortcuts** (long-press the icon): Log a meal, Log badminton, Live heart rate.

## Methods
- **Live v1 zones:** heart-rate reserve from your own resting and max HR. Z1 < 60 %, Z2 60–70, Z3 70–80, Z4 80–90,
  Z5 ≥ 90 %.
  - Time accrues to the previous reading's zone, with each gap capped at 5 s.
  - RMSSD only skips pairs that touch an artefact (outside 300–2000 ms, or a jump over 20 %), so beats on either
    side of a gap are never joined.
- **Backup v1:** PBKDF2-HMAC-SHA256 (310,000 iterations) → AES-256-GCM.
  - The cache of raw API pages isn't included; the next sync rebuilds it.
  - Restore replaces everything in one transaction. A wrong passphrase fails before anything changes.
- **Reports v1:** means for the period vs the period before. Signals with fewer than 3 days of data are left out.

## Privacy notes
- The export zip is **not** encrypted; the screen says so. Backups are encrypted.
- The widget's numbers (recovery, sleep minutes, time) live in a small app-private preferences file outside the
  encrypted database, so the widget can draw. Fake data never reaches it.
- Shortcuts and the tile can only open a fixed list of screens. Tested in `RouteTest`.
- Bluetooth scanning uses `neverForLocation`. Kinetic asks no location permission.

## Tested
- 144 unit tests in total. New ones cover:
  - Heart-rate packet parsing: 8- and 16-bit HR, contact, energy, RR, garbage input.
  - RMSSD with an artefact.
  - Live zones and time-in-zone gap capping.
  - Reports: periods, week vs week, silence under 3 days.
  - Backup round trip: export contents, wrong passphrase rejected, identical row counts after restore,
    RFC 4180 CSV quoting.
  - Route allow-list.

## Not tested
- **On the phone:** BLE with the Fitbit Air, the widget, the tile, the shortcuts, the PDF, and the system file
  pickers for export, backup and restore.
- **Whether the Fitbit Air advertises the standard heart-rate service:** many Fitbit devices don't. If no device
  appears, Live simply has nothing to connect to. A chest strap works.
