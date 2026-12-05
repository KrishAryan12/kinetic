# Change impact: what else moves

First-order only: open these before you change the thing in the heading. "Not" names the tempting wrong place.

## Database table or column

1. Edit the entity in `data/local/.../Entities.kt` and queries in `KineticDao.kt`.
2. Bump `version` in `KineticDatabase.kt` and add `AutoMigration(from = n, to = n + 1)`; a rename or drop needs a
   spec class or a manual `Migration`.
3. Build once so Room writes `data/local/schemas/.../<n+1>.json`; commit it.
4. Update the version and table list asserted in `LogStoreTest`.
5. Backup and export pick up new tables on their own (`Backup.kt` dumps every table).
6. Not: deleting and recreating the database. User logs exist only on the phone.

## A calculation or score

1. The function in `core/analytics` and its test in `core/analytics/src/test`.
2. Its versioned entry in `docs/METRICS.md` (bump the version on a formula change) and a `docs/DECISIONS.md` row.
3. Any wording shown to people: no medical claims, and missing input shows as missing.
4. Not: computing it in a view model. Screens format; analytics computes.

## A HealthType

1. `core/model/.../HealthType.kt`: shape, scope group, unit, retention.
2. `data/health`: parsing in `DataPointParser.kt`; a new scope group also changes `AuthManager.readScopes` and
   needs fresh consent.
3. `data/local`: how its rows are read (`HealthRepository`), and Data health rows (`feature/system`).
4. Live pass: add to `SyncRunner.liveTypes` only if it must refresh every minute.

## Sync timing or windows

1. `data/health/.../SyncEngine.kt` (overlap, catch-up, backfill) and `SyncEngineTest`.
2. `app/.../SyncRunner.kt` (lock, live vs full, pull to sync) and `MainActivity` (what runs on open).
3. Not: retrying in a loop. Every pass holds the one sync lock, and the widget and pull to sync wait on it.

## A screen or route

1. The screen in its feature module; the route in `app/.../AppShell.kt` (and a nav callback in that feature's `*Nav`).
2. Reachable from a notification, shortcut or widget: add it to `MainActivity.safeRoute` and to `RouteTest`.
3. Animations: follow the rule in `core/designsystem/CONTEXT.md`.

## A setting

1. `data/local/.../Settings.kt` (a DataStore key with a default; old installs simply lack the key).
2. Its control (usually `feature/system/.../DataScreen.kt`) and every reader.
3. Not: expecting it in a backup. `Backup.kt` copies database tables only (every table, automatically).

## A release

1. `versionCode` and `versionName` in `app/build.gradle.kts`.
2. A `CHANGELOG.md` section, and `docs/DECISIONS.md` rows for any non-obvious choice.
3. Run the full check from `AGENTS.md`; CI runs the same commands.
4. Not: editing old CHANGELOG sections or rewriting history.
