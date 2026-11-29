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

data class DaySum(val day: Long, val total: Double)
