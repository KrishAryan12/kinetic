package dev.kinetic.health

import dev.kinetic.model.DailyRecord
import dev.kinetic.model.HealthType
import dev.kinetic.model.SampleRecord
import dev.kinetic.model.SessionRecord
import dev.kinetic.model.Shape
import dev.kinetic.model.Source
import dev.kinetic.model.TimeUtil
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate

sealed interface Parsed {
    data class Sample(val r: SampleRecord) : Parsed
    data class Session(val r: SessionRecord) : Parsed
    data class Daily(val r: DailyRecord) : Parsed
}

/**
 * Converts Google Health DataPoint JSON into normalised records. Shapes verified against the live API on
 * 2026-11-29 for steps, distance, sleep, exercise and total-calories rollups; other types follow the REST reference
 * and fall back to the first numeric leaf (the field used is recorded on the record).
 * Returns null when a point lacks required time fields; it is skipped, never stored as zero.
 */
object DataPointParser {
    /** Keys that describe time or metadata, never the primary value. */
    private val NON_VALUE_KEYS = setOf("interval", "sampleTime", "date", "metadata", "createTime", "updateTime", "civilStartTime", "civilEndTime", "civilTime")

    fun parse(type: HealthType, point: JsonObject): Parsed? {
        val source = source(point["dataSource"]?.obj())
        val body = point[type.union]?.obj() ?: return null
        return when (type.shape) {
            Shape.SESSION -> session(type, point, body, source)
            Shape.DAILY -> daily(type, body, source)
            Shape.SAMPLE, Shape.INTERVAL -> sample(type, body, source)
            Shape.ROLLUP -> null
        }
    }

    /** A rollUp bucket: {"startTime","endTime", "<union>": {...}}. Offset is not provided; [offsetSec] is the device's. */
    fun parseRollup(type: HealthType, bucket: JsonObject, offsetSec: Int): SampleRecord? {
        val start = TimeUtil.parseInstantMs(bucket.str("startTime")) ?: return null
        val end = TimeUtil.parseInstantMs(bucket.str("endTime")) ?: return null
        val body = bucket[type.union]?.obj() ?: return null
        val (field, value) = value(type, body) ?: return null
        return SampleRecord(type, start, end, offsetSec, value, field, Source("ROLLUP", null, null, null))
    }

    private fun sample(type: HealthType, body: JsonObject, source: Source): Parsed? {
        val (field, value) = value(type, body) ?: return null
        body["sampleTime"]?.obj()?.let { st ->
            val t = TimeUtil.parseInstantMs(st.str("physicalTime")) ?: return null
            val off = TimeUtil.parseOffsetSec(st.str("utcOffset")) ?: 0
            return Parsed.Sample(SampleRecord(type, t, t, off, value, field, source))
        }
        val iv = body["interval"]?.obj() ?: return null
        val start = TimeUtil.parseInstantMs(iv.str("startTime")) ?: return null
        val end = TimeUtil.parseInstantMs(iv.str("endTime")) ?: start
        val off = TimeUtil.parseOffsetSec(iv.str("startUtcOffset")) ?: 0
        return Parsed.Sample(SampleRecord(type, start, end, off, value, field, source))
    }

    private fun session(type: HealthType, point: JsonObject, body: JsonObject, source: Source): Parsed? {
        val name = point.str("name") ?: return null
        val iv = body["interval"]?.obj() ?: return null
        val start = TimeUtil.parseInstantMs(iv.str("startTime")) ?: return null
        val end = TimeUtil.parseInstantMs(iv.str("endTime")) ?: return null
        val subtype = when (type) {
            HealthType.EXERCISE -> body.str("exerciseType")
            HealthType.SLEEP -> body.str("type")
            HealthType.NUTRITION_LOG -> body.str("mealType")
            else -> null
        }
        val title = body.str("displayName") ?: body.str("foodDisplayName")
        return Parsed.Session(
            SessionRecord(
                type = type, remoteName = name, startMs = start, endMs = end,
                startOffsetSec = TimeUtil.parseOffsetSec(iv.str("startUtcOffset")) ?: 0,
                endOffsetSec = TimeUtil.parseOffsetSec(iv.str("endUtcOffset")) ?: TimeUtil.parseOffsetSec(iv.str("startUtcOffset")) ?: 0,
                subtype = subtype, title = title, source = source,
                updateTimeMs = TimeUtil.parseInstantMs(body.str("updateTime")),
                payloadJson = body.toString(),
            )
        )
    }

    private fun daily(type: HealthType, body: JsonObject, source: Source): Parsed? {
        val d = body["date"]?.obj() ?: return null
        val date = runCatching { LocalDate.of(d.int("year")!!, d.int("month")!!, d.int("day")!!) }.getOrNull() ?: return null
        val (field, value) = value(type, body) ?: return null
        return Parsed.Daily(DailyRecord(type, date, value, field, source))
    }

    /** Primary value: the registered field if present, else the first numeric leaf outside time/metadata keys. */
    fun value(type: HealthType, body: JsonObject): Pair<String, Double>? {
        type.valueField?.let { f -> body[f]?.num()?.let { return f to it } }
        return firstNumeric(body, "")
    }

    private fun firstNumeric(o: JsonObject, prefix: String): Pair<String, Double>? {
        for ((k, v) in o) {
            if (k in NON_VALUE_KEYS) continue
            val path = if (prefix.isEmpty()) k else "$prefix.$k"
            v.num()?.let { return path to it }
            (v as? JsonObject)?.let { firstNumeric(it, path) }?.let { return it }
        }
        return null
    }

    private fun source(ds: JsonObject?): Source = if (ds == null) Source.UNKNOWN else Source(
        platform = ds.str("platform"),
        recordingMethod = ds.str("recordingMethod"),
        formFactor = ds["device"]?.obj()?.str("formFactor"),
        packageName = ds["application"]?.obj()?.str("packageName"),
    )

    private fun JsonElement.obj(): JsonObject? = this as? JsonObject
    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(k: String): Int? = (this[k] as? JsonPrimitive)?.intOrNull
    /** Numbers arrive as JSON numbers or as numeric strings (int64 fields). */
    private fun JsonElement.num(): Double? = (this as? JsonPrimitive)?.let { p -> p.doubleOrNull ?: p.contentOrNull?.toDoubleOrNull()?.takeIf { p.isString } }
}
