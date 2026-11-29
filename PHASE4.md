# Phase 4: Explore, deeper activity detail, speed

Installed over Wi-Fi as a **release build**, so it should feel noticeably smoother than before.

## What to look at
1. **Explore tab** (bottom bar, third icon). It has four tabs:
   - **Insights:** at most 3 a day, with Dismiss or Mute. Below them: the strongest links, how each tag relates to
     the next morning, training load (7 vs 28 days), and sleep regularity, social jetlag and bed/wake spread.
   - **Links:** pick an outcome (recovery, HRV, sleep…) to see every signal ranked by how strongly it moves with
     that outcome, at its best lag. A heatmap covers the 12 most connected signals; tap any square.
   - **Trends:** detected shifts, the last 30 days vs the 30 before for every signal, and a weekday profile (tap a row).
   - **Records:** personal bests, and every signal with its count of days with data.
2. **Tap any link** to open relationship detail:
   - A scatter plot, low vs high comparison bars, and correlation by lag 0–7 days (tap a bar to switch).
   - The full numbers (ρ raw and adjusted, p, q, n) and the method in plain words.
3. **Activity detail** (from Timeline or Log):
   - Up to 10 stats: duration, average, peak, zones load, TRIMP, kcal, steps, distance, effort, session RPE.
   - The HR curve over zone bands, time in zones, HR recovery at 1 and 2 min, cardiac drift.
   - A comparison with your usual for that sport and the last 10 sessions.
   - That night's sleep and the next morning's HRV and resting HR vs baseline.
4. **Ride that wouldn't leave:** duplicate recordings of one session are now folded together, so "No" hides it.
   If it still shows, tell me what the activity detail says under the title (the origin line).

## In fake mode
Two effects are planted so Explore has something real to find: badminton the day before raises resting HR and
lowers HRV the next morning, and a late bedtime pushes wake time later. Expect findings like "When badminton is
higher, resting HR the next morning averages 65 bpm, vs 63 bpm when it's lower."

## Tested
- Analytics: 44 unit tests.
- Data layer: the Explore run on 120 days of fake data, which finds the planted effects in about 0.6 s.
- The release build installs, and the process starts headless without errors (Hilt, SQLCipher, WorkManager).

## Not tested
- The Explore UI on the phone, which I can't see without screenshots.
- Explore on your real data.
- How the speed changes feel in your hands.
