package dev.kinetic.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Samples and short intervals. Natural key makes upserts idempotent. Missing data = no row. */
@Entity(
    tableName = "sample",
    primaryKeys = ["type", "startMs", "endMs", "source"],
    indices = [Index(value = ["type", "startMs"])],
)
data class SampleEntity(
    val type: String,
    val startMs: Long,
    val endMs: Long,
    val offsetSec: Int,
    val value: Double,
    val field: String,
    val source: String,
)

/** Per-minute aggregates of compacted samples (tiered retention). */
@Entity(tableName = "minute_agg", primaryKeys = ["type", "minuteStartMs", "source"])
data class MinuteAggEntity(
    val type: String,
    val minuteStartMs: Long,
    val offsetSec: Int,
    val source: String,
    val count: Int,
    val min: Double,
    val max: Double,
    val mean: Double,
)

/** Identifiable sessions (sleep, exercise, logs). Deleted remotely → tombstoned, not removed, so history stays auditable. */
@Entity(tableName = "session", indices = [Index(value = ["type", "keyMs"]), Index(value = ["localEpochDay"])])
data class SessionEntity(
    @PrimaryKey val remoteName: String,
    val type: String,
    val startMs: Long,
    val endMs: Long,
    val startOffsetSec: Int,
    val endOffsetSec: Int,
    /** Time the sync window is keyed on: end for sleep, start otherwise. */
    val keyMs: Long,
    val localEpochDay: Long,
    val subtype: String?,
    val title: String?,
    val source: String,
    val updateTimeMs: Long?,
    val payloadJson: String,
    val deleted: Boolean = false,
    val deletedAtMs: Long? = null,
)

@Entity(tableName = "daily", primaryKeys = ["type", "epochDay", "source"])
data class DailyEntity(
    val type: String,
    val epochDay: Long,
    val value: Double,
    val field: String,
    val source: String,
)

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val type: String,
    val filterField: String?,
    val backfilledToMs: Long?,
    val backfillDone: Boolean,
    val emptyChunks: Int,
    val syncedUntilMs: Long?,
    val lastSuccessMs: Long?,
    val lastErrorMs: Long?,
    val lastError: String?,
    val lastRunRecords: Int,
    val unsupported: Boolean,
)

/** Raw API pages, kept a few days for debugging and reprocessing, then expired. */
@Entity(tableName = "raw_payload", indices = [Index(value = ["fetchedMs"])])
data class RawPayloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val fetchedMs: Long,
    val json: String,
)

/** One row per sync run, for the data health screen. */
@Entity(tableName = "sync_run")
data class SyncRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedMs: Long,
    val finishedMs: Long,
    val trigger: String,
    val fake: Boolean,
    val records: Int,
    val errorCount: Int,
    val authRequired: Boolean,
    val summary: String,
)

/** Aggregate per type for the data health screen. */
data class TypeStat(val type: String, val count: Int, val oldestMs: Long?, val newestMs: Long?)

data class TypeDay(val type: String, val day: Long)


/**
 * Something the user logged in Kinetic (activity, meal, water). Lives only on the phone unless write-back is on;
 * then [remoteName] is the Google Health record it was written as. Deletion of a written log is a tombstone until
 * Google Health has removed it too.
 */
@Entity(tableName = "log", indices = [Index(value = ["startMs"]), Index(value = ["localEpochDay"])])
data class LogEntity(
    @PrimaryKey val id: String,
    /** dev.kinetic.health.LogKind name: ACTIVITY, MEAL, WATER. */
    val kind: String,
    /** Exercise type for activities (Google Health ExerciseType name). */
    val type: String?,
    val title: String?,
    val startMs: Long,
    val endMs: Long,
    val offsetSec: Int,
    val localEpochDay: Long,
    /** Perceived effort 1–10 (local only; Google Health has no field for it). */
    val rpe: Int? = null,
    val notes: String? = null,
    val kcal: Double? = null,
    val ml: Double? = null,
    val mealType: String? = null,
    val createdMs: Long,
    val updatedMs: Long,
    val deleted: Boolean = false,
    val remoteName: String? = null,
    val writtenMs: Long? = null,
    val writeError: String? = null,
    val writeAttempts: Int = 0,
)

/** The user's local note on a band-detected session: confirm / reject, relabel, effort, notes. Never uploaded. */
@Entity(tableName = "session_note")
data class SessionNoteEntity(
    @PrimaryKey val remoteName: String,
    val verdict: String? = null,
    val typeOverride: String? = null,
    val rpe: Int? = null,
    val notes: String? = null,
    val updatedMs: Long,
)

/** A daily tag such as "Late caffeine". Local only; used by Explore to compare days with and without it. */
@Entity(tableName = "tag")
data class TagEntity(@PrimaryKey val name: String, val createdMs: Long, val sort: Int = 0, val archived: Boolean = false)

@Entity(tableName = "tag_mark", primaryKeys = ["tag", "localEpochDay"], indices = [Index(value = ["localEpochDay"])])
data class TagMarkEntity(val tag: String, val localEpochDay: Long, val atMs: Long)

/** Your calendar category correction for a normalised event title. Always wins over the rules. */
@Entity(tableName = "calendar_rule")
data class CalendarRuleEntity(@PrimaryKey val titleKey: String, val category: String, val updatedMs: Long)

/** One confirmed item of a meal log. Calories were computed from a database entry, never from the photo model. */
@Entity(tableName = "meal_item", indices = [Index(value = ["logId"])])
data class MealItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val logId: String, val name: String, val dishId: String, val grams: Double,
    val kcal: Double, val kcalLow: Double, val kcalHigh: Double, val protein: Double, val carbs: Double, val fat: Double,
    /** FoodSource name. */
    val source: String,
    /** Recogniser confidence 0–1, null when added by hand. */
    val confidence: Double? = null,
    val recognisedAs: String? = null,
)

/** Your own dish: created from a corrected item, a barcode product or manual entry. Wins over the starter table. */
@Entity(tableName = "saved_dish")
data class SavedDishEntity(
    @PrimaryKey val id: String, val name: String, val aliases: String,
    val kcal100: Double, val protein100: Double, val carbs100: Double, val fat100: Double,
    val portionName: String, val portionGrams: Double, val uses: Int = 0, val lastUsedMs: Long = 0,
)

/** Photo kept in app-private storage for a meal; deletable on its own. */
@Entity(tableName = "meal_photo")
data class MealPhotoEntity(@PrimaryKey val logId: String, val path: String, val takenMs: Long)

/** An N-of-1 experiment you started. */
@Entity(tableName = "experiment")
data class ExperimentEntity(
    @PrimaryKey val id: String, val title: String, val behaviour: String, val outcomeKey: String, val wantHigher: Boolean,
    val startDay: Long, val baselineDays: Int, val interventionDays: Int, val lag: Int,
    val createdMs: Long, val stoppedMs: Long? = null,
)

/** Your daily answer during an experiment's intervention block: did you do it? */
@Entity(tableName = "experiment_day", primaryKeys = ["experimentId", "day"])
data class ExperimentDayEntity(val experimentId: String, val day: Long, val done: Boolean, val atMs: Long)


/**
 * A recorded route. [logId] links it to the ACTIVITY log it was saved as; it's null while recording, when the row is
 * a crash-safe draft (state RECORDING) updated every few seconds. [points] is [dev.kinetic.analytics.TrackCodec].
 * [efforts] is "label=ms;label=ms" so personal records don't need every route decoded.
 */
@Entity(tableName = "track", indices = [Index(value = ["startMs"]), Index(value = ["logId"])])
data class TrackEntity(
    @PrimaryKey val id: String,
    val logId: String?,
    val sport: String,
    val state: String,
    val startMs: Long,
    val endMs: Long,
    val distanceM: Double,
    val movingMs: Long,
    val gainM: Double,
    val baro: Boolean,
    val efforts: String?,
    val points: ByteArray,
    val updatedMs: Long,
)

/** A track without its points, for lists and records. */
data class TrackSummary(
    val id: String, val logId: String?, val sport: String, val startMs: Long, val endMs: Long,
    val distanceM: Double, val movingMs: Long, val gainM: Double, val efforts: String?,
)

/** A road trip: rides on any number of days, shown together. [active] trips collect new rides as they are saved. */
@Entity(tableName = "trip")
data class TripEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdMs: Long,
    val active: Boolean,
    val note: String? = null,
)

/** One ride in a trip. Removing it from the trip never deletes the ride. */
@Entity(tableName = "trip_leg", primaryKeys = ["tripId", "trackId"], indices = [Index(value = ["trackId"])])
data class TripLegEntity(val tripId: String, val trackId: String, val addedMs: Long)

/** A trip with its totals, for lists. */
data class TripSummary(
    val id: String, val name: String, val active: Boolean, val createdMs: Long,
    val legs: Int, val distanceM: Double?, val movingMs: Long?, val gainM: Double?, val startMs: Long?, val endMs: Long?,
)

/** A log title, for labelling routes. */
data class LogTitle(val id: String, val title: String?)
