# feature/today: Today and the detail screens

**Owns:** the Today tab (`TodayScreen.kt`, `TodayCards.kt`, `TodayViewModel.kt` with the shared `TodayData`
pipeline also used by the widget), metric, sleep and recovery details (`DetailScreens.kt`, `MetricPeriods.kt`),
Day in motion, the calendar view, weekly goals and plan (`WeekScreens.kt`), the sleep profile, pull to sync.

**May depend on:** `:analytics`, `:data-local`, `:designsystem`.

**Rules:**
- `TodayData` is shared per date; don't start a second long-range pipeline per screen.
- Calculations go to `:analytics`; this module formats and lays out.

**Check:** `./gradlew :feature-today:testDebugUnitTest` (model tests plus Robolectric render tests).
