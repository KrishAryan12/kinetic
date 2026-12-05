# core/model: health data types

**Owns:** `HealthType` (every Google Health data type Kinetic syncs: id, API names, shape SAMPLE / INTERVAL /
DAILY / SESSION, scope group, unit, retention days) and the record shapes in `Records.kt`, plus `TimeUtil`.

**May depend on:** nothing (pure Kotlin JVM). Everything else depends on it.

**Rules:** adding a `HealthType` is a sync change, not a model change: see
[docs/map/effects](../../docs/map/effects/CONTEXT.md#a-healthtype).

**Check:** `./gradlew :core-model:test`
