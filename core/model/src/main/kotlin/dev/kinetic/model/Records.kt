package dev.kinetic.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Normalised records. Times are UTC epoch millis plus the UTC offset that applied at that moment, so local dates
 * stay correct across travel and time-zone changes. Missing values are absent rows, never zeros.
 */

/** Where a record came from, as a stable compact key, e.g. "FITBIT|PASSIVELY_MEASURED|FITNESS_BAND|". */
data class Source(val platform: String?, val recordingMethod: String?, val formFactor: String?, val packageName: String?) {
    val key: String get() = listOf(platform, recordingMethod, formFactor, packageName).joinToString("|") { it.orEmpty() }
    val isManual get() = recordingMethod == "MANUAL"

    companion object {
        val UNKNOWN = Source(null, null, null, null)
        fun parse(key: String): Source {
            val p = key.split("|").map { it.ifEmpty { null } } + List(4) { null }
            return Source(p[0], p[1], p[2], p[3])
        }
    }
}

/** A sample or a short interval with one value (heart rate, steps per minute, hourly calories). */
data class SampleRecord(
    val type: HealthType,
    val startMs: Long,
    val endMs: Long,
    val offsetSec: Int,
    val value: Double,
    /** JSON field the value came from, e.g. "beatsPerMinute". */
    val field: String,
    val source: Source,
) {
    val localDate: LocalDate get() = TimeUtil.localDate(startMs, offsetSec)
}

/** An identifiable session (sleep, exercise, logs) with a remote resource name. */
data class SessionRecord(
    val type: HealthType,
    /** users/{user}/dataTypes/{type}/dataPoints/{id}, the remote identity used for upserts and deletions. */
    val remoteName: String,
    val startMs: Long,
    val endMs: Long,
    val startOffsetSec: Int,
    val endOffsetSec: Int,
    /** exerciseType for exercise (e.g. BADMINTON, MOTORCYCLE), sleep type for sleep. */
    val subtype: String?,
    val title: String?,
    val source: Source,
    val updateTimeMs: Long?,
    /** The union object as JSON, for detail screens (stages, metrics summary). */
    val payloadJson: String,
) {
    val durationMs get() = endMs - startMs
    /** Local date the session belongs to. Sleep belongs to the date you wake up on. */
    val localDate: LocalDate
        get() = if (type == HealthType.SLEEP) TimeUtil.localDate(endMs, endOffsetSec) else TimeUtil.localDate(startMs, startOffsetSec)
}

/** One value per civil date. */
data class DailyRecord(
    val type: HealthType,
    val date: LocalDate,
    val value: Double,
    val field: String,
    val source: Source,
)

object TimeUtil {
    /** Parses a protobuf duration offset like "19800s" or "-3.5s" to whole seconds. Null if malformed. */
    fun parseOffsetSec(s: String?): Int? {
        if (s.isNullOrBlank() || !s.endsWith("s")) return null
        return s.dropLast(1).toDoubleOrNull()?.toInt()
    }

    /** Parses a protobuf duration like "1831s" to millis. */
    fun parseDurationMs(s: String?): Long? {
        if (s.isNullOrBlank() || !s.endsWith("s")) return null
        return s.dropLast(1).toDoubleOrNull()?.let { (it * 1000).toLong() }
    }

    fun parseInstantMs(s: String?): Long? = try {
        if (s.isNullOrBlank()) null else Instant.parse(s).toEpochMilli()
    } catch (_: Exception) {
        null
    }

    fun localDate(epochMs: Long, offsetSec: Int): LocalDate =
        Instant.ofEpochMilli(epochMs).atOffset(ZoneOffset.ofTotalSeconds(offsetSec)).toLocalDate()
}
