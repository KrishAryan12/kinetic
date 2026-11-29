package dev.kinetic.local

import dev.kinetic.analytics.Verdict
import dev.kinetic.health.LogKind
import dev.kinetic.health.PendingWrite
import dev.kinetic.health.WriteStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** Everything the user enters: logs, notes on detected sessions, daily tags. All stored in the encrypted database. */
@OptIn(ExperimentalCoroutinesApi::class)
class LogRepository(private val holder: DatabaseHolder, private val clock: () -> Long = { System.currentTimeMillis() }) {
    private val dao: Flow<KineticDao> = holder.db.filterNotNull().map { it.dao() }
    private suspend fun d() = dao.first()
    private val zone get() = ZoneId.systemDefault()

    fun logs(fromMs: Long, toMs: Long): Flow<List<LogEntity>> = dao.flatMapLatest { it.observeLogs(fromMs, toMs) }
    fun log(id: String): Flow<LogEntity?> = dao.flatMapLatest { it.observeLog(id) }
    val pendingCount: Flow<Int> = dao.flatMapLatest { it.observePendingCount() }

    /** Creates or updates a log. Returns its id. */
    suspend fun save(
        id: String?, kind: LogKind, type: String?, title: String?, startMs: Long, endMs: Long,
        rpe: Int? = null, notes: String? = null, kcal: Double? = null, ml: Double? = null, mealType: String? = null,
    ): String {
        val now = clock()
        val old = id?.let { d().log(it) }
        val off = zone.rules.getOffset(Instant.ofEpochMilli(startMs)).totalSeconds
        val e = LogEntity(
            id = old?.id ?: UUID.randomUUID().toString(), kind = kind.name, type = type, title = title?.trim()?.ifBlank { null },
            startMs = startMs, endMs = maxOf(endMs, startMs), offsetSec = off,
            localEpochDay = Instant.ofEpochMilli(startMs).atZone(zone).toLocalDate().toEpochDay(),
            rpe = rpe, notes = notes?.trim()?.ifBlank { null }, kcal = kcal, ml = ml, mealType = mealType,
            createdMs = old?.createdMs ?: now, updatedMs = now,
            remoteName = old?.remoteName, writtenMs = old?.writtenMs, writeError = null, writeAttempts = old?.writeAttempts ?: 0,
        )
        d().upsertLog(e)
        return e.id
    }

    /** Local-only logs are removed at once; written ones are tombstoned until Google Health removes them too. */
    suspend fun delete(id: String) {
        val e = d().log(id) ?: return
        if (e.remoteName == null) d().deleteLog(id) else d().upsertLog(e.copy(deleted = true, updatedMs = clock()))
    }

    // ---- Notes on band-detected sessions ----
    val notes: Flow<List<SessionNoteEntity>> = dao.flatMapLatest { it.observeNotes() }

    suspend fun note(remoteName: String, verdict: Verdict? = null, typeOverride: String? = null, rpe: Int? = null, notes: String? = null, clearVerdict: Boolean = false) {
        val old = d().note(remoteName)
        d().upsertNote(
            SessionNoteEntity(
                remoteName,
                verdict = if (clearVerdict) null else verdict?.name ?: old?.verdict,
                typeOverride = typeOverride ?: old?.typeOverride,
                rpe = rpe ?: old?.rpe,
                notes = notes ?: old?.notes,
                updatedMs = clock(),
            )
        )
    }

    // ---- Tags ----
    val tags: Flow<List<TagEntity>> = dao.flatMapLatest { it.observeTags() }
    fun marks(from: LocalDate, to: LocalDate): Flow<List<TagMarkEntity>> = dao.flatMapLatest { it.observeMarks(from.toEpochDay(), to.toEpochDay()) }

    suspend fun ensureDefaultTags() {
        if (d().tagCount() > 0) return
        DEFAULT_TAGS.forEachIndexed { i, t -> d().upsertTag(TagEntity(t, clock(), i)) }
    }

    suspend fun addTag(name: String) { name.trim().takeIf { it.isNotEmpty() }?.let { d().upsertTag(TagEntity(it, clock(), 100)) } }

    suspend fun setTag(tag: String, day: LocalDate, on: Boolean) {
        if (on) d().upsertMark(TagMarkEntity(tag, day.toEpochDay(), clock())) else d().deleteMark(tag, day.toEpochDay())
    }

    companion object {
        val DEFAULT_TAGS = listOf("Alcohol", "Late caffeine", "Late meal", "Stress", "Sick", "Travel", "Sore", "Nap", "Screen late")
    }
}

/** [WriteStore] over the log table. */
class RoomWriteStore(private val db: KineticDatabase) : WriteStore {
    private val dao = db.dao()

    override suspend fun pendingWrites(): List<PendingWrite> = dao.pendingLogs().mapNotNull { e ->
        val kind = runCatching { LogKind.valueOf(e.kind) }.getOrNull() ?: return@mapNotNull null
        PendingWrite(
            id = e.id, kind = kind, type = e.type, title = e.title ?: dev.kinetic.analytics.ActivityTypes.label(e.type),
            startMs = e.startMs, endMs = e.endMs, offsetSec = e.offsetSec, kcal = e.kcal, ml = e.ml, mealType = e.mealType,
            notes = e.notes, remoteName = e.remoteName, deleted = e.deleted,
            dirty = e.writtenMs == null || e.updatedMs > e.writtenMs, attempts = e.writeAttempts,
        )
    }

    override suspend fun markWritten(id: String, remoteName: String?, atMs: Long) = dao.markLogWritten(id, remoteName, atMs)
    override suspend fun markFailed(id: String, message: String, atMs: Long) = dao.markLogFailed(id, message.take(300))
    override suspend fun purge(id: String) = dao.deleteLog(id)
}
