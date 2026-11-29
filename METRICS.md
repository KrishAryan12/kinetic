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

## Planned (Phase 4)
TRIMP strain and 7:28-day load, sleep regularity and social jetlag, night HR dip, HR recovery, sedentary stress
proxy, multi-vital drift flag, change points, weekday effects, personal records.
