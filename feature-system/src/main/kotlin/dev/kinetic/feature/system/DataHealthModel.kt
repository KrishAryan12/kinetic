package dev.kinetic.feature.system

import dev.kinetic.analytics.Gap
import dev.kinetic.health.TypeSyncState
import dev.kinetic.model.HealthType
import dev.kinetic.model.Shape

enum class Status(val label: String) {
    OK("OK"), STALE("STALE"), ERROR("ERROR"), NO_DATA("NO DATA"), PENDING("PENDING"), UNSUPPORTED("UNSUPPORTED")
}

data class TypeRow(
    val type: HealthType,
    val status: Status,
    val count: Int,
    val compacted: Int,
    val oldestMs: Long?,
    val newestMs: Long?,
    /** Days with data among the last 7 local days, oldest first. */
    val week: List<Boolean>,
    val lastSuccessMs: Long?,
    val lastError: String?,
    val filter: String?,
    val backfill: String,
)

data class DataHealthUi(
    val nowMs: Long = 0,
    val fake: Boolean = false,
    val auth: String = "Unknown",
    val needsSignIn: Boolean = false,
    val consentExpiryMs: Long? = null,
    val lastRunMs: Long? = null,
    val lastRunSummary: String? = null,
    val syncing: Boolean = false,
    val notWorn24h: List<Gap> = emptyList(),
    val hrCount24h: Int = 0,
    val dbBytes: Long = 0,
    val rawPages: Int = 0,
    val rows: List<TypeRow> = emptyList(),
)

/** Pure row builder for the data health screen (unit-tested). */
object DataHealthRows {
    private const val HOUR = 3_600_000L

    /** How old the newest point may be before a type is flagged STALE. Sessions can legitimately be sparse. */
    fun staleAfterMs(t: HealthType): Long = when (t.shape) {
        Shape.SAMPLE, Shape.INTERVAL, Shape.ROLLUP -> if (t == HealthType.HEART_RATE || t == HealthType.STEPS || t == HealthType.TOTAL_CALORIES) 6 * HOUR else 14 * 24 * HOUR
        Shape.DAILY -> 3 * 24 * HOUR
        Shape.SESSION -> if (t == HealthType.SLEEP) 3 * 24 * HOUR else 30 * 24 * HOUR
    }

    fun status(t: HealthType, st: TypeSyncState?, count: Int, newestMs: Long?, nowMs: Long): Status = when {
        st == null || (st.lastSuccessMs == null && st.lastError == null) -> Status.PENDING
        st.unsupported -> Status.UNSUPPORTED
        isError(st) -> Status.ERROR
        count == 0 -> Status.NO_DATA
        newestMs != null && nowMs - newestMs > staleAfterMs(t) -> Status.STALE
        else -> Status.OK
    }

    private fun isError(st: TypeSyncState): Boolean {
        val err = st.lastErrorMs ?: return false
        val ok = st.lastSuccessMs
        return (ok == null || err > ok) && !(st.lastError ?: "").startsWith("backfill")
    }

    fun backfill(st: TypeSyncState?, nowMs: Long): String = when {
        st == null -> "—"
        st.backfillDone -> "complete"
        st.backfilledToMs == null -> "not started"
        else -> "back to ${((nowMs - st.backfilledToMs!!) / (24 * HOUR))} d"
    }

    /** Readable filter: "heart_rate.sample_time.physical_time|RFC3339" → "sample_time.physical_time". */
    fun filterLabel(encoded: String?): String? = encoded?.substringBefore('|')?.substringAfter('.')
}
