package dev.kinetic.health

import dev.kinetic.model.HealthType
import dev.kinetic.model.SessionRecord
import dev.kinetic.model.Shape
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.Instant
import java.time.ZoneId
import kotlin.math.ceil

data class SyncConfig(
    /** First incremental run starts this far back; older data comes from backfill. */
    val initialLookbackDays: Int = 7,
    /** Re-fetch overlap so late-arriving and edited data is picked up. */
    val sessionOverlapHours: Int = 72,
    val sampleOverlapHours: Int = 6,
    /** Backfill never goes further back than this. */
    val maxHistoryDays: Int = 3 * 365,
    /** Backfill stops after this many consecutive empty days. */
    val emptyDaysToStop: Int = 120,
    /** Sessions within this distance of the window start are not deleted (civil-time filter edges). */
    val deletionMarginHours: Int = 24,
)

data class TypeResult(val type: HealthType, val records: Int, val error: String? = null)

data class SyncReport(
    val startedMs: Long,
    val finishedMs: Long,
    val results: List<TypeResult>,
    /** The user must sign in again; sync stopped. */
    val authRequired: Boolean = false,
) {
    val records get() = results.sumOf { it.records }
    val errors get() = results.filter { it.error != null }
}

/** How far back a live pass may reach to catch a late watch upload. */
private const val LIVE_CATCHUP_MS = 6 * 3_600_000L

/**
 * Pulls Google Health into the local store.
 * - Incremental: [syncedUntil − overlap, now), every run, newest data first.
 * - Backfill: walks backwards in per-type chunks, a few per run, resumable via [TypeSyncState.backfilledToMs].
 * - Idempotent: records are upserted by natural keys, so overlap and retries never duplicate.
 * - Deletions: for sessions, a remote record missing from a fully fetched window is marked deleted.
 * - Filter discovery: tries candidate filter fields until the API accepts one, and remembers it.
 */
class SyncEngine(
    private val source: HealthSource,
    private val store: SyncStore,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val config: SyncConfig = SyncConfig(),
) {
    private val hour = 3_600_000L
    private val day = 24 * hour

    /** [sampleOverlapMs] overrides the sample re-fetch overlap for this run (the live pass uses a short one). */
    suspend fun run(types: List<HealthType>, backfillChunks: Int = 3, storeRaw: Boolean = true, sampleOverlapMs: Long? = null): SyncReport {
        val started = clock()
        val results = mutableListOf<TypeResult>()
        try {
            for (t in types) results += incremental(t, storeRaw, sampleOverlapMs)
            if (backfillChunks > 0) for (t in types) {
                var n = 0
                repeat(backfillChunks) { n += backfillChunk(t) }
                if (n > 0) results += TypeResult(t, n)
            }
        } catch (e: AuthRequiredException) {
            return SyncReport(started, clock(), results, authRequired = true)
        }
        return SyncReport(started, clock(), results.groupBy { it.type }.map { (t, rs) ->
            TypeResult(t, rs.sumOf { it.records }, rs.mapNotNull { it.error }.firstOrNull())
        })
    }

    suspend fun incremental(type: HealthType, storeRaw: Boolean = true, sampleOverlapMs: Long? = null): TypeResult {
        val st = store.state(type) ?: TypeSyncState(type)
        val now = clock()
        if (st.unsupported && (st.lastErrorMs ?: 0) > now - day) return TypeResult(type, 0, "unsupported: ${st.lastError}")
        val overlap = if (type.shape == Shape.SESSION || type.shape == Shape.DAILY) config.sessionOverlapHours * hour
            else sampleOverlapMs ?: (config.sampleOverlapHours * hour)
        var from = (st.syncedUntilMs ?: (now - config.initialLookbackDays * day)) - overlap
        // Live pass (short overlap) on a sample type: if the newest stored reading is older than the overlap, the
        // watch's upload is lagging. Reach back to just before that reading (at most 6 h) so the late batch is picked
        // up on the next pass, not an hour later by the full sync.
        // Only heart rate: it streams all day, so its newest reading marks where the watch's upload got to. Sparse types
        // (SpO2, skin temperature) have an hours-old newest reading by nature and would refetch hours every minute.
        if (sampleOverlapMs != null && type == HealthType.HEART_RATE && st.syncedUntilMs != null) {
            val floor = now - LIVE_CATCHUP_MS
            val latest = store.latestSampleMs(type, floor)
            val catchUp = maxOf(floor, (latest ?: floor) - 10 * 60_000L)
            if (catchUp < from) from = catchUp
        }
        val r = fetchWindow(type, st, from, now, storeRaw, detectDeletions = true)
        val next = r.state.copy(
            syncedUntilMs = if (r.error == null) now else r.state.syncedUntilMs,
            backfilledToMs = r.state.backfilledToMs ?: if (r.error == null) from else null,
            lastSuccessMs = if (r.error == null) now else r.state.lastSuccessMs,
            lastErrorMs = if (r.error != null) now else r.state.lastErrorMs,
            lastError = r.error ?: r.state.lastError.takeIf { r.state.unsupported },
            lastRunRecords = r.records,
        )
        store.saveState(next)
        return TypeResult(type, r.records, r.error)
    }

    /** Fetches one older chunk. Returns records stored (0 if done, failed or not started). */
    suspend fun backfillChunk(type: HealthType): Int {
        val st = store.state(type) ?: return 0
        if (st.backfillDone || st.unsupported) return 0
        val end = st.backfilledToMs ?: return 0
        val now = clock()
        val oldest = now - config.maxHistoryDays * day
        if (end <= oldest) { store.saveState(st.copy(backfillDone = true)); return 0 }
        val start = maxOf(end - type.backfillChunkDays * day, oldest)
        val r = fetchWindow(type, st, start, end, storeRaw = false, detectDeletions = false)
        if (r.error != null) {
            store.saveState(r.state.copy(lastErrorMs = now, lastError = "backfill: ${r.error}"))
            return 0
        }
        val empty = if (r.records == 0) r.state.emptyChunks + 1 else 0
        val stopAfter = ceil(config.emptyDaysToStop.toDouble() / type.backfillChunkDays).toInt()
        store.saveState(r.state.copy(backfilledToMs = start, emptyChunks = empty, backfillDone = empty >= stopAfter || start <= oldest))
        return r.records
    }

    private data class WindowResult(val state: TypeSyncState, val records: Int, val error: String?)

    private suspend fun fetchWindow(
        type: HealthType, st0: TypeSyncState, from: Long, to: Long, storeRaw: Boolean, detectDeletions: Boolean,
    ): WindowResult {
        if (type.shape == Shape.ROLLUP) return rollupWindow(type, st0, from, to, storeRaw)
        var st = st0
        val learned = FilterField.decode(st.filterField)
        val tries = (listOfNotNull(learned) + Filters.candidates(type)).distinct()
        val rejected = mutableListOf<String>()
        for (ff in tries) {
            val pageSize = if (type == HealthType.SLEEP || type == HealthType.EXERCISE) 25 else 10_000
            var token: String? = null
            var count = 0
            val seen = mutableSetOf<String>()
            var pages = 0
            while (true) {
                when (val r = source.list(type, ff.range(from, to, zone()), pageSize, token)) {
                    is ApiResult.Err -> {
                        if (r.isAuth) throw AuthRequiredException(r.toString())
                        if (r.isFilterRejected && pages == 0) { rejected += "${ff.field}: ${r.reason ?: r.message}"; break }
                        return WindowResult(st, count, r.toString())
                    }
                    is ApiResult.Ok -> {
                        pages++
                        if (storeRaw) store.putRaw(type, clock(), r.json.toString())
                        val pts = (r.json["dataPoints"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
                        count += store(type, pts, seen)
                        token = (r.json["nextPageToken"] as? JsonPrimitive)?.contentOrNull?.ifBlank { null }
                        if (token == null) {
                            if (st.filterField != ff.encode() || st.unsupported) st = st.copy(filterField = ff.encode(), unsupported = false)
                            if (detectDeletions && type.shape == Shape.SESSION) deleteMissing(type, from, to, seen)
                            return WindowResult(st, count, null)
                        }
                    }
                }
            }
        }
        return WindowResult(st.copy(unsupported = true), 0, "no filter accepted: ${rejected.joinToString("; ")}")
    }

    private suspend fun store(type: HealthType, points: List<JsonObject>, seenSessions: MutableSet<String>): Int {
        val parsed = points.mapNotNull { DataPointParser.parse(type, it) }
        val samples = parsed.filterIsInstance<Parsed.Sample>().map { it.r }
        val sessions = parsed.filterIsInstance<Parsed.Session>().map { it.r }
        val daily = parsed.filterIsInstance<Parsed.Daily>().map { it.r }
        if (samples.isNotEmpty()) store.upsertSamples(samples)
        if (sessions.isNotEmpty()) { store.upsertSessions(sessions); sessions.mapTo(seenSessions) { it.remoteName } }
        if (daily.isNotEmpty()) store.upsertDaily(daily)
        return parsed.size
    }

    private suspend fun deleteMissing(type: HealthType, from: Long, to: Long, seen: Set<String>) {
        val safeFrom = from + config.deletionMarginHours * hour
        if (safeFrom >= to) return
        val gone = store.liveSessionNames(type, safeFrom, to) - seen
        if (gone.isNotEmpty()) store.markSessionsDeleted(gone, clock())
    }

    private suspend fun rollupWindow(type: HealthType, st: TypeSyncState, from: Long, to: Long, storeRaw: Boolean): WindowResult {
        // Rollups use hourly buckets aligned to the hour; max range 14 days for total-calories (docs).
        val start = from - Math.floorMod(from, hour)
        var count = 0
        var cursor = start
        while (cursor < to) {
            val end = minOf(cursor + 14 * day, to)
            var token: String? = null
            do {
                when (val r = source.rollUp(type, cursor, end, 3600, token)) {
                    is ApiResult.Err -> {
                        if (r.isAuth) throw AuthRequiredException(r.toString())
                        return WindowResult(st, count, r.toString())
                    }
                    is ApiResult.Ok -> {
                        if (storeRaw) store.putRaw(type, clock(), r.json.toString())
                        val buckets = (r.json["rollupDataPoints"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
                        val recs = buckets.mapNotNull { b ->
                            val bStart = (b["startTime"] as? JsonPrimitive)?.contentOrNull?.let { runCatching { Instant.parse(it) }.getOrNull() }
                            val off = bStart?.let { zone().rules.getOffset(it).totalSeconds } ?: 0
                            DataPointParser.parseRollup(type, b, off)
                        }
                        if (recs.isNotEmpty()) store.upsertSamples(recs)
                        count += recs.size
                        token = (r.json["nextPageToken"] as? JsonPrimitive)?.contentOrNull?.ifBlank { null }
                    }
                }
            } while (token != null)
            cursor = end
        }
        return WindowResult(st, count, null)
    }

    private fun JsonArray?.orEmpty(): List<kotlinx.serialization.json.JsonElement> = this ?: emptyList()

    companion object {
        /** Exposed for tests: which of [sessions] fall in [from, to) by the type's key time. */
        fun keyTime(s: SessionRecord) = if (s.type == HealthType.SLEEP) s.endMs else s.startMs
    }
}
