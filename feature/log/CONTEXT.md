# feature/log: logging, recording, activities and trips

**Owns:** the Log tab, the editor and food logging, live heart rate, GPS recording (`RecordScreen.kt`,
`RecordSession.kt`), the activity page with routes, rider stats, court analysis and the sport switch
(`ActivityScreen.kt`, `TrackSection.kt`, `RideTools.kt`, `CourtSection.kt`), road trips (`TripScreens.kt`) and
share cards / GPX (`ShareCard.kt`).

**May depend on:** `:analytics`, `:data-local`, `:data-health`, `:data-ble`, `:data-food`, `:designsystem`,
`:feature-today`.

**Rules:** routes are drawn without map tiles; share cards hide route ends by default.

**Check:** `./gradlew :feature-log:testDebugUnitTest`
