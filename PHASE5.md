# Phase 5: Calendar and morning brief

## What to look at
1. **Today → "Today's plan".** Tap "Connect your calendar" and switch on "Use my calendar". Android asks for
   read-only calendar access. Kinetic declares no write permission, so it can't change events even by mistake.
2. With a calendar connected, the plan card shows:
   - Today's sport events next to your recovery, for example "Badminton at 19:00, recovery is low (28): consider a
     lighter session."
   - Meeting load and your longest free stretch.
   - Today's events with their category.
   - **Bedtime tonight**, worked back from tomorrow's first event.
3. **Calendar screen** (tap the plan card):
   - Choose which calendars count.
   - See the next 7 days and tap any event to correct its category. The correction is remembered for every event
     with that title.
   - **After the fact:** heart rate during meetings, focus blocks and so on vs your resting HR, broken down by time
     of day and recurring series. Also sleep the night after days with each kind of event, always with sample sizes.
4. **Your day:** calendar events now appear in the Calendar lane of the day trace.
5. **Explore:** meetings, focus, travel, social, event count, and first/last event times are now signals, so
   links like "meetings → sleep that night" get tested and corrected for multiple comparisons like everything else.

## In fake mode
A sample calendar matches the fake band data: weekday standup, deep-work blocks, reviews, badminton Mon/Wed/Fri at
19:15, Saturday dinners and an occasional early flight.

## Tested
- 120 unit tests in total. New ones cover classification rules and corrections, the brief wording, bedtime
  arithmetic (event, usual wake, travel prep), the longest free stretch, calendar features and impact.
- A repository test runs the sample calendar end to end. It checks the brief, that a correction persists and can
  be reset, the Explore features, and impact over 158 events.
- Database migrations from v1 to v3.

## Not tested
- Reading your real calendar on the Pixel, including the permission dialog and the calendar list.
- How the Today plan card looks.
