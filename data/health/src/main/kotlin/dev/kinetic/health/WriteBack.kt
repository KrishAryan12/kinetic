package dev.kinetic.health

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

enum class LogKind(val typeId: String, val union: String, val patchable: Boolean) {
    ACTIVITY("exercise", "exercise", true),
    /** Anonymous-food nutrition logs are "not editable" per the docs, so edits delete and re-create. */
    MEAL("nutrition-log", "nutritionLog", false),
    WATER("hydration-log", "hydrationLog", true),
}

/** One local log as the write-back engine sees it. */
data class PendingWrite(
    val id: String,
    val kind: LogKind,
    val type: String?,
    val title: String?,
    val startMs: Long,
    val endMs: Long,
    val offsetSec: Int,
    val kcal: Double? = null,
    val ml: Double? = null,
    val mealType: String? = null,
    val notes: String? = null,
    val remoteName: String? = null,
    val deleted: Boolean = false,
    /** Changed locally since it was last written. */
    val dirty: Boolean = true,
    /** Earlier attempts that ended without a confirmed remote name (a create may have landed anyway). */
    val attempts: Int = 0,
)

interface WriteStore {
    /** Logs that are new, edited or deleted since their last successful write. */
    suspend fun pendingWrites(): List<PendingWrite>
    suspend fun markWritten(id: String, remoteName: String?, atMs: Long)
    suspend fun markFailed(id: String, message: String, atMs: Long)
    /** Remove a deleted log for good once Google Health no longer has it. */
    suspend fun purge(id: String)
}

data class WriteReport(val written: Int, val deleted: Int, val failed: Int, val authRequired: Boolean, val errors: List<String>)

/** Request bodies for writes. Field names verified against the v4 reference on 2026-11-30. */
object WriteBodies {
    private fun offset(sec: Int) = "${sec}s"

    fun interval(startMs: Long, endMs: Long, offsetSec: Int) = buildJsonObject {
        put("startTime", Instant.ofEpochMilli(startMs).toString()); put("startUtcOffset", offset(offsetSec))
        put("endTime", Instant.ofEpochMilli(endMs).toString()); put("endUtcOffset", offset(offsetSec))
    }

    fun of(w: PendingWrite): JsonObject = buildJsonObject {
        when (w.kind) {
            LogKind.ACTIVITY -> put("exercise", buildJsonObject {
                put("interval", interval(w.startMs, w.endMs, w.offsetSec))
                put("exerciseType", w.type ?: "OTHER")
                // Required; the API replaces it with its own name for every type except OTHER.
                put("displayName", w.title ?: "Activity")
                put("metricsSummary", buildJsonObject { })
                w.notes?.takeIf { it.isNotBlank() }?.let { put("notes", it) }
            })
            LogKind.MEAL -> put("nutritionLog", buildJsonObject {
                put("interval", interval(w.startMs, maxOf(w.endMs, w.startMs + 60_000), w.offsetSec))
                put("foodDisplayName", w.title ?: "Meal")
                w.kcal?.let { put("energy", buildJsonObject { put("kcal", it) }) }
                w.mealType?.let { put("mealType", it) }
            })
            LogKind.WATER -> put("hydrationLog", buildJsonObject {
                put("interval", interval(w.startMs, maxOf(w.endMs, w.startMs + 60_000), w.offsetSec))
                put("amountConsumed", buildJsonObject { put("milliliters", w.ml ?: 0.0); put("userProvidedUnit", "MILLILITER") })
            })
        }
    }

    /** The created DataPoint's name from an Operation: `response.name` once `done`. Null if not (yet) known. */
    fun createdName(op: JsonObject): String? = op["response"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
}

/**
 * Pushes local logs to Google Health. Opt-in (Settings.writeBack, off by default); runs after each sync.
 *  - new → create; the name comes from the Operation, or is found by listing Kinetic's own records (self-sources);
 *  - edited → patch (nutrition: delete + create, since anonymous meals aren't editable); a 404 re-creates;
 *  - deleted → batchDelete, then purge locally;
 *  - a failed create is checked against self-sources before trying again, so a create that landed despite an error
 *    is not duplicated.
 */
class WriteBackEngine(private val api: HealthWriter, private val store: WriteStore, private val clock: () -> Long) {

    suspend fun run(): WriteReport {
        var written = 0; var deleted = 0; var failed = 0
        val errors = mutableListOf<String>()
        try {
            for (w in store.pendingWrites()) {
                val outcome = runCatching { one(w) }.getOrElse { e -> if (e is AuthRequiredException) throw e; "error: ${e.message}" }
                when (outcome) {
                    null -> if (w.deleted) deleted++ else written++
                    else -> { failed++; errors += "${w.kind.typeId}: $outcome"; store.markFailed(w.id, outcome, clock()) }
                }
            }
        } catch (e: AuthRequiredException) {
            return WriteReport(written, deleted, failed, authRequired = true, errors = errors + "sign-in needed")
        }
        return WriteReport(written, deleted, failed, authRequired = false, errors = errors)
    }

    /** Returns null on success, or a short failure message. */
    private suspend fun one(w: PendingWrite): String? {
        var name = w.remoteName ?: if (w.attempts > 0) find(w) else null
        if (w.deleted) {
            if (name != null) when (val r = api.batchDelete(w.kind.typeId, listOf(name))) {
                is ApiResult.Ok -> Unit
                is ApiResult.Err -> if (r.code != 404) return r.toString()
            }
            store.purge(w.id); return null
        }
        if (name != null && !w.dirty) { store.markWritten(w.id, name, clock()); return null }
        if (name != null) {
            if (w.kind.patchable) {
                when (val r = api.patch(name, WriteBodies.of(w).withName(name))) {
                    is ApiResult.Ok -> { store.markWritten(w.id, name, clock()); return null }
                    is ApiResult.Err -> if (r.code != 404) return r.toString() // gone remotely → create again below
                }
            } else {
                (api.batchDelete(w.kind.typeId, listOf(name)) as? ApiResult.Err)?.let { if (it.code != 404) return it.toString() }
            }
            name = null
        }
        return when (val r = api.create(w.kind.typeId, WriteBodies.of(w))) {
            is ApiResult.Err -> r.toString()
            is ApiResult.Ok -> { store.markWritten(w.id, WriteBodies.createdName(r.json) ?: find(w), clock()); null }
        }
    }

    private fun JsonObject.withName(name: String) = JsonObject(this + ("name" to kotlinx.serialization.json.JsonPrimitive(name)))

    /** Looks for this log among Kinetic's own records in Google Health (same kind, start and end within a minute). */
    suspend fun find(w: PendingWrite): String? {
        val filter = if (w.kind == LogKind.ACTIVITY) {
            val f = { ms: Long -> LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneOffset.ofTotalSeconds(w.offsetSec)).withNano(0).toString() }
            "exercise.interval.civil_start_time >= \"${f(w.startMs - 120_000)}\" AND exercise.interval.civil_start_time < \"${f(w.startMs + 120_000)}\""
        } else null
        var token: String? = null
        repeat(4) {
            val r = api.listSelf(w.kind.typeId, filter, token) as? ApiResult.Ok ?: return null
            val pts = r.json["dataPoints"]?.jsonArray ?: return null
            pts.map { it.jsonObject }.firstOrNull { dp ->
                val iv = dp[w.kind.union]?.jsonObject?.get("interval")?.jsonObject ?: return@firstOrNull false
                val s = iv["startTime"]?.jsonPrimitive?.contentOrNull?.let { Instant.parse(it).toEpochMilli() } ?: return@firstOrNull false
                kotlin.math.abs(s - w.startMs) <= 60_000
            }?.let { return it["name"]?.jsonPrimitive?.contentOrNull }
            token = r.json["nextPageToken"]?.jsonPrimitive?.contentOrNull ?: return null
        }
        return null
    }
}

/** Fake-data mode: accepts every write locally so the UI states can be tried without touching Google Health. */
class FakeWriter : HealthWriter {
    override suspend fun create(typeId: String, body: JsonObject) =
        ApiResult.Ok(buildJsonObject { put("done", true); put("response", buildJsonObject { put("name", "users/fake/dataTypes/$typeId/dataPoints/w-${System.nanoTime()}") }) })
    override suspend fun patch(name: String, body: JsonObject) = ApiResult.Ok(buildJsonObject { put("done", true) })
    override suspend fun batchDelete(typeId: String, names: List<String>) = ApiResult.Ok(buildJsonObject { put("done", true) })
    override suspend fun listSelf(typeId: String, filter: String?, pageToken: String?) = ApiResult.Ok(buildJsonObject { })
}
