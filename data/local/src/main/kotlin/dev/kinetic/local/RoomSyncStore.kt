package dev.kinetic.local

import androidx.room.withTransaction
import dev.kinetic.analytics.Retention
import dev.kinetic.health.SyncEngine
import dev.kinetic.health.SyncStore
import dev.kinetic.health.TypeSyncState
import dev.kinetic.model.DailyRecord
import dev.kinetic.model.HealthType
import dev.kinetic.model.SampleRecord
import dev.kinetic.model.SessionRecord
import dev.kinetic.model.Source

class RoomSyncStore(private val db: KineticDatabase) : SyncStore {
    private val dao = db.dao()

    override suspend fun state(type: HealthType) = dao.state(type.id)?.toModel()
    override suspend fun latestSampleMs(type: HealthType, sinceMs: Long): Long? = dao.latestSampleMs(type.id, sinceMs)
    override suspend fun saveState(state: TypeSyncState) = dao.upsertState(state.toEntity())
    override suspend fun upsertSamples(records: List<SampleRecord>) = records.chunked(5000).forEach { c -> dao.upsertSamples(c.map { it.toEntity() }) }
    override suspend fun upsertSessions(records: List<SessionRecord>) = dao.upsertSessions(records.map { it.toEntity() })
    override suspend fun upsertDaily(records: List<DailyRecord>) = dao.upsertDaily(records.map { it.toEntity() })
    override suspend fun liveSessionNames(type: HealthType, fromMs: Long, toMs: Long) = dao.liveSessionNames(type.id, fromMs, toMs).toSet()
    override suspend fun markSessionsDeleted(names: Set<String>, atMs: Long) = names.chunked(500).forEach { dao.markDeleted(it, atMs) }
    override suspend fun putRaw(type: HealthType, fetchedAtMs: Long, json: String) = dao.insertRaw(RawPayloadEntity(type = type.id, fetchedMs = fetchedAtMs, json = json))

    /**
     * Tiered retention: compacts full-resolution samples older than each type's detail window into per-minute
     * aggregates, and expires raw payloads. Returns rows compacted.
     */
    suspend fun applyRetention(nowMs: Long, rawTtlMs: Long = 3 * 86_400_000L): Int {
        var compacted = 0
        for (type in HealthType.entries) {
            val cutoff = Retention.detailCutoffMs(type, nowMs) ?: continue
            while (true) {
                val batch = dao.samplesBefore(type.id, cutoff, 20_000)
                if (batch.isEmpty()) break
                val last = batch.last().startMs
                // Only whole minutes, so a later batch never re-aggregates a partial minute.
                val minuteEnd = if (batch.size < 20_000) cutoff else last - Math.floorMod(last, 60_000L)
                val rows = batch.filter { it.startMs < minuteEnd }
                if (rows.isEmpty()) break
                db.withTransaction {
                    dao.upsertAggs(Retention.compactToMinutes(rows.map { it.toModel() }).map { a ->
                        MinuteAggEntity(a.type.id, a.minuteStartMs, a.offsetSec, a.source.key, a.count, a.min, a.max, a.mean)
                    })
                    dao.deleteSamplesBefore(type.id, minuteEnd)
                }
                compacted += rows.size
                if (minuteEnd == cutoff) break
            }
        }
        dao.expireRaw(nowMs - rawTtlMs)
        return compacted
    }
}

// ---- mapping ----

internal fun SampleRecord.toEntity() = SampleEntity(type.id, startMs, endMs, offsetSec, value, field, source.key)
internal fun SampleEntity.toModel() = SampleRecord(HealthType.byId(type)!!, startMs, endMs, offsetSec, value, field, Source.parse(source))

internal fun SessionRecord.toEntity() = SessionEntity(
    remoteName = remoteName, type = type.id, startMs = startMs, endMs = endMs,
    startOffsetSec = startOffsetSec, endOffsetSec = endOffsetSec, keyMs = SyncEngine.keyTime(this),
    localEpochDay = localDate.toEpochDay(), subtype = subtype, title = title, source = source.key,
    updateTimeMs = updateTimeMs, payloadJson = payloadJson, deleted = false, deletedAtMs = null,
)

internal fun DailyRecord.toEntity() = DailyEntity(type.id, date.toEpochDay(), value, field, source.key)

internal fun SyncStateEntity.toModel() = TypeSyncState(
    HealthType.byId(type)!!, filterField, backfilledToMs, backfillDone, emptyChunks, syncedUntilMs,
    lastSuccessMs, lastErrorMs, lastError, lastRunRecords, unsupported,
)

internal fun TypeSyncState.toEntity() = SyncStateEntity(
    type.id, filterField, backfilledToMs, backfillDone, emptyChunks, syncedUntilMs,
    lastSuccessMs, lastErrorMs, lastError, lastRunRecords, unsupported,
)
