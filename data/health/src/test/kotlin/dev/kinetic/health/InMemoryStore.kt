package dev.kinetic.health

import dev.kinetic.model.DailyRecord
import dev.kinetic.model.HealthType
import dev.kinetic.model.SampleRecord
import dev.kinetic.model.SessionRecord

/** Test double with the same natural keys as the Room store. */
class InMemoryStore : SyncStore {
    val states = mutableMapOf<HealthType, TypeSyncState>()
    val samples = linkedMapOf<String, SampleRecord>()
    val sessions = linkedMapOf<String, SessionRecord>()
    val deleted = mutableSetOf<String>()
    val daily = linkedMapOf<String, DailyRecord>()
    var rawPages = 0

    override suspend fun state(type: HealthType) = states[type]
    override suspend fun saveState(state: TypeSyncState) { states[state.type] = state }
    override suspend fun upsertSamples(records: List<SampleRecord>) {
        records.forEach { samples["${it.type}|${it.startMs}|${it.endMs}|${it.source.key}"] = it }
    }
    override suspend fun upsertSessions(records: List<SessionRecord>) {
        records.forEach { sessions[it.remoteName] = it; deleted -= it.remoteName }
    }
    override suspend fun upsertDaily(records: List<DailyRecord>) {
        records.forEach { daily["${it.type}|${it.date}|${it.source.key}"] = it }
    }
    override suspend fun latestSampleMs(type: HealthType, sinceMs: Long): Long? = samples.values.filter { it.type == type && it.startMs >= sinceMs }.maxOfOrNull { it.startMs }
    override suspend fun liveSessionNames(type: HealthType, fromMs: Long, toMs: Long) =
        sessions.values.filter { it.type == type && it.remoteName !in deleted && SyncEngine.keyTime(it) in fromMs until toMs }
            .map { it.remoteName }.toSet()
    override suspend fun markSessionsDeleted(names: Set<String>, atMs: Long) { deleted += names }
    override suspend fun putRaw(type: HealthType, fetchedAtMs: Long, json: String) { rawPages++ }

    fun samplesOf(t: HealthType) = samples.values.filter { it.type == t }
    fun sessionsOf(t: HealthType) = sessions.values.filter { it.type == t && it.remoteName !in deleted }
}
