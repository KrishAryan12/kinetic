package dev.kinetic.health

import dev.kinetic.model.DailyRecord
import dev.kinetic.model.HealthType
import dev.kinetic.model.SampleRecord
import dev.kinetic.model.SessionRecord

/** Persistent sync progress for one data type. All times are UTC epoch millis. */
data class TypeSyncState(
    val type: HealthType,
    /** Encoded [FilterField] the live API accepted for this type. */
    val filterField: String? = null,
    /** Backfill has covered everything from this point to [syncedUntilMs]. */
    val backfilledToMs: Long? = null,
    val backfillDone: Boolean = false,
    /** Consecutive empty backfill chunks (history ends after a few). */
    val emptyChunks: Int = 0,
    /** Incremental sync has fetched everything before this point. */
    val syncedUntilMs: Long? = null,
    val lastSuccessMs: Long? = null,
    val lastErrorMs: Long? = null,
    val lastError: String? = null,
    val lastRunRecords: Int = 0,
    /** Type cannot be read with the current API (no accepted filter, no rollUp). */
    val unsupported: Boolean = false,
)

/**
 * Storage port for the sync engine. Implemented by Room in :data-local and in memory for tests.
 * Upserts must be idempotent: writing the same record twice leaves one row.
 */
interface SyncStore {
    suspend fun state(type: HealthType): TypeSyncState?
    suspend fun saveState(state: TypeSyncState)
    suspend fun upsertSamples(records: List<SampleRecord>)
    suspend fun upsertSessions(records: List<SessionRecord>)
    suspend fun upsertDaily(records: List<DailyRecord>)
    /** Remote names of non-deleted sessions of [type] whose sync-key time (start, or end for sleep) is in [fromMs, toMs). */
    suspend fun liveSessionNames(type: HealthType, fromMs: Long, toMs: Long): Set<String>
    suspend fun markSessionsDeleted(names: Set<String>, atMs: Long)
    /** Keeps the raw page briefly for debugging and reprocessing; the store expires it. */
    suspend fun putRaw(type: HealthType, fetchedAtMs: Long, json: String)
    /** Start of the newest stored sample of [type] at or after [sinceMs], or null. */
    suspend fun latestSampleMs(type: HealthType, sinceMs: Long): Long? = null
}
