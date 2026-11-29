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

## Resolved
- 2026-11-29: No "Personal" audience exists in the console for this account; External + Testing chosen (7-day grant limit expected).
- 2026-11-29: Console classifies all 7 googlehealth scopes as **restricted** (B3 confirmed).
- 2026-11-29: Android OAuth client creation for these scopes is allowed and issues no secret. Whether sign-in succeeds is still untested.
