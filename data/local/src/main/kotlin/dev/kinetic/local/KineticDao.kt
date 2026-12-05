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

    @Query("SELECT * FROM sample WHERE type = :type AND startMs >= :fromMs AND startMs < :toMs ORDER BY startMs")
    suspend fun samples(type: String, fromMs: Long, toMs: Long): List<SampleEntity>

    /** One cheap row per day (count, sum, latest start): lets the repository recompute only the days that changed. */
    @Query("SELECT (startMs + :offsetMs) / 86400000 AS day, COUNT(*) AS n, SUM(value) AS total, MAX(startMs) AS lastStart, MAX(endMs) AS lastEnd " +
        "FROM sample WHERE type = :type AND startMs >= :fromMs AND startMs < :toMs GROUP BY day")
    fun observeDayPrints(type: String, offsetMs: Long, fromMs: Long, toMs: Long): Flow<List<DayPrint>>

    @Query("SELECT * FROM minute_agg WHERE type = :type AND minuteStartMs >= :fromMs AND minuteStartMs < :toMs ORDER BY minuteStartMs")
    fun observeAggs(type: String, fromMs: Long, toMs: Long): Flow<List<MinuteAggEntity>>

    /** Live passes run every minute while the app is open; keep a day of them for the sync log. */
    @Query("DELETE FROM sync_run WHERE trigger LIKE 'live:%' AND finishedMs < :beforeMs")
    suspend fun pruneLiveRuns(beforeMs: Long)

    @Query("SELECT MAX(finishedMs) FROM sync_run")
    fun observeLastSync(): Flow<Long?>

    @Query("SELECT MAX(finishedMs) FROM sync_run WHERE trigger NOT LIKE 'live:%'")
    suspend fun lastFullSync(): Long?

    @Query("SELECT MAX(startMs) FROM sample WHERE type = :type AND startMs >= :sinceMs")
    suspend fun latestSampleMs(type: String, sinceMs: Long): Long?

    // ---- Phase 3: logs, session notes, tags ----
    @Query("SELECT * FROM session WHERE remoteName = :name") fun observeSession(name: String): Flow<SessionEntity?>
    // ---- Recorded routes ----
    @Upsert suspend fun upsertTrack(e: TrackEntity)
    @Query("SELECT * FROM track WHERE id = :id") suspend fun track(id: String): TrackEntity?
    @Query("SELECT * FROM track WHERE logId = :logId AND state = 'DONE' LIMIT 1") suspend fun trackForLog(logId: String): TrackEntity?
    @Query("SELECT * FROM track WHERE state = 'RECORDING' ORDER BY startMs DESC LIMIT 1") suspend fun draftTrack(): TrackEntity?
    @Query("SELECT * FROM track WHERE logId = :logId AND state = 'DONE' LIMIT 1") fun observeTrackForLog(logId: String): Flow<TrackEntity?>
    @Query("SELECT t.id, t.logId, t.sport, t.startMs, t.endMs, t.distanceM, t.movingMs, t.gainM, t.efforts FROM track t JOIN log l ON l.id = t.logId WHERE t.state = 'DONE' AND l.deleted = 0 ORDER BY t.startMs DESC")
    fun observeTrackSummaries(): Flow<List<TrackSummary>>
    @Query("SELECT t.* FROM track t JOIN log l ON l.id = t.logId WHERE t.state = 'DONE' AND l.deleted = 0 AND t.startMs < :toMs AND t.endMs > :fromMs ORDER BY t.startMs")
    fun observeTracksBetween(fromMs: Long, toMs: Long): Flow<List<TrackEntity>>
    @Query("DELETE FROM track WHERE id = :id") suspend fun deleteTrack(id: String)

    // ---- Road trips ----
    @Upsert suspend fun upsertTrip(e: TripEntity)
    @Query("SELECT * FROM trip WHERE id = :id") suspend fun trip(id: String): TripEntity?
    @Query("SELECT * FROM trip WHERE id = :id") fun observeTrip(id: String): Flow<TripEntity?>
    @Query("SELECT * FROM trip WHERE active = 1 LIMIT 1") fun observeActiveTrip(): Flow<TripEntity?>
    @Query("SELECT * FROM trip WHERE active = 1 LIMIT 1") suspend fun activeTrip(): TripEntity?
    @Query("UPDATE trip SET active = CASE WHEN id = :id THEN 1 ELSE 0 END") suspend fun setActiveTrip(id: String?)
    @Query("DELETE FROM trip WHERE id = :id") suspend fun deleteTrip(id: String)
    @Query("DELETE FROM trip_leg WHERE tripId = :id") suspend fun deleteTripLegs(id: String)
    @Upsert suspend fun upsertLeg(e: TripLegEntity)
    @Query("DELETE FROM trip_leg WHERE tripId = :tripId AND trackId = :trackId") suspend fun deleteLeg(tripId: String, trackId: String)
    @Query("SELECT tripId FROM trip_leg WHERE trackId = :trackId") fun observeTripsOfTrack(trackId: String): Flow<List<String>>
    @Query("""SELECT p.id, p.name, p.active, p.createdMs, COUNT(t.id) AS legs, SUM(t.distanceM) AS distanceM, SUM(t.movingMs) AS movingMs,
        SUM(t.gainM) AS gainM, MIN(t.startMs) AS startMs, MAX(t.endMs) AS endMs
        FROM trip p LEFT JOIN trip_leg l ON l.tripId = p.id
        LEFT JOIN track t ON t.id = l.trackId AND t.state = 'DONE' AND t.logId IN (SELECT id FROM log WHERE deleted = 0)
        GROUP BY p.id ORDER BY p.active DESC, COALESCE(MAX(t.endMs), p.createdMs) DESC""")
    fun observeTripSummaries(): Flow<List<TripSummary>>
    @Query("""SELECT t.* FROM track t JOIN trip_leg l ON l.trackId = t.id JOIN log g ON g.id = t.logId
        WHERE l.tripId = :tripId AND t.state = 'DONE' AND g.deleted = 0 ORDER BY t.startMs""")
    fun observeTripTracks(tripId: String): Flow<List<TrackEntity>>
    @Query("SELECT g.id AS id, g.title AS title FROM log g JOIN track t ON t.logId = g.id JOIN trip_leg l ON l.trackId = t.id WHERE l.tripId = :tripId")
    fun observeTripTitles(tripId: String): Flow<List<LogTitle>>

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

    @Insert suspend fun insertMealItems(items: List<MealItemEntity>)
    @Query("DELETE FROM meal_item WHERE logId = :logId") suspend fun deleteMealItems(logId: String)
    @Query("SELECT * FROM meal_item WHERE logId = :logId ORDER BY id") fun observeMealItems(logId: String): Flow<List<MealItemEntity>>
    @Query("SELECT * FROM meal_item WHERE logId IN (:ids) ORDER BY id") suspend fun mealItems(ids: List<String>): List<MealItemEntity>
    @Upsert suspend fun upsertSavedDish(e: SavedDishEntity)
    @Query("DELETE FROM saved_dish WHERE id = :id") suspend fun deleteSavedDish(id: String)
    @Query("SELECT * FROM saved_dish ORDER BY uses DESC, name") fun observeSavedDishes(): Flow<List<SavedDishEntity>>
    @Query("UPDATE saved_dish SET uses = uses + 1, lastUsedMs = :now WHERE id = :id") suspend fun useSavedDish(id: String, now: Long)
    @Upsert suspend fun upsertMealPhoto(e: MealPhotoEntity)
    @Query("SELECT * FROM meal_photo WHERE logId = :logId") fun observeMealPhoto(logId: String): Flow<MealPhotoEntity?>
    @Query("SELECT * FROM meal_photo") suspend fun mealPhotos(): List<MealPhotoEntity>
    @Query("DELETE FROM meal_photo WHERE logId = :logId") suspend fun deleteMealPhoto(logId: String)

    @Upsert suspend fun upsertExperiment(e: ExperimentEntity)
    @Query("DELETE FROM experiment WHERE id = :id") suspend fun deleteExperiment(id: String)
    @Query("DELETE FROM experiment_day WHERE experimentId = :id") suspend fun deleteExperimentDays(id: String)
    @Query("SELECT * FROM experiment ORDER BY startDay DESC") fun observeExperiments(): Flow<List<ExperimentEntity>>
    @Upsert suspend fun upsertExperimentDay(e: ExperimentDayEntity)
    @Query("SELECT * FROM experiment_day") fun observeExperimentDays(): Flow<List<ExperimentDayEntity>>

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

    /** One-shot [observeMax]: the scan is long (months of samples), so it's never re-run on every write. */
    @Query("SELECT MAX(v) FROM (SELECT MAX(value) AS v FROM sample WHERE type = :type AND startMs >= :fromMs UNION ALL SELECT MAX(max) AS v FROM minute_agg WHERE type = :type AND minuteStartMs >= :fromMs)")
    suspend fun maxOnce(type: String, fromMs: Long): Double?
}

/** Fingerprint of one day's samples of one type. */
data class DayPrint(val day: Long, val n: Int, val total: Double, val lastStart: Long, val lastEnd: Long)
