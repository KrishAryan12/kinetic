# docs/map: how the parts move together

The code is the source of truth; this map only points at it. It answers one question: **"I'm changing X, what else
has to change?"**, in [effects/CONTEXT.md](effects/CONTEXT.md). What each module owns is in its own `CONTEXT.md`,
linked from the [root AGENTS.md](../../AGENTS.md).

## Names that don't match

| In the app | In the code |
|---|---|
| Cycle (Record) | `Sport.RIDE` (Google type `BIKING`); "Ride" in older text |
| Motorcycle | `Sport.MOTO`; counted as an activity, never as exercise |
| Zone minutes | `HealthType.ACTIVE_ZONE_MINUTES` |
| Your week | `WeekGoals` + `FitnessPlan`, route `week` |
| Recovery | `RecoveryResult` (`Recovery.kt`), shown on Today and the Recovery screen |
| A road trip's rides | `trip_leg` rows pointing at `track` rows, never at activities |
| Sync "live pass" / "full sync" | `SyncRunner.live` (5 sample types, short overlap) / `SyncRunner.run` (all types, backfill) |

## Keeping it true

When a change makes a line here or in `effects/` wrong, fix that line in the same commit. A wrong line is worse than
a missing one. Add a line only for something that has actually been missed or nearly missed.
