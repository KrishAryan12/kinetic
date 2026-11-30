# Changelog

All notable changes to Kinetic. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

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
