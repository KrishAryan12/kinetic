# Changelog

All notable changes to Kinetic. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

## [0.14.2] - 2026-12-13
### Fixed
- **Steps and distance ran high.** When the band and the phone both counted a minute, Kinetic kept the larger reading,
  which put totals about 4 % above Health Connect (what other apps read). The band now owns a minute; the Fit app and
  the phone's counter only fill minutes the band has no record for (IntervalMerge v2).
  A zero from the band counts as no data, as in Health Connect, so the phone can fill that minute.
- **"Sign in again" with no prompt.** Google can reject a stored access token while your sign-in is still fine. Kinetic
  took that as a sign-in problem and showed a message with nothing to tap; the next pull worked. It now drops the
  rejected token and retries once on its own, and only asks you to sign in if the retry is rejected too.

## [0.14.1] - 2026-12-09
### Fixed
- **Sign in again from pull to refresh**: when Google Health's grant has expired (Testing-mode grants last about 7 days),
  pulling to refresh now reopens Google's sign-in sheet, including after it was dismissed once. The old message pointed
  to a menu that doesn't exist.

## [0.14.0] - 2026-12-06
### Added
- **Weekly goals with percentages** on Today: zone minutes (150 a week), exercise days (5), steps (your daily goal
  × 7), nights of enough sleep, and today's active hours (9 of 9:00–17:59 with 250+ steps). One overall
  percentage for the week, rings that lap past 100 %, whether you're on pace, and the one thing that closes the gap.
- **Training plan** (Your week): a Monday-to-Sunday plan in zone minutes that adapts. The weekly target follows the
  last two weeks (up 10 % when you hit it), missed minutes move into the days left, today is capped by recovery
  (a hard day on a low-recovery morning moves later), and sessions name the sports you actually do.
- **Sleep profile**: your last 30 days. Chronotype from the middle of your sleep, time asleep, nights of 7 h+,
  usual bed and wake times, bedtime and wake consistency, deep and REM share, efficiency, awakenings, weekend
  shift, naps and resting heart rate, each against a typical adult range and last month, plus what stands out.
- **Heart rate alerts**: a notification when heart rate stays above 120 or below 40 bpm (adjustable) for 10 minutes
  while you're not exercising, asleep or walking about. Checked on the phone after each sync. A notice, not a
  diagnosis. Settings in Reports & your data.

## [0.13.0] - 2026-12-06
### Added
- **Motorcycle** in Record: big live speed, top and average speed, altitude and climb, a 4-second speed window and
  1 to 500 km efforts. Not counted as exercise (no calories). "Ride" is now labelled "Cycle".
- **Change a recording's sport** from its page ("Recorded as"). Speeds, efforts, records and the title follow.
- **Rider stats** for cycle and motorcycle rides: top and moving speed, stops, longest non-stop stretch, estimated
  lean angle (left and right, from speed and turn rate, shown as an estimate), corners, twistiness, highest and
  lowest point, steepest climb, descent, and time in speed bands.
- **Road trips**: group rides across days. Start a trip and every ride you record joins it, or add older rides
  from their page. A trip shows one map with a colour per day, totals and records (top speed and on which day,
  longest day, farthest from the start, total climb, highest point), a whole-trip elevation profile, time at speed,
  and each day with its rides. Deleting a trip never deletes a ride.
- **Share**: a Story, Post or transparent Sticker image of a ride or a whole trip, a text summary for WhatsApp, and
  GPX export. The first and last 300 m are hidden by default so a card doesn't show where you live or stayed.
- **Badminton and other court sports**: games and breaks found from heart rate, playing share, intensity per
  game, recovery in the first minute of each break, late-vs-early drift, peak fade, and what to work on. Shots and
  footwork aren't visible to a wrist band, and the page says so.
### Fixed
- **Pull to sync** no longer says it can't reach Google Health while another sync is running: it waits for it (up
  to 45 s), and only says so when every type actually failed.
- **Live heart rate stalls**: each live pass now reaches back to the newest stored reading (up to 6 h), so readings
  the watch uploads late are no longer skipped.
- **Opening the app** fetches fresh readings first and starts the slow full sync only when the last one is over 30
  minutes old (it used to run on every open and hold the sync lock for minutes).
- **Battery and an ANR on Today**: pulsing dots and the live route redrew the whole screen every frame. They now
  animate only while active and only in the draw step.

## [0.12.1] - 2026-12-03
### Changed
- **Faster database open**: about 1.7 s → about 0.1 s. The encrypted database now uses its 256-bit random key
  directly instead of running it through PBKDF2. Same AES-256 encryption. Existing databases are moved over once:
  copied under the new key, checked (integrity, schema version, every table's row count), and only then swapped in.
  The old file is kept until the next launch opens the new one. Any failure leaves the old file in use. The copy
  also compacts the file.
### Fixed
- If the Keystore key ever can't unwrap the database key, the database is now retried and then set aside instead
  of deleted.

## [0.12.0] - 2026-12-03
### Added
- **Record**: run, walk, hike or ride with GPS. Live distance, pace or speed, moving time, climb and heart rate; a
  live route; auto-pause; a notification with pause and resume; hold to finish; crash-safe drafts every 15 s that
  you can resume or save after the app is killed. Saved as an activity with its route.
- **Routes on activities**: the route drawn on the phone (no map service sees where you went), coloured by pace,
  elevation or heart-rate zone, with a draw-on animation; km splits with bars, climb and heart rate; an elevation
  and heart-rate profile; best efforts (400 m to marathon) with personal-record medals.
- **Day in motion**: your whole day as one animated 24-hour dial. Heart rate every 5 minutes coloured by zone,
  sleep stages, workouts, meals and steps per hour. Drag around the ring to scrub; the centre shows that moment.
  Below: time in zones, the day's routes, and moments (woke up, workouts, peak heart rate, busiest hour, step goal,
  longest still stretch). A card on Today opens it; page back through earlier days.
- **Trends**: every metric in Day, Week, Month, 6-month and Year views with paging, change vs the previous period,
  total, best and lowest day, and coverage. New metrics: distance, calories burned, zone minutes, floors.
- **Pull to sync** on Today, Timeline, Explore and Log, with a result line; Today shows when a sync is running.
- **Profile**: Google Health connection status and your details (birth year, sex, height, weight, goal weight,
  optional max and resting heart rate). Kinetic uses them for BMI and healthy-weight range, resting energy,
  max heart rate and zones everywhere, VO₂max and fitness age, water, protein and sleep targets, and energy for
  recorded activities. Stored on the phone only.
### Changed
- Today's quick actions: Record replaces Sync (pull down to sync instead).
- The database opens off the main thread and logs how long key unwrapping and opening take.

## [0.11.0] - 2026-12-03
### Added
- **Coach** on Today: the day's intensity (Recover, Easy, Steady, Go) from recovery, body signals, sleep debt and
  training load, with live active-zone-minute progress toward the day's band, the reasons behind it, and tonight's
  lights-out time from your usual wake time, sleep need and debt.
- **Body signals:** resting HR, HRV, breathing rate and skin temperature compared with your own 60-day baseline; two
  or more off together is flagged and caps the day at Steady. An observation, never a diagnosis.
- **Your week:** last week's highlights and biggest changes on Today, Monday to Wednesday.
- **Your meals:** the last two weeks of meals as photo cards on the food screen; tap one to log it again.
### Fixed
- **Widget showing no data and needing several refreshes.** The refresh button now syncs inside the tap instead of
  queueing a job that Android could hold for an hour, repeated taps no longer cancel each other, a failed build no
  longer overwrites the last good snapshot with an empty one, and the widget builds from two days of data instead
  of 75.
- **Background sync timing out**, which led Android to restrict the app: the minute-by-minute pass re-fetched 6 hours
  of heart rate each time; it now re-fetches 90 minutes (the hourly sync keeps the 6-hour net). Live passes no longer
  queue behind a full sync, every pass is time-boxed, and token and network waits are bounded.
- **Widget build timing out.** The "highest heart rate in 180 days" query scanned months of samples and, as a live
  query, re-ran after every sync write, holding up the widget and every screen that used it. It now runs at most
  every 6 hours, off the critical path. The widget also opens the database itself instead of waiting for a sync to.
- **Background sync on Android 15+.** Ordinary background jobs have no network and are held while the phone is
  warm, so periodic jobs now just start an expedited sync, which keeps network access. The widget's refresh button
  and "Sync now" use expedited work too.
- **Recovery screen showed "No data yet".** It built its own copy of Today's 75-day pipeline; every screen now shares
  one, so Recovery opens instantly, and it says "Working out…" instead of "No data" while loading.

## [0.10.0] - 2026-12-01
### Fixed
- **Steps were roughly doubled.** Daily totals summed every source (phone and band) for the same minutes. Steps and
  distance now go through IntervalMerge v1, which spreads each record across its minutes and keeps the highest source
  per minute, so overlapping sources count once. Applies to Today, metric detail, Explore, reports and the widget.
- The widget only refreshed while Today was on screen. It is now rebuilt from the database after every sync.
- The widget showed "Can't load widget": its dividers used a view class home-screen widgets don't allow.
- Sluggishness after a sync: each one-minute live sync re-merged months of step records. Daily totals are now cached
  per day and only re-merged when that day's data changes.
- The back swipe shrank the screen over the previous one. It now slides the screen away with your finger, opaque,
  with the previous screen beneath.
### Added
- **Heart now** on Today: the latest synced heart rate, its age, a label against your resting rate, today's range and
  the last three hours as a trace. **Energy** card: food in vs energy out, with the balance so far.
- Live HR shows the latest synced reading whenever the band isn't streaming over Bluetooth.
- Live data: a one-minute pulse for heart rate, steps, distance, calories and zone minutes while Kinetic is open, and
  a 15-minute background sync.
- Widget v2 in three sizes: steps ring against your goal, heart now with a 3-hour spark and a refresh button,
  recovery, sleep, HRV and energy.
- **Food v2:** the on-device model now weighs each portion with size cues and estimates calories and macros. Known
  dishes still use the table; anything else becomes an "On-device AI estimate" item with a wider range instead of a
  question. Starter table grows to about 130 dishes. One-tap ½×, 1×, 1½×, 2× portions and a scanning view.
- **Relations v2:** weekday-adjusted and detrended, must replicate in both halves of your history, and comes with an
  80 % bootstrap range on the effect. Explore cards lead with the effect and its range.
- Daily step goal setting.
- Steps, latest heart rate and calories burned at a glance on Today, above the fold.
- Brand intro on cold start, depth transitions between screens, fade-through between tabs, predictive back.
### Changed
- **Noir v4 palette:** one champagne accent and quiet tonal data colours instead of a different hue per metric.
  Quick actions, Live zones and charts use the accent and neutrals.
- Repository reorganised into `core/`, `data/`, `feature/`, `docs/` and `tools/`. Gradle project paths are unchanged.
- README with an inline launch film, licence, contributing guide, security policy, issue and pull request templates,
  and CI.

## [0.9.0] - 2026-11-30
### Added
- **Noir** design system: near-black surfaces, a champagne accent, hairlines and jewel-tone data colours.
- App icon (adaptive and monochrome) and a larger home-screen widget with four stats and their deltas.
- Guide and a three-page first-run tour, with one-tap buttons to add the widget and the Live HR tile.
### Fixed
- Rejecting an auto-detected ride now removes it from the timeline instead of leaving a greyed-out undo.

## [0.8.0] - 2026-11-30
### Added
- Live heart rate over Bluetooth, with heart-rate-reserve zones and artefact-safe RMSSD.
- Home-screen widget, Live HR Quick Settings tile and launcher shortcuts.
- CSV and JSON export, encrypted backup and restore, weekly and monthly reports, and a one-page PDF summary.
- N-of-1 experiments, prior-load control on links, and a guard on insight wording (Phase 7).
- Food from a photo (on-device Gemini Nano), a barcode (Open Food Facts) or text, plus saved dishes (Phase 6).
- Calendar context and the morning brief (Phase 5).
- Explore: relations engine, trends, records and training load (Phase 4).
- Logging, tags, activity merge, badminton, ride confirmation and Health write-back (Phase 3).
- Today, Timeline, metric detail, sleep and recovery screens, with baselines and Recovery v1 (Phase 2).
- Google Health sync, the encrypted local store and the Data health screen (Phase 1).
- Feasibility probe for the API, the band and the on-device model (Phase 0).

[Unreleased]: ../../compare/21c7f77...HEAD
[0.9.0]: ../../commit/21c7f77
[0.8.0]: ../../commit/2d844e2
