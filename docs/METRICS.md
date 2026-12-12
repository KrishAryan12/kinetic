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

## ActivityMerge v2 (`analytics/Activities.kt`)
Combines band-detected exercise sessions, logs Kinetic wrote to Google Health, and local-only logs:
1. A local log whose stored remote name matches a session is that session ("Logged by you").
2. Otherwise, a local log merges with the session it overlaps most, when **overlap ≥ 50 % of the shorter one** and
   the session's type is the same category (racket, ride, cardio, strength, walk, mind) or generic (Sport, Workout,
   Racket sports, Other, …). Each session merges at most once; the best overlaps are paired first.
   The merged entry takes **times and heart-rate figures from the band** and **type, effort and notes from you**.
3. Your local notes can relabel a detected session or reject it ("not a ride"). Auto-detected rides stay
   "needs confirming" until you answer.
0. (v2) Before matching, band sessions that overlap ≥ 50 % and share a category (or one is generic) are treated as one
   session recorded twice, for example by band and phone. The longer one is kept, and a note on any copy (for
   example "not a ride") applies to it. Kinetic's own written-back records are never folded.
Tested in `ActivitiesTest` (duplicate recordings, merge, thresholds, incompatible types, self-written records, greedy pairing, ride verdicts).

## Activity load v1 (`ActivityLoad`)
Edwards' summated heart-rate-zone method (Edwards, *The Heart Rate Monitor Book*, 1993), personalised:
- Heart-rate reserve (HRR) = (HR − resting) / (max − resting).
  - Resting is the median of your last 60 days of daily resting HR, and needs at least 7 days.
  - Max is the highest heart rate in your last 180 days.
- Minutes at 50–60 / 60–70 / 70–80 / 80–90 / ≥ 90 % HRR are weighted 1 / 2 / 3 / 4 / 5 and summed.
- Each reading counts until the next one, capped at 2 minutes, so gaps where the band wasn't worn don't inflate it.
- No result when there are fewer than 2 readings, resting or max HR is unknown, or max is less than resting + 20 bpm.
- The score describes effort. It isn't a medical measure, and it's only as good as your recorded max.

## Relations engine v1 (`analytics/Explore.kt`, `Stats.kt`)
Finds relationships between every pair of daily signals (up to 120 days):
- **Day matrix.** One row per local day, built from these signals:
  - Vitals: recovery, HRV, resting HR, breathing, temperature, SpO2.
  - Sleep (assigned to the wake day): asleep, efficiency, deep, REM, awake, awakenings.
  - Timing: bedtime, wake time, midpoint.
  - Activity: steps, exercise minutes, TRIMP load, badminton minutes, ride minutes.
  - Food and water: water, meals, kcal, last meal.
  - One 0/1 column per tag, plus calendar features from Phase 5.

  A signal needs at least 7 days with a value. Missing days stay missing.
- **Pairs.** Every ordered pair is tested at lags 0-7 days, with these exceptions:
  - Lag 0 isn't tested for a morning outcome against a same-day activity cause, because the order would be wrong.
  - Pairs where one value is derived from the other are skipped (exercise minutes and load, bedtime and midpoint).
  - Two parts of the same night aren't compared with each other at lag 0, since that is structure rather than a finding.
- **Weekday adjustment.** Each value has its weekday mean subtracted before testing. The exception is when the
  cause is mostly explained by weekday (R² > 0.6, such as badminton every Mon/Wed/Fri). Then the raw values are
  used and the result is labelled "tied to weekday".
- **Test.** Spearman rho on pairs present on both days, with n ≥ 14. The p-value comes from the t approximation,
  t = rho·sqrt((n-2)/(1-rho²)), using the regularised incomplete beta.
- **Multiple testing.** Benjamini-Hochberg q-values are computed across every pair and lag tested in one run.
  - Clear when q < 0.05 and |rho| ≥ 0.3; solid when q < 0.01 and n ≥ 28; otherwise unclear.
  - Strength: |rho| < 0.3 is weak, < 0.5 moderate, otherwise strong.
- **Effect size.** The outcome is averaged on the cause's bottom third and top third of days (without vs with, for
  tags). The sentence is templated from these numbers.
- **Findings.** Clear, non-weak results, one per pair (the best lag), ranked by |rho|. Day-to-next-morning links
  get a bonus. At most 2 findings per cause and 2 per outcome, and at most 8 in total.
- Correlation isn't causation, and every screen says so.

Tested in `ExploreTest`:
- Ranks with ties, Spearman reference values, Student-t p vs tables, lgamma, BH reference q-values.
- A planted lagged effect is found at the right lag; pure noise gives no findings.
- Tag sentence, weekday adjustment, skipped pairs.

On 120 days of fake data, `RepositoryFakeDataTest` finds the planted demo effects. Badminton the day before is
followed by resting HR +2.5 bpm and HRV -5 ms the next morning. The run takes about 0.6 s on a laptop JVM.

## Relations engine v2 (`Relations.focused`): the findings on Explore and in reports

v1 (above) still powers the Links browser. v2 decides what is shown as a finding, because v1's 12,000-odd tests at
lags up to 7 days let slow trends and chance through:

- **Focused family.** Causes are things you do (activity, food and water, tags, calendar, bedtime, last night's sleep).
  Outcomes are how you recover and sleep (recovery, HRV, resting HR, breathing, sleep, efficiency, deep, REM,
  awakenings). Lags are plausible ones only: day -> next one or two mornings, bedtime -> that night or the next.
  That is roughly 30x fewer tests, so Benjamini-Hochberg keeps real effects.
- **Detrending.** After the weekday adjustment, each value has the median of its +-10 neighbouring days subtracted.
  Two series that merely drift together (fitness building, a season changing) no longer look linked.
- **Split-half replication.** rho is recomputed on the first and second halves of the paired days. A finding must have
  the same sign and |rho| >= 0.15 in both halves; otherwise it is at most "suggestive" and never shown as a finding.
- **Effect with a range.** The high-third minus low-third difference (yes minus no for tags) gets an 80 % percentile
  bootstrap interval (400 resamples, seeded, so it is the same every run). Findings need an interval that excludes
  zero. Shown as, for example, "HRV -8 ms (-12 to -4)".

Tested in `RelationsV2Test`: a planted next-morning effect is found and replicated with a negative range, and two
series sharing only a trend (v1 calls it solid) produce no v2 finding.

## IntervalMerge v2 (`analytics/IntervalMerge.kt`): steps and distance totals

Google Health stores one record stream per source. When the phone and the band both count steps, their records
overlap, and a plain sum counts the same walk twice. v0.9 did exactly that (13,885 steps shown against 6,905 in Google
Health). IntervalMerge merges the sources the way Health Connect does:

1. Each source's records are split into **layers** of non-overlapping intervals. A source that re-reports a span at a
   different granularity becomes a second layer, not an addition.
2. Each layer spreads every record's value over the minutes it covers, in proportion to the overlap.
3. Each minute takes the value of its **best-ranked source** (Fitbit band, then the Fit app, then the phone's own
   counter; equal ranks take the larger value); the day total is the sum of those minutes. Range edges that cut a
   minute take a proportional share. v1 took the largest value across all sources, about 4 % above Health Connect
   (4,298 against 4,064 on 12 Dec 2026), which is what the stepathon app reads.

So a minute seen by both devices counts once, as the band saw it, and a minute only the phone saw (band off the wrist) still counts.
Local days use the offset of the record each minute came from. No records means missing, never zero.
Used for: Today steps, metric detail, Explore, reports, activity detail (steps, distance) and the widget.
Tested in `IntervalMergeTest`.

## Training load (`Load`)
- **Banister TRIMP:** minutes × HRr × 0.64·e^(1.92·HRr), where HRr is the reserve fraction at average HR. Uses the
  male coefficients because sex isn't asked (see ASSUMPTIONS).
- **ACWR:** 7-day mean daily TRIMP ÷ 28-day mean. Needs 21 days; rest days count as 0.
  - Bands: < 0.8 below usual, 0.8-1.3 in range, 1.3-1.5 high, > 1.5 well above.
  - These bands are descriptive and make no injury claims.
- **Session RPE (Foster 2001):** effort × minutes, shown on activity detail when you rate effort.

## Derived signals (`analytics/Derived.kt`)
- **Sleep Regularity Index (Phillips et al. 2017):** the chance of being in the same state (asleep or awake) at
  the same minute 24 h apart, scaled to 0-100, over the last 14 days. Needs 5 day pairs.
- **Social jetlag (Wittmann 2006):** |mean weekend sleep midpoint - mean weekday midpoint| over 4 weeks.
- **Change points:** the split with the largest Welch t statistic. At least 10 days are required on each side,
  with p < 0.001 and a shift ≥ 0.5 SD. Reported for resting HR, HRV, sleep, breathing, steps and bedtime.
- **Periods:** the last 30 days vs the 30 before, with a Welch t-test. Coloured only when p < 0.05.
- **Weekday profile:** the mean per weekday.
- **Personal records:** best values per signal, needing 14 days of data.
- **Drift flag v1:** fires when at least 3 vitals are each ≥ 1 SD from their 60-day baseline in the unfavourable
  direction on the same day. It is a "worth noticing" flag, not a diagnosis.
- **HR recovery:** the peak in the last 2 minutes of a session minus HR at +1 and +2 minutes.
- **Cardiac drift:** the second half's average HR vs the first half's, in %.
- **Night dip:** asleep vs awake average HR. The function exists but isn't shown yet.

## Insights v1 (`analytics/Insights.kt`)
Candidates in priority order: drift flag, change point in the last 21 days, load ratio outside 0.8-1.5, the top
finding, and social jetlag of 60 min or more.
- At most 3 a day. Muted types and dismissed ids are dropped first.
- Each insight states what changed, by how much, compared with what, and the confidence.
- All text is templated from numbers, and an empty list is a valid answer.
- Tested in `InsightsTest`.

## Calendar classification v1 (`analytics/Calendar.kt`)
Categories are meeting, focus work, travel, sport, social and other. An event is classified in this order:
1. **Your correction for that title.** Titles are normalised: lower case, letters only, so "Badminton w/ Rahul 2"
   and "badminton w rahul" share one correction. Stored in the encrypted database.
2. **Keyword rules** on title and location, in a fixed order: travel, sport, social, focus, meeting. Matching is on
   whole words only, so "brunch" isn't "run".
3. **Two or more other attendees:** meeting.
4. **Otherwise:** other.

On-device AI classification (PROMPT: "AI second") is deferred until Phase 6 has the Gemini Nano setup. Rules
plus your corrections cover it until then. Tested in `CalendarTest`.

## Morning brief v1 (`MorningBrief`)
- **Per upcoming sport event (at most 2):**
  - Recovery < 34: "…, recovery is low (n): consider a lighter session."
  - Recovery ≥ 67: "a good day to push."
  - Otherwise: "around your baseline."
- **Travel:** the next travel event.
- **Meetings:** if meetings total ≥ 3 h, the total and the longest free stretch of ≥ 45 min.
- **Otherwise:** events left today and the next one. With no events: "Nothing on your calendar today."
- **Bedtime:**
  - Wake target = tomorrow's first timed event before 13:00, minus 60 min prep (90 for travel). If there's no early
    event, or the event comes after your usual wake time (median of the last 14 main sleeps, needs 5), the usual
    wake time is used.
  - Bed = wake − sleep need − 15 min to fall asleep.
  - Sleep need is the same one Today uses.

## Calendar features for Explore (`CalendarFeatures`)
- Per local day:
  - Minutes of meetings, focus, travel, social and sport.
  - Event count.
  - First event start and last event end, as clock times.
- Days with no events are 0, because the calendar is known to be readable for those days. They feed the relations
  engine as the Calendar group.

## Calendar impact v1 (`CalendarImpact`, "after the fact")
- **Heart rate:** for past timed events of 10 min to 6 h, average heart rate during the event minus that day's
  resting heart rate.
  - Needs at least 5 readings in the event.
  - Time inside recorded exercise is skipped, and sport events are excluded.
  - Results are the median per category, per time of day and per recurring series (at least 4 with readings).
  - Groups of fewer than 3 are hidden, and sample sizes are always shown.
  - Not adjusted for movement or posture, and labelled as such.
- **Sleep the night after:** the mean asleep minutes after days with vs without a category, with a Welch t-test.
  Coloured only when p < 0.05.

## Coach v1 (`analytics/Coach.kt`)
Own heuristic, not medical advice. Tested in `CoachTest`.
- **Body signals:** resting HR, HRV (log scale), breathing rate and skin temperature each get a robust z against
  your 60-day baseline (median and 1.4826 × MAD, at least 14 days). A signal is "off" at ≥ 1.5 σ on its
  unfavourable side. One alone is shown; two or more is the pattern called out.
- **Level:** recovery ≥ 67 → Go, 34–66 → Steady, < 34 → Easy, no score → Steady. One step down for each of: two or
  more body signals off, sleep debt > 3 h over 7 nights, acute:chronic load ratio > 1.5 (from Explore's last run).
  Two or more signals off also caps the day at Steady. Never below Recover.
- **Target bands** (active zone minutes, Google's measure, so progress is live): Recover 0–10, Easy 10–25,
  Steady 25–45, Go 45–75.
- **Lights out** = wake − sleep need − min(debt ÷ 4, 45 min) − 15 min to fall asleep. Wake is tomorrow's first
  event when the calendar brief knows it, otherwise the median wake time of recent main sleeps (needs 3).

## Food v2 (`analytics/Food.kt`, `StarterFoods.kt`)
v2 changes from v1:
- **The photo model (Gemini Nano, on device) now also estimates** calories and protein, carbs and fat for each
  visible portion. The prompt gives size cues (26 cm plate, 150 g katori, 40 g roti) to anchor grams.
- **Order of trust:** your saved dishes, then the starter table, then the model's estimate. A dish that matches a
  table entry (score ≥ 0.5) always uses the table; the model's calories are ignored for it.
- **Estimates** become an item marked "On-device AI estimate" with spread 0.35, only if plausible: 20–1500 g and
  15–900 kcal per 100 g. Macros are kept only if 4P + 4C + 9F is within 35 % of the calories; otherwise they're
  dropped and only calories are used. Confidence shown = model confidence × 0.8. Anything that fails these checks
  is still asked about.
- **Starter table v2:** about 130 dishes (Indian home food plus common global dishes, snacks and fruit).
- **Portions:** one-tap ½×, 1×, 1½×, 2× of what the photo showed, plus the ¼-portion stepper.
- Tested in `FoodV2Test`.

v1 rules that still apply:
- **Matching** a name to a dish uses word overlap (Jaccard) plus a containment bonus over each name and its
  aliases. An exact match scores 1. A score below 0.5 means "not in your table": Kinetic asks you rather than
  guessing. Your saved dishes get +0.05, so they win ties.
- **Portion:**
  - The model's grams if they're 20–1500 g.
  - Otherwise a count × the dish's household portion ("2 rotis"), or half a portion if it says "half".
  - Otherwise one portion.
- **Calories** = kcal per 100 g × grams ÷ 100, always shown as a range kcal × (1 ± spread).
  - Spread is per dish: 0.1–0.4 for the starter table, 0.1 for your dishes, 0.05 for barcode products.
- **Confidence shown** = model confidence × match score.
- **Starter table v1:** 87 typical home-style values compiled for Kinetic. They are approximate, not lab
  measurements and not IFCT. A test checks every entry is internally consistent (4P + 4C + 9F within 25 % of
  kcal) and has a sane portion and spread.
- **Learning:** correcting an item or entering a dish saves it as yours. The model's name for it becomes an alias,
  so the next photo matches your dish.
- Tested in `FoodTest`, `OpenFoodFactsTest` and `RepositoryFakeDataTest.foodMealsSavedDishesRepeatAndPhotos`.

## N-of-1 experiments v1 (`analytics/Experiments.kt`)
- **Design:** a baseline block (7, 14 or 21 days of living as usual), then an intervention block of the same
  length. It starts tomorrow, so the decision to experiment doesn't colour the baseline.
- **Pairing:** each day is paired with the outcome on the same day, or the next morning (lag 1) for morning
  measures.
- **Adherence:** you answer "did you do it?" each intervention day. Unanswered days count as not done.
  Adherence = done ÷ intervention days so far.
- **Comparison:** baseline days vs done intervention days.
  - The difference has a 95 % Welch confidence interval. t critical is found by bisection on the Student-t
    p-value; tested against tables.
  - Clear when p < 0.05, there are at least 5 days on each side, and adherence ≥ 70 %. Below that adherence the
    result is labelled "Too few days done".
  - Verdicts: Still running / Not enough data / Too few days done / Clear improvement / Clear worsening / No clear
    change.
- Tested in `ExperimentsTest` and `RepositoryFakeDataTest.experimentLifecycle`.

## Prior-load control (`Partial`)
- For findings with a morning outcome, relationship detail also shows the partial Spearman correlation,
  controlling for the previous day's training load:
  r_xy·z = (r_xy − r_xz·r_yz) / √((1 − r_xz²)(1 − r_yz²)), on ranks.
- If |partial ρ| < 0.2 or the sign flips, the screen says load may be the real driver.
- Tested by removing a planted confounder.

## Insight text guard (`InsightText`)
- **Banned phrases:** praise filler and generic wellness advice ("great job", "stay hydrated", "listen to your
  body", …). Any insight containing one is dropped.
- **Rephrasing:** any rephrased text is used only if it keeps every number of the template and adds none.
  Otherwise the plain template is shown.
- Insights stay templated. On-device rephrasing is not switched on: the guard exists so it can be added safely.

## Live session v1 (`analytics/Live.kt`, `data-ble/HrParser`)
- **Zones:** heart-rate reserve (HR − rest) ÷ (max − rest), from synced baselines. Z1 < 60 %, Z2 60–70, Z3 70–80,
  Z4 80–90, Z5 ≥ 90 %. No zones when the baselines are missing, or when max ≤ rest + 20.
- **Time in zone:** each gap to the next reading counts toward the previous reading's zone, capped at 5 s.
- **Heart Rate Measurement (0x2A37) parsing:** flags bit 0 = 16-bit HR, bits 1–2 = contact, bit 3 = energy,
  bit 4 = RR in 1/1024 s. Readings outside 25–250 bpm are dropped.
- **RMSSD:** pairs used only if both beats are 300–2000 ms apart and the jump is ≤ 20 %; at least 20 pairs.

## Reports v1 (`analytics/Reports.kt`)
- **Periods:** last full Mon–Sun week, and last calendar month.
- **Comparison:** each signal's mean vs the previous equal-length period. A signal needs ≥ 3 days in the period;
  the comparison needs ≥ 3 days before.
- **Tone:** follows the signal's direction (for example, lower resting HR = better). Neutral signals are uncoloured.
- **Highlights:** change points, records in the period, the biggest coloured changes, and (monthly) the strongest
  finding.

## Backup v1 (`data-local/Backup.kt`)
- Every table except bookkeeping and the raw API page cache.
- **Export:** zip of CSV (RFC 4180) plus kinetic.json, not encrypted.
- **Backup:** "KNTB1" | iterations | salt(16) | nonce(12) | AES-256-GCM(JSON), key from PBKDF2-HMAC-SHA256
  (310,000 iterations).
- **Restore:** refuses backups from a newer database version. Older ones restore the matching columns.

## Track v1 (`analytics/Track.kt`)
- Fixes with accuracy worse than 25 m are dropped; jumps implying more than the sport's top speed are rejected.
- Position is smoothed with a constant-velocity Kalman filter. Distance accrues from an anchor once you are 8 m
  (15 m riding) away from it, which removes standing jitter without cutting corners.
- Auto-pause: moving when smoothed speed is above the sport's threshold × 1.4, stopped below it (hysteresis).
- Elevation: barometer when present (1.5 m threshold), else GPS altitude (4 m), each with an EMA; climb only
  counts after the threshold is crossed.
- Splits per km, interpolated at the boundary. Best efforts: fastest moving-time window for each distance.
- Storage: Douglas–Peucker shape for drawing, varint-delta encoded points (`TrackCodec`).

## Body v1 (`analytics/Body.kt`)
- BMI (WHO bands), healthy weight = BMI 18.5–24.9 for your height. Resting energy: Mifflin–St Jeor.
- Max HR: your override, else the higher of Tanaka (208 − 0.7 × age) and the highest you've reached (120–230 bpm).
- VO₂max ≈ 15.3 × HRmax / HRrest (Uth 2004); fitness age from population norms. Zones by heart-rate reserve.
- Activity energy: ACSM walking and running equations with grade; cycling METs by speed band; 5 kcal per litre O₂.

## Day in motion v1 (`analytics/DayMotion.kt`)
- Heart rate in 288 five-minute bins (mean of readings); zone by reserve; missing bins stay empty.
- Moments: wake (main sleep ending today), bedtime (sleep starting after noon), workouts with average HR, meals,
  peak HR (only if 40+ bpm above resting), busiest hour (≥ 800 steps), step goal (interpolated within the hour),
  longest still stretch (≥ 2 consecutive hours under 120 steps between 9:00 and 21:00, not during a workout).
