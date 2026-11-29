# Phase 2: design system, Today, Timeline, metric detail, sleep

## Built
- **Design system v2 "Soft"** (see DESIGN.md). It replaced v1 (Trace + Slab) after your feedback; the Trace layout and the tactile primary button remain, refined.
- **Today:**
  - Header with the date and sync age, or a FAKE DATA chip in fake mode.
  - Recovery gauge (v1, see METRICS.md). Until there is enough data it shows a dashed arc and "baseline n/14".
  - Sleep, 7-day debt and HRV next to the gauge.
  - A facts-only brief.
  - Tactile buttons: **+ Log**, **Trace**, **Sync**.
  - The day's trace (sleep, activity and ride lanes, plus a heart-rate strip with a "now" line).
  - Vital tiles (HRV, resting HR, respiratory rate, skin temperature, SpO₂, steps), each with a 14-day sparkline and the difference from your median.
  - Designed loading and empty states.
- **Metric detail:** tap any tile. Big figure, 60-day median and n, a 14 / 30 / 90-day chart with the baseline band, scrub with haptics, pinch zoom, count of missing days, and "How is this calculated?".
- **Sleep:** step night by night. Hypnogram, stage minutes and percentages, efficiency, awakenings, the source of the asleep figure, 30-night bars against your need, and the need/debt explanation.
- **Recovery:** the score, each input's contribution (σ × weight), the inputs not used today and why, and the full formula with its reference.
- **Timeline tab:** day-by-day trace with taller lanes, a span list (auto-detected vs logged), and heart-rate min/max.
- Explore and Log are still placeholders (Phases 4 and 3).

## Tests
58 unit tests, 0 failures. New: Baseline, Recovery, Sleep, DayTrace (9) and TodayModel (5). The debug app builds.

## Not verified yet
- **I have not seen these screens on the phone.** I installed while you were on a call and don't take screenshots.
  Please run the checks below.
- **Real heart rate, HRV, resting HR, SpO₂, respiratory rate and temperature data have never been fetched.** The probe's
  Pull 7 days with the new filters hasn't been re-run, and the app's sign-in only works once the new OAuth
  client takes effect. Those tiles will say "not published yet" or show an error on System until then.
- With real data, recovery needs 14 days of baseline. Backfill normally provides that on the first syncs, if your
  history goes back far enough.

## Pixel checks
1. **System → Fake data ON.** Wait about 30 s, then go to **Today**.
   - The gauge shows a number with "RECOVERY".
   - The trace shows a sleep bar, two hollow ride bars, badminton on Mon/Wed/Fri, and a heart-rate line with a 18:00–19:00 gap.
2. **Tap the HRV tile.** Scrub the chart with your finger and feel a tick for each day. Pinch to zoom.
   Switch between 14 D, 30 D and 90 D. Missing fake days show as gaps.
3. **Tap the gauge.** The contribution bars point right for better than baseline and left (red) for worse.
4. **Tap SLEEP.** Check the hypnogram and stage bars, and use ‹ › to step through nights.
5. **Timeline tab.** Use ‹ › to move between days; tapping the sleep row opens Sleep.
6. **Settings › Accessibility › Remove animations** (optional): button presses become instant.
7. **Fake data OFF → System → Sign in.** If Google still refuses, the OAuth client hasn't taken effect yet; try later.
