# Metrics

Every number in Kinetic comes from deterministic, unit-tested code in `analytics` (pure Kotlin) or
`feature-today/TodayModel` (pure). Each entry lists its formula, inputs, basis, minimum data, confidence and
version. When a version changes, history is recomputed. Results are computed on read, so nothing stale is stored.

## Baseline v1 (`Baseline.kt`)
- **Formula:** median and robust σ = 1.4826 × MAD of the previous 60 days, excluding the day itself.
  σ is floored at max(1e-6, 1% of |median|).
- **Inputs:** any daily series. Missing days are skipped, never treated as 0.
- **Minimum data:** 14 days with values; until then the UI says "baseline building n/14".
- **Basis:** standard robust statistics. MAD is used instead of SD so one illness week does not move the baseline.

## Recovery v1 (`Recovery.kt`) — my own heuristic
- **Inputs, direction and weight:**

  | Input | Direction | Weight |
  |---|---|---|
  | ln HRV (daily-heart-rate-variability) | higher is better | 1.5 |
  | Resting HR (daily-resting-heart-rate) | lower is better | 1.25 |
  | Sleep minutes (main sleep, `summary.minutesAsleep`) | higher is better | 1.0 |
  | Respiratory rate (daily-respiratory-rate) | lower is better | 0.75 |
  | Skin temperature deviation (daily-sleep-temperature-derivations) | lower is better | 0.75 |

- **Formula:**
  1. For each input, z = (today − baseline median) ÷ baseline σ.
  2. Multiply by the direction sign and clamp to ±3.
  3. Take the weighted mean of the signed values.
  4. Score = round(Φ(mean) × 100), clamped to 1–99. A score of 50 means exactly at baseline.
- **Minimum data:** at least 2 inputs with a ready baseline. Fewer than 3 inputs is shown as "low confidence".
  Missing inputs are listed on screen.
- **Bands:** ≥ 67 above baseline; 34–66 around baseline; ≤ 33 below baseline.
- **Basis:** the HRV part follows ln rMSSD compared against a rolling personal baseline (Plews et al., 2012,
  *Eur J Appl Physiol*). Combining several signals and the weights are my own heuristic, not validated.
  Not a medical measure.
- **Normal CDF:** Abramowitz–Stegun 7.1.26 approximation, error < 1.5e-7, with tested values.

## Sleep v1 (`Sleep.kt`)
- **Minutes asleep:** Google's `summary.minutesAsleep` (verified live field). If that is absent, the sum of
  non-AWAKE stages; if there are no stages either, time in bed. The source is shown on screen.
- **Efficiency:** asleep ÷ time in bed.
- **Awakenings:** the number of AWAKE stages.
- **Need:** the median main-sleep duration over the previous 60 nights, with a floor of 7 h. Needs 14 nights.
  This is my own heuristic.
- **7-day debt:** Σ max(0, need − asleep), counted only over nights that have data.

## Day trace v1 (`DayTrace.kt`)
- Sessions are clipped to the local day and assigned a lane:
  - sleep → SLEEP
  - MOTORCYCLE/DRIVING → RIDE
  - nutrition → FOOD
  - everything else → ACTIVITY
- A session counts as "auto-detected" when its source recording method is not MANUAL.

## ActivityMerge v1 (`analytics/Activities.kt`)
Combines band-detected exercise sessions, logs Kinetic wrote to Google Health, and local-only logs:
1. A local log whose stored remote name matches a session is that session ("Logged by you").
2. Otherwise, a local log merges with the session it overlaps most, when **overlap ≥ 50 % of the shorter one** and
   the session's type is the same category (racket, ride, cardio, strength, walk, mind) or generic (Sport, Workout,
   Racket sports, Other, …). Each session merges at most once; the best overlaps are paired first.
   The merged entry takes **times and heart-rate figures from the band** and **type, effort and notes from you**.
3. Your local notes can relabel a detected session or reject it ("not a ride"). Auto-detected rides stay
   "needs confirming" until you answer.
Tested in `ActivitiesTest` (merge, thresholds, incompatible types, self-written records, greedy pairing, ride verdicts).

## Activity load v1 (`ActivityLoad`)
Edwards' summated heart-rate-zone method (Edwards, *The Heart Rate Monitor Book*, 1993), personalised:
- Heart-rate reserve (HRR) = (HR − resting) / (max − resting).
  - Resting is the median of your last 60 days of daily resting HR, and needs at least 7 days.
  - Max is the highest heart rate in your last 180 days.
- Minutes at 50–60 / 60–70 / 70–80 / 80–90 / ≥ 90 % HRR are weighted 1 / 2 / 3 / 4 / 5 and summed.
- Each reading counts until the next one, capped at 2 minutes, so gaps where the band wasn't worn don't inflate it.
- No result when there are fewer than 2 readings, resting or max HR is unknown, or max is less than resting + 20 bpm.
- The score describes effort. It isn't a medical measure, and it's only as good as your recorded max.

## Planned (Phase 4)
7:28-day load (from Activity load v1), sleep regularity and social jetlag, night HR dip, HR recovery, sedentary stress
proxy, multi-vital drift flag, change points, weekday effects, personal records.
