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

    // ---- reads for Today / Timeline / detail (Phase 2) ----
    @Query("SELECT * FROM session WHERE deleted = 0 AND endMs > :fromMs AND startMs < :toMs ORDER BY startMs")
    fun observeSessionsOverlapping(fromMs: Long, toMs: Long): Flow<List<SessionEntity>>

    @Query("SELECT * FROM session WHERE deleted = 0 AND type = :type AND endMs > :fromMs AND startMs < :toMs ORDER BY startMs")
    fun observeSessionsOfType(type: String, fromMs: Long, toMs: Long): Flow<List<SessionEntity>>

    @Query("SELECT * FROM daily WHERE type = :type AND epochDay BETWEEN :fromDay AND :toDay ORDER BY epochDay")
    fun observeDaily(type: String, fromDay: Long, toDay: Long): Flow<List<DailyEntity>>

    @Query("SELECT * FROM sample WHERE type = :type AND startMs >= :fromMs AND startMs < :toMs ORDER BY startMs")
    fun observeSamples(type: String, fromMs: Long, toMs: Long): Flow<List<SampleEntity>>

    @Query("SELECT * FROM minute_agg WHERE type = :type AND minuteStartMs >= :fromMs AND minuteStartMs < :toMs ORDER BY minuteStartMs")
    fun observeAggs(type: String, fromMs: Long, toMs: Long): Flow<List<MinuteAggEntity>>

    /** Per local day sums of an interval type (steps, distance), using each row's own UTC offset. */
    @Query("SELECT (startMs / 1000 + offsetSec) / 86400 AS day, SUM(value) AS total FROM sample WHERE type = :type AND startMs >= :fromMs GROUP BY day ORDER BY day")
    fun observeDailySums(type: String, fromMs: Long): Flow<List<DaySum>>

    @Query("SELECT MAX(finishedMs) FROM sync_run")
    fun observeLastSync(): Flow<Long?>

    // ---- Phase 3: logs, session notes, tags ----
    @Query("SELECT * FROM session WHERE remoteName = :name") fun observeSession(name: String): Flow<SessionEntity?>
    @Upsert suspend fun upsertLog(e: LogEntity)
    @Query("SELECT * FROM log WHERE id = :id") suspend fun log(id: String): LogEntity?
    @Query("DELETE FROM log WHERE id = :id") suspend fun deleteLog(id: String)
    @Query("SELECT * FROM log WHERE id = :id AND deleted = 0") fun observeLog(id: String): Flow<LogEntity?>
    @Query("SELECT * FROM log WHERE deleted = 0 AND endMs > :fromMs AND startMs < :toMs ORDER BY startMs DESC")
    fun observeLogs(fromMs: Long, toMs: Long): Flow<List<LogEntity>>
    @Query("SELECT * FROM log WHERE deleted = 1 OR writtenMs IS NULL OR updatedMs > writtenMs ORDER BY createdMs")
    suspend fun pendingLogs(): List<LogEntity>
    @Query("SELECT COUNT(*) FROM log WHERE deleted = 1 OR writtenMs IS NULL OR updatedMs > writtenMs")
    fun observePendingCount(): Flow<Int>
    @Query("UPDATE log SET remoteName = :remoteName, writtenMs = :atMs, writeError = NULL, writeAttempts = 0 WHERE id = :id")
    suspend fun markLogWritten(id: String, remoteName: String?, atMs: Long)
    @Query("UPDATE log SET writeError = :message, writeAttempts = writeAttempts + 1 WHERE id = :id")
    suspend fun markLogFailed(id: String, message: String)
    @Query("SELECT remoteName FROM log WHERE remoteName IS NOT NULL") fun observeWrittenNames(): Flow<List<String>>

    @Upsert suspend fun upsertNote(e: SessionNoteEntity)
    @Query("SELECT * FROM session_note WHERE remoteName = :name") suspend fun note(name: String): SessionNoteEntity?
    @Query("SELECT * FROM session_note") fun observeNotes(): Flow<List<SessionNoteEntity>>

    @Upsert suspend fun upsertCalendarRule(e: CalendarRuleEntity)
    @Query("DELETE FROM calendar_rule WHERE titleKey = :key") suspend fun deleteCalendarRule(key: String)
    @Query("SELECT * FROM calendar_rule") fun observeCalendarRules(): Flow<List<CalendarRuleEntity>>

    @Upsert suspend fun upsertTag(e: TagEntity)
    @Query("SELECT COUNT(*) FROM tag") suspend fun tagCount(): Int
    @Query("SELECT * FROM tag WHERE archived = 0 ORDER BY sort, name") fun observeTags(): Flow<List<TagEntity>>
    @Upsert suspend fun upsertMark(e: TagMarkEntity)
    @Query("DELETE FROM tag_mark WHERE tag = :tag AND localEpochDay = :day") suspend fun deleteMark(tag: String, day: Long)
    @Query("SELECT * FROM tag_mark WHERE localEpochDay BETWEEN :fromDay AND :toDay") fun observeMarks(fromDay: Long, toDay: Long): Flow<List<TagMarkEntity>>

    /** Highest heart rate in the data since [fromMs] (full-detail samples and per-minute maxima). */
    @Query("SELECT MAX(v) FROM (SELECT MAX(value) AS v FROM sample WHERE type = :type AND startMs >= :fromMs UNION ALL SELECT MAX(max) AS v FROM minute_agg WHERE type = :type AND minuteStartMs >= :fromMs)")
    fun observeMax(type: String, fromMs: Long): Flow<Double?>
}
