# data/health: Google Health API and sync

**Owns:** OAuth (`AuthManager.kt`), the HTTP client (`HealthApi.kt`), parsing (`DataPointParser.kt`, `Filters.kt`),
the sync engine (`SyncEngine.kt`: incremental windows, overlap, backfill chunks, deletions, live catch-up),
write-back of logged activities (`WriteBack.kt`), and the fake data source used without an OAuth client.

**May depend on:** `:core-model`, `:analytics`. Storage goes through the `SyncStore` interface, implemented in
`:data-local` (`RoomSyncStore`), so this module never touches Room.

**Rules:**
- Network calls go to Google Health only. Tokens and secrets never enter git or logs.
- The live pass (short overlap) and the full pass share one engine; heart rate alone gets the late-upload
  catch-up (DECISIONS 2026-12-06).

**Check:** `./gradlew :data-health:testDebugUnitTest` (`SyncEngineTest` uses `InMemoryStore`).
