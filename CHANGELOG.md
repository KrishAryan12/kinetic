# Changelog

All notable changes to Kinetic. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]
### Changed
- Repository reorganised into `core/`, `data/`, `feature/`, `docs/` and `tools/`. Gradle project paths are unchanged.
### Added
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
