# Phase 3: logging, tags, activities, badminton, write-back

## Built
- **Log tab:**
  - Quick tiles: **Badminton**, **Activity**, **Meal**, and **Water** (+250 / +500 in one tap).
  - Today's tags (Alcohol, Late caffeine, Late meal, Stress, Sick, Travel, Sore, Nap, Screen late, plus your own).
  - The Google Health switch.
  - The last 7 days of entries, each with a status: *Phone only*, *Uploading*, *Saved* or *Not saved*.
- **Editor:**
  - Activity type chips, with more behind "More…".
  - Today, Yesterday or 2 days ago, and a start time (24 h picker).
  - Duration with ± 5 min and presets.
  - Effort 1–10, and notes.
  - Meals: a name, optional kcal and the meal type. Water: millilitres.
  - Editing and deleting (tap Delete twice).
- **Activity detail** (from Log entries or a Timeline moment):
  - Duration, average HR and load.
  - The heart-rate curve and time in heart-rate zones.
  - Ride confirmation (yes / no / undo).
  - Relabelling and effort for band-detected sessions, stored locally.
  - Your last sessions of the same type, and how load is calculated.
- **Merging:** a badminton session you log that overlaps the band's own detection (e.g. "Sport") becomes **one**
  entry, with your label and the band's numbers (ActivityMerge v1, METRICS.md). Today and Timeline now show merged
  activities and logged meals. Rejected rides disappear from the trace.
- **Write-back to Google Health:** off by default.
  - **When it's on**, new logs are created, edits are patched (meals are deleted and re-created) and deletes are removed.
  - **What's sent:** only exercise, meals and water. Effort, tags and notes on band sessions stay on the phone.
  - **Permission:** Kinetic asks for write-only access to exercise and nutrition at that moment. Declining it keeps
    reading working, and you can retry from the Log tab.
  - **Duplicates:** a create that fails is looked up among Kinetic's own records before it's tried again.
- **Database v2:** new tables for logs, session notes, tags and tag days, added by an automatic migration.

## Tests
- **82 unit tests, 0 failures.**
- **New (24):**
  - ActivityMerge / ActivityLoad (9).
  - Write-back against a mock server (7): request shapes, operation name, self-sources lookup, no blind POST retry,
    patch and delete, meal re-create, local-only delete.
  - Log status (3).
  - Room logs, tags and the v1 → v2 migration (5).

## Not verified yet
- **On the phone:** installed during your WhatsApp call, so I haven't opened it. The v1 → v2 database upgrade is
  covered by a unit test but hasn't run on your real install yet.
- **Real writes to Google Health:** never sent. The request shapes follow the v4 reference and the Phase 0 probe,
  but the probe's live write test never ran. The first real write is the real test.
- **Not documented:** whether create returns the new record's name immediately. If it doesn't, Kinetic finds the
  record by listing its own data.
- **Rides:** the Fitbit Air may not auto-detect motorcycling at all. Rides then only appear when you log them.
  Detecting rides from heart rate and steps is a Phase 4 candidate.

## Pixel checks
1. **System → Fake data ON**, then the **Log** tab.
2. **Badminton:** tap it, choose *Today*, set the start time to the band's badminton time (fake: 19:15), 60 min,
   effort 7, then **Save**.
   - The entry reads "Logged by you · measured by your band", and Timeline shows one badminton bar, not two.
3. **Open the entry:** heart-rate curve, zones and a load number. Change the effort and it updates.
4. **A morning motorcycle entry:** "Was this a ride?" → **No**. It greys out with *Undo*, and Timeline no longer
   shows it.
5. **Water +500, then a meal.** The meal appears in Timeline's food lane. Tap it to edit or delete.
6. **Tags:** turn on "Late caffeine", then add a new tag.
7. **Google Health switch ON** (still in fake mode): entries change to *Uploading*, then *Saved*. Nothing is sent
   in fake mode.
8. **Real write test, optional:**
   1. Fake data OFF, Google Health ON. Google asks for write access; allow it.
   2. Log a 5-minute walk, wait for *Saved*, and check it appears in the Google Health / Fitbit app.
   3. Delete it in Kinetic; it should disappear there after the next sync.
