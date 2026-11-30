# Assumptions (to verify in Phase 0)

- A secret-less Android/installed OAuth client works with `googlehealth.*` scopes (docs only show a Web Server client).
- Fitbit Air broadcasts BLE Heart Rate Service 0x180D when "Share heart rate" is on.
- Gemini Nano Prompt API with image input is available on Pixel 10.
- `steps` supports list/rollUp under activity_and_fitness.readonly (row not verified).
- Testing-mode refresh tokens expire after 7 days (documented); "Personal" audience availability unknown.
- AuthorizationClient accepts restricted googlehealth.* scopes and can be called from WorkManager without an Activity.
- Motorcycling arrives as exerciseType `MOTORCYCLE` (enum confirmed in REST reference); auto-detection source fields TBD.
- (Phase 4) TRIMP uses the male Banister coefficient (1.92); the female one is 1.67. Sex isn't collected.
- (Phase 4) The duplicate ride was a second recording of the same session. Not confirmed on your real data, and the fix is defensive.
- (Phase 5) Calendar changes are picked up by observing CalendarContract.CONTENT_URI. That's standard ContentResolver behaviour, but the calendar guide doesn't spell it out.
- (Phase 5) Prep time before the first event is a fixed 60 min (90 for travel); it isn't learned yet.
- (Phase 6) Gemini Nano on your Pixel 10 accepts image input through the Prompt API (docs list the Pixel 10 as Nano 4). Not yet run on the phone; the PROMPT's 20-photo accuracy test is still to do.
- (Phase 6) Starter-table values are typical home-style estimates; your recipes will differ, which is why every item is editable and saved as yours.

## Resolved
- 2026-11-29: No "Personal" audience exists in the console for this account; External + Testing chosen (7-day grant limit expected).
- 2026-11-29: Console classifies all 7 googlehealth scopes as **restricted** (B3 confirmed).
- 2026-11-29: Android OAuth client creation for these scopes is allowed and issues no secret. Whether sign-in succeeds is still untested.
- The Fitbit Air may not advertise the standard BLE heart-rate service. Live works with any device that does, such as
  a chest strap. Unverified on the Air.
- The PDF summary uses the platform PdfDocument with system fonts: plain, not designed.
- The widget refreshes when Today is open (at most every 30 minutes if nothing changed). After 18 hours without an
  update it says "Open Kinetic to refresh".
