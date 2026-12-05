# data/calendar: the phone's calendar, read only

**Owns:** `CalendarSource.kt`, reading events through the Android calendar provider.

**May depend on:** `:analytics`. **Rules:** read only. Kinetic never creates or edits events.

**Check:** covered through `:data-local` and `:analytics` tests (`CalendarTest`).
