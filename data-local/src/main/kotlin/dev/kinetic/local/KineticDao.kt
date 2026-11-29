package dev.kinetic.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface KineticDao {
    // ---- writes (idempotent) ----
    @Upsert suspend fun upsertSamples(rows: List<SampleEntity>)
    @Upsert suspend fun upsertAggs(rows: List<MinuteAggEntity>)
    @Upsert suspend fun upsertSessions(rows: List<SessionEntity>)
    @Upsert suspend fun upsertDaily(rows: List<DailyEntity>)
    @Upsert suspend fun upsertState(row: SyncStateEntity)
    @Insert suspend fun insertRaw(row: RawPayloadEntity)
    @Insert suspend fun insertRun(row: SyncRunEntity)

    @Query("SELECT * FROM sync_state WHERE type = :type")
    suspend fun state(type: String): SyncStateEntity?

    @Query("SELECT remoteName FROM session WHERE type = :type AND deleted = 0 AND keyMs >= :fromMs AND keyMs < :toMs")
    suspend fun liveSessionNames(type: String, fromMs: Long, toMs: Long): List<String>

    @Query("UPDATE session SET deleted = 1, deletedAtMs = :atMs WHERE remoteName IN (:names)")
    suspend fun markDeleted(names: List<String>, atMs: Long)

    // ---- retention ----
    @Query("DELETE FROM raw_payload WHERE fetchedMs < :beforeMs")
    suspend fun expireRaw(beforeMs: Long): Int

    @Query("SELECT * FROM sample WHERE type = :type AND startMs < :beforeMs ORDER BY startMs LIMIT :limit")
    suspend fun samplesBefore(type: String, beforeMs: Long, limit: Int): List<SampleEntity>

    @Query("DELETE FROM sample WHERE type = :type AND startMs < :beforeMs")
    suspend fun deleteSamplesBefore(type: String, beforeMs: Long): Int

    // ---- reads for UI ----
    @Query("SELECT * FROM sync_state")
    fun observeStates(): Flow<List<SyncStateEntity>>

    @Query("SELECT type, COUNT(*) AS count, MIN(startMs) AS oldestMs, MAX(endMs) AS newestMs FROM sample GROUP BY type")
    fun observeSampleStats(): Flow<List<TypeStat>>

    @Query("SELECT type, COUNT(*) AS count, MIN(minuteStartMs) AS oldestMs, MAX(minuteStartMs) AS newestMs FROM minute_agg GROUP BY type")
    fun observeAggStats(): Flow<List<TypeStat>>

    @Query("SELECT type, COUNT(*) AS count, MIN(startMs) AS oldestMs, MAX(endMs) AS newestMs FROM session WHERE deleted = 0 GROUP BY type")
    fun observeSessionStats(): Flow<List<TypeStat>>

    @Query("SELECT type, COUNT(*) AS count, MIN(epochDay) * 86400000 AS oldestMs, MAX(epochDay) * 86400000 AS newestMs FROM daily GROUP BY type")
    fun observeDailyStats(): Flow<List<TypeStat>>

    /** Distinct local days with data since [sinceMs], computed with each row's own UTC offset. */
    @Query(
        """
        SELECT type, (startMs / 1000 + offsetSec) / 86400 AS day FROM sample WHERE startMs >= :sinceMs GROUP BY type, day
        UNION SELECT type, localEpochDay AS day FROM session WHERE deleted = 0 AND startMs >= :sinceMs GROUP BY type, day
        UNION SELECT type, epochDay AS day FROM daily WHERE epochDay * 86400000 >= :sinceMs GROUP BY type, day
        """
    )
    fun observeDays(sinceMs: Long): Flow<List<TypeDay>>

    @Query("SELECT startMs FROM sample WHERE type = 'heart-rate' AND startMs >= :fromMs AND startMs < :toMs ORDER BY startMs")
    fun observeHeartRateTimes(fromMs: Long, toMs: Long): Flow<List<Long>>

    @Query("SELECT * FROM sync_run ORDER BY startedMs DESC LIMIT :limit")
    fun observeRuns(limit: Int): Flow<List<SyncRunEntity>>

    @Query("SELECT COUNT(*) FROM raw_payload")
    fun observeRawCount(): Flow<Int>

    @Query("SELECT * FROM session WHERE type = :type AND deleted = 0 ORDER BY startMs DESC LIMIT :limit")
    fun observeSessions(type: String, limit: Int): Flow<List<SessionEntity>>
}
