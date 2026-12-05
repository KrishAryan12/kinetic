package dev.kinetic.local

import dev.kinetic.analytics.Fix
import dev.kinetic.analytics.Sport
import dev.kinetic.analytics.Track
import dev.kinetic.analytics.TrackAnalysis
import dev.kinetic.analytics.TrackCodec
import dev.kinetic.health.LogKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

/** A saved route, decoded and analysed. */
data class SavedTrack(val id: String, val logId: String, val analysis: TrackAnalysis, val baro: Boolean)

/** A personal record: the best time for an effort distance in one sport, and where it came from. */
data class Record(val sport: Sport, val label: String, val ms: Long, val logId: String, val atMs: Long)

/**
 * Recorded routes, kept in the encrypted database like everything else. Location never leaves the phone: routes are
 * drawn on the phone with no map tiles, and Google Health gets only the session (type, time, distance via steps/load).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TrackRepository(private val holder: DatabaseHolder, private val logs: LogRepository, private val clock: () -> Long = System::currentTimeMillis) {
    private val dao: Flow<KineticDao> = holder.db.filterNotNull().map { it.dao() }
    /** Recording happens with or without a screen open, so this opens the database itself if needed. */
    private suspend fun d(): KineticDao = (holder.db.value ?: holder.get(false)).dao()

    /** Crash-safe draft while recording: rewritten every few seconds. */
    suspend fun saveDraft(id: String, sport: Sport, baro: Boolean, points: List<Fix>, distanceM: Double, movingMs: Long, gainM: Double) = withContext(Dispatchers.IO) {
        if (points.isEmpty()) return@withContext
        d().upsertTrack(TrackEntity(id, null, sport.type, "RECORDING", points.first().t, points.last().t, distanceM, movingMs, gainM, baro, null, TrackCodec.encode(points), clock()))
    }

    suspend fun draft(): TrackEntity? = withContext(Dispatchers.IO) { d().draftTrack() }
    suspend fun discard(id: String) = withContext(Dispatchers.IO) { d().deleteTrack(id) }

    /**
     * Finishes a recording: saves it as an ACTIVITY log (so it counts everywhere activities do, and is written to
     * Google Health when write-back is on) and stores the route against it. Returns the log id.
     */
    suspend fun finish(id: String, sport: Sport, baro: Boolean, points: List<Fix>, title: String?, rpe: Int?, notes: String?): String = withContext(Dispatchers.IO) {
        val a = Track.analyze(points, sport, baro)
        val start = points.first().t; val end = points.last().t
        val hour = Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault()).hour
        val logId = logs.save(null, LogKind.ACTIVITY, sport.type, title ?: Track.title(sport, hour), start, end, rpe = rpe, notes = notes)
        val efforts = a.efforts.joinToString(";") { "${it.label}=${it.movingMs}" }.ifEmpty { null }
        d().upsertTrack(TrackEntity(id, logId, sport.type, "DONE", start, end, a.distanceM, a.movingMs, a.gainM, baro, efforts, TrackCodec.encode(points), clock()))
        logId
    }

    /**
     * Changes what a saved recording was (e.g. a motorcycle ride recorded as a bike ride). Distance, moving time and
     * best efforts are recomputed with the new sport's rules; an automatic title follows the new sport.
     */
    suspend fun changeSport(logId: String, sport: Sport) = withContext(Dispatchers.IO) {
        val dao = d()
        val t = dao.trackForLog(logId) ?: return@withContext
        if (t.sport == sport.type) return@withContext
        val a = Track.analyze(TrackCodec.decode(t.points), sport, t.baro)
        dao.upsertTrack(t.copy(sport = sport.type, distanceM = a.distanceM, movingMs = a.movingMs, gainM = a.gainM,
            efforts = a.efforts.joinToString(";") { "${it.label}=${it.movingMs}" }.ifEmpty { null }, updatedMs = clock()))
        val log = dao.log(logId) ?: return@withContext
        val hour = Instant.ofEpochMilli(t.startMs).atZone(ZoneId.systemDefault()).hour
        val old = Sport.of(t.sport)
        // Titles Kinetic made itself ("Evening Ride", and the old "Evening Ride" label too) follow the sport; yours stay.
        val auto = old != null && log.title in setOf(Track.title(old, hour), "${Track.title(old, hour).substringBefore(' ')} ${old.label}")
        logs.save(logId, LogKind.ACTIVITY, sport.type, if (auto) Track.title(sport, hour) else log.title, log.startMs, log.endMs, log.rpe, log.notes)
    }

    fun forLog(logId: String): Flow<SavedTrack?> = dao.flatMapLatest { it.observeTrackForLog(logId) }.map { e ->
        e?.let { t -> Sport.of(t.sport)?.let { sp -> SavedTrack(t.id, logId, Track.analyze(TrackCodec.decode(t.points), sp, t.baro), t.baro) } }
    }.flowOn(Dispatchers.Default)

    val summaries: Flow<List<TrackSummary>> = dao.flatMapLatest { it.observeTrackSummaries() }

    /** Routes overlapping a time range (a day), decoded. */
    fun between(fromMs: Long, toMs: Long): Flow<List<SavedTrack>> = dao.flatMapLatest { it.observeTracksBetween(fromMs, toMs) }.map { l ->
        l.mapNotNull { t -> val sp = Sport.of(t.sport) ?: return@mapNotNull null; SavedTrack(t.id, t.logId ?: return@mapNotNull null, Track.analyze(TrackCodec.decode(t.points), sp, t.baro), t.baro) }
    }.flowOn(Dispatchers.Default)

    companion object {
        fun efforts(s: String?): Map<String, Long> = s?.split(';')?.mapNotNull { p ->
            val i = p.lastIndexOf('='); if (i <= 0) null else p.substring(i + 1).toLongOrNull()?.let { p.substring(0, i) to it }
        }?.toMap().orEmpty()

        /** Best time per sport and effort across all routes. */
        fun records(all: List<TrackSummary>): List<Record> = all.flatMap { t ->
            val sp = Sport.of(t.sport) ?: return@flatMap emptyList()
            efforts(t.efforts).map { (label, ms) -> Record(sp, label, ms, t.logId ?: "", t.startMs) }
        }.groupBy { it.sport to it.label }.map { (_, v) -> v.minBy { it.ms } }

        /** Rank (1 = fastest ever) of [ms] for this sport/effort among all routes, counting only earlier ones and itself. */
        fun rank(all: List<TrackSummary>, sport: Sport, label: String, ms: Long, atMs: Long): Int =
            1 + all.count { it.sport == sport.type && it.startMs < atMs && (efforts(it.efforts)[label] ?: Long.MAX_VALUE) < ms }
    }
}
