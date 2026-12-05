# data/local: the encrypted database

**Owns:** the Room database on SQLCipher (`KineticDatabase.kt`, `Entities.kt`, `KineticDao.kt`), opening it with a
Keystore-wrapped raw key (`DatabaseHolder.kt`, `RawKeyMigration.kt`), backup, settings (`Settings.kt`, DataStore),
and the repositories screens read: health, logs, food, tracks, trips, calendar, explore, experiments, widget cache.

**May depend on:** `:analytics`, `:data-health` (for `SyncStore`), `:data-calendar`.

**Rules:**
- Never lose user data: schema changes are Room auto-migrations, with the exported schema in `schemas/` committed.
  See [docs/map/effects](../../docs/map/effects/CONTEXT.md#database-table-or-column).
- A Keystore failure sets the database aside, never deletes it.
- Heavy reads run off the main thread and are shared across screens; queries span at most what a screen shows.

**Check:** `./gradlew :data-local:testDebugUnitTest` (Robolectric; `LogStoreTest` pins the schema version).
