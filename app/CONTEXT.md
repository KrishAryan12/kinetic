# app: the shell

**Owns:** `MainActivity` (entry, safe deep-link routes), `AppShell.kt` (navigation graph and tabs), Hilt wiring
(`AppModule.kt`), sync scheduling and running (`SyncScheduler`/`SyncWorker`, `SyncRunner.kt`: one lock, live and
full passes, pull to sync), `HeartWatch.kt` (heart-rate alerts after each sync), the recording foreground service,
the home-screen widget, the Quick Settings tile and the guide.

**May depend on:** every module.

**Rules:**
- Opening the app runs a live pass first; the full sync runs only when the last one is stale.
- A route reachable from an intent must be allowed in `MainActivity.safeRoute` and covered by `RouteTest`.

**Check:** `./gradlew :app:testDebugUnitTest :app:assembleDebug`
