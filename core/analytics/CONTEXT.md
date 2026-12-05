# core/analytics: every calculation

**Owns:** all scores, models and detectors, as pure functions over plain data. Main groups:

| Area | Files |
|---|---|
| Baselines, recovery, sleep, load | `Baseline.kt`, `Recovery.kt`, `Sleep.kt`, `SleepProfile.kt`, `Derived.kt` |
| Day and timeline | `DayTrace.kt`, `DayMotion.kt`, `IntervalMerge.kt`, `Coverage.kt`, `Retention.kt` |
| Coaching and goals | `Coach.kt`, `Goals.kt`, `FitnessPlan.kt`, `HeartAlerts.kt`, `Insights.kt`, `Reports.kt` |
| Activities | `Activities.kt`, `Body.kt`, `Court.kt`, `Live.kt` |
| Routes | `Track.kt` (sports, GPS filter, splits, efforts), `Ride.kt`, `Trip.kt` |
| Explore and experiments | `Explore.kt`, `Stats.kt`, `Experiments.kt`, `Calendar.kt` |
| Food | `Food.kt`, `StarterFoods.kt` |

**May depend on:** `:core-model` only. No Android, no I/O, no clocks: callers pass time and zone in.

**Rules:**
- Deterministic and unit tested; one test file per area in `src/test`.
- A formula change bumps that metric's version and entry in [docs/METRICS.md](../../docs/METRICS.md) and adds a
  row to [docs/DECISIONS.md](../../docs/DECISIONS.md).
- Missing input gives null, never zero. Wording shown to people makes no medical claims.

**Check:** `./gradlew :analytics:test`
