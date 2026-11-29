package dev.kinetic.health

import dev.kinetic.model.HealthType
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Deterministic fake Google Health for development without an account. Emits payloads in the live API's shape
 * (verified fields), with realistic gaps and anomalies:
 * - band off for charging 18:00–19:00 most days, one whole missing day every 23 days, one missing night every 19;
 * - an "illness" run every 40 days (resting HR +8, HRV −30 %, skin temp +0.8 °C, 3 days);
 * - badminton Mon/Wed/Fri 19:15 (HR every 5 s), motorcycle rides daily, weekend walks.
 * It enforces the filter grammar observed on the live API, so filter discovery is exercised too.
 */
class FakeHealthSource(
    private val zone: ZoneId = ZoneId.of("Asia/Kolkata"),
    private val seed: Long = 42,
    private val historyStart: LocalDate = LocalDate.of(2025, 6, 1),
    private val clock: () -> Long = { System.currentTimeMillis() },
) : HealthSource {
    private val offset get() = "${zone.rules.getOffset(Instant.ofEpochMilli(clock())).totalSeconds}s"

    override suspend fun list(type: HealthType, filter: String?, pageSize: Int, pageToken: String?): ApiResult {
        val (from, to) = if (filter == null) clock() - 7 * DAY to clock() else parseRange(filter) ?: return badFilter("unparseable filter")
        filter?.let { rejectLikeLiveApi(type, it)?.let { e -> return e } }
        val all = generate(type, from, to)
        val startIdx = pageToken?.toIntOrNull() ?: 0
        val page = all.drop(startIdx).take(pageSize)
        val next = (startIdx + pageSize).takeIf { it < all.size }
        return ApiResult.Ok(buildJsonObject {
            put("dataPoints", JsonArray(page))
            next?.let { put("nextPageToken", it.toString()) }
        })
    }

    override suspend fun rollUp(type: HealthType, startMs: Long, endMs: Long, windowSec: Long, pageToken: String?): ApiResult {
        if (type != HealthType.TOTAL_CALORIES) return ApiResult.Ok(buildJsonObject { put("rollupDataPoints", JsonArray(emptyList())) })
        val buckets = buildJsonArray {
            var t = startMs
            while (t < endMs) {
                val e = minOf(t + windowSec * 1000, endMs)
                val ldt = LocalDateTime.ofInstant(Instant.ofEpochMilli(t), zone)
                if (worn(ldt) && t <= clock()) {
                    val base = if (ldt.hour in 0..6) 62.0 else 85.0
                    val boost = if (exerciseAt(ldt) != null) 260.0 else 0.0
                    add(buildJsonObject {
                        put("startTime", Instant.ofEpochMilli(t).toString())
                        put("endTime", Instant.ofEpochMilli(e).toString())
                        put("totalCalories", buildJsonObject { put("kcalSum", base + boost + rnd(t).nextDouble(-8.0, 8.0)) })
                    })
                }
                t = e
            }
        }
        return ApiResult.Ok(buildJsonObject { put("rollupDataPoints", buckets) })
    }

    // ---- filter handling -------------------------------------------------------------------------------------

    private fun rejectLikeLiveApi(type: HealthType, filter: String): ApiResult.Err? {
        val prefix = filter.substringBefore('.').trim()
        if (prefix != type.filterPrefix) return ApiResult.Err(400, "INVALID_DATA_POINT_FILTER_DATA_TYPE_RESTRICTION", "Invalid data point filter")
        if (type == HealthType.EXERCISE && "interval.start_time" in filter) return ApiResult.Err(400, "INVALID_DATA_POINT_FILTER_DATA_TYPE_MEMBER", "Invalid data point filter")
        return null
    }

    private fun badFilter(msg: String) = ApiResult.Err(400, "INVALID_DATA_POINT_FILTER", msg)

    private fun parseRange(filter: String): Pair<Long, Long>? {
        val q = Regex("\"([^\"]+)\"").findAll(filter).map { it.groupValues[1] }.toList()
        if (q.size != 2) return null
        fun p(s: String): Long? = runCatching { Instant.parse(s).toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDate.parse(s).atStartOfDay(zone).toInstant().toEpochMilli() }.getOrNull()
        return (p(q[0]) ?: return null) to (p(q[1]) ?: return null)
    }

    // ---- model -----------------------------------------------------------------------------------------------

    private fun rnd(key: Long) = Random(seed * 31 + key)
    private fun dayIndex(d: LocalDate) = d.toEpochDay()
    private fun missingDay(d: LocalDate) = dayIndex(d) % 23 == 5L
    private fun missingNight(d: LocalDate) = dayIndex(d) % 19 == 7L
    private fun ill(d: LocalDate) = Math.floorMod(dayIndex(d), 40L) in 20L..22L

    private fun worn(t: LocalDateTime) = !missingDay(t.toLocalDate()) && t.hour != 18

    private data class Ex(val type: String, val name: String, val start: LocalDateTime, val minutes: Int, val hr: Int)

    private fun exercisesOn(d: LocalDate): List<Ex> {
        if (missingDay(d)) return emptyList()
        val r = rnd(dayIndex(d) * 7)
        val out = mutableListOf<Ex>()
        out += Ex("MOTORCYCLE", "Motorcycle", d.atTime(9, 20 + r.nextInt(20)), 25 + r.nextInt(30), 98)
        out += Ex("MOTORCYCLE", "Motorcycle", d.atTime(20, 30 + r.nextInt(15)), 20 + r.nextInt(25), 102)
        if (d.dayOfWeek in setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)) out += Ex("BADMINTON", "Badminton", d.atTime(19, 15), 55 + r.nextInt(15), 142)
        if (d.dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)) out += Ex("WALKING", "Walk", d.atTime(8, 0), 30 + r.nextInt(30), 108)
        return out
    }

    private fun exerciseAt(t: LocalDateTime) = exercisesOn(t.toLocalDate()).firstOrNull { !t.isBefore(it.start) && t.isBefore(it.start.plusMinutes(it.minutes.toLong())) }

    private fun sleepFor(wake: LocalDate): Pair<LocalDateTime, LocalDateTime>? {
        if (missingNight(wake) || missingDay(wake)) return null
        val r = rnd(dayIndex(wake) * 13)
        val bed = wake.minusDays(1).atTime(23, 0).plusMinutes(r.nextLong(0, 75))
        val up = wake.atTime(6, 45).plusMinutes(r.nextLong(0, 45)).plusMinutes(java.time.Duration.between(wake.minusDays(1).atTime(23, 0), bed).toMinutes() / 3)
        return bed to up
    }

    private fun asleep(t: LocalDateTime): Boolean {
        val wake = if (t.hour >= 12) t.toLocalDate().plusDays(1) else t.toLocalDate()
        val s = sleepFor(wake) ?: return false
        return !t.isBefore(s.first) && t.isBefore(s.second)
    }

    private fun playedDayBefore(d: LocalDate) = exercisesOn(d.minusDays(1)).any { it.type == "BADMINTON" }
    /** Demo effects: badminton the day before → resting HR +2.5, HRV −5 ms; a late bedtime shortens the night. */
    private fun restingHr(d: LocalDate) = 62.0 + 1.5 * sin(dayIndex(d) / 9.0) + (if (ill(d)) 8.0 else 0.0) + (if (playedDayBefore(d)) 2.5 else 0.0)

    private fun generate(type: HealthType, from: Long, to: Long): List<JsonObject> {
        val end = minOf(to, clock())
        if (end <= from) return emptyList()
        val days = generateSequence(LocalDate.ofInstant(Instant.ofEpochMilli(from), zone).minusDays(1)) { it.plusDays(1) }
            .takeWhile { !it.isAfter(LocalDate.ofInstant(Instant.ofEpochMilli(end), zone).plusDays(1)) }
            .filter { !it.isBefore(historyStart) }.toList()
        val out = mutableListOf<Pair<Long, JsonObject>>()
        for (d in days) points(type, d).forEach { (key, p) -> if (key in from until end) out += key to p }
        return out.sortedByDescending { it.first }.map { it.second } // live API: newest first
    }

    private fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()
    private fun iso(t: LocalDateTime) = t.atZone(zone).toInstant().toString()

    private val bandSource = buildJsonObject {
        put("recordingMethod", "PASSIVELY_MEASURED"); put("platform", "FITBIT")
        put("device", buildJsonObject { put("formFactor", "FITNESS_BAND"); put("displayName", "Fitbit Air (fake)") })
    }

    private fun interval(a: LocalDateTime, b: LocalDateTime) = buildJsonObject {
        put("startTime", iso(a)); put("startUtcOffset", offset); put("endTime", iso(b)); put("endUtcOffset", offset)
    }

    private fun dateObj(d: LocalDate) = buildJsonObject { put("year", d.year); put("month", d.monthValue); put("day", d.dayOfMonth) }

    /** Points for local date [d] as (filter key time, JSON). */
    private fun points(type: HealthType, d: LocalDate): List<Pair<Long, JsonObject>> = when (type) {
        HealthType.HEART_RATE -> heartRate(d)
        HealthType.STEPS, HealthType.DISTANCE -> stepsAndDistance(d, type)
        HealthType.SLEEP -> sleepFor(d)?.let { (a, b) ->
            listOf(ms(b) to buildJsonObject {
                put("name", "users/fake/dataTypes/sleep/dataPoints/fake-sleep-${dayIndex(d)}")
                put("dataSource", bandSource)
                put("sleep", buildJsonObject {
                    put("interval", interval(a, b)); put("type", "STAGES")
                    // Shape verified against a live payload (Phase 0): stages[] + summary with string minutes.
                    val r = rnd(dayIndex(d) * 29)
                    val mins = mutableMapOf("AWAKE" to 0L, "LIGHT" to 0L, "DEEP" to 0L, "REM" to 0L)
                    val counts = mutableMapOf("AWAKE" to 0, "LIGHT" to 0, "DEEP" to 0, "REM" to 0)
                    put("stages", buildJsonArray {
                        var t = a; var i = 0
                        // ~90 min cycles: deep early in the night, REM later, brief awakenings.
                        while (t.isBefore(b)) {
                            val cycle = i / 4
                            val (type, len) = when (i % 4) {
                                0 -> "LIGHT" to 20L + r.nextLong(0, 25)
                                1 -> "DEEP" to (if (cycle < 2) 30L else 8L) + r.nextLong(0, 12)
                                2 -> "LIGHT" to 15L + r.nextLong(0, 20)
                                else -> (if (r.nextInt(5) == 0) "AWAKE" else "REM") to (if (cycle < 2) 8L else 22L) + r.nextLong(0, 10)
                            }
                            val e = if (t.plusMinutes(len).isAfter(b)) b else t.plusMinutes(len)
                            add(buildJsonObject { put("startTime", iso(t)); put("startUtcOffset", offset); put("endTime", iso(e)); put("endUtcOffset", offset); put("type", type) })
                            mins[type] = mins.getValue(type) + java.time.Duration.between(t, e).toMinutes(); counts[type] = counts.getValue(type) + 1
                            t = e; i++
                        }
                    })
                    val total = java.time.Duration.between(a, b).toMinutes()
                    put("summary", buildJsonObject {
                        put("minutesInSleepPeriod", total.toString()); put("minutesAfterWakeUp", "0"); put("minutesToFallAsleep", "0")
                        put("minutesAsleep", (total - mins.getValue("AWAKE")).toString()); put("minutesAwake", mins.getValue("AWAKE").toString())
                        put("stagesSummary", buildJsonArray {
                            listOf("AWAKE", "LIGHT", "DEEP", "REM").forEach { s ->
                                add(buildJsonObject { put("type", s); put("minutes", mins.getValue(s).toString()); put("count", counts.getValue(s).toString()) })
                            }
                        })
                    })
                    put("metadata", buildJsonObject { put("stagesStatus", "SUCCEEDED"); put("mainSleep", true); put("processed", true) })
                    put("updateTime", iso(b.plusMinutes(10)))
                })
            })
        }.orEmpty()
        HealthType.EXERCISE -> exercisesOn(d).mapIndexed { i, e ->
            val b = e.start.plusMinutes(e.minutes.toLong())
            ms(e.start) to buildJsonObject {
                put("name", "users/fake/dataTypes/exercise/dataPoints/fake-ex-${dayIndex(d)}-$i")
                put("dataSource", bandSource)
                put("exercise", buildJsonObject {
                    put("interval", interval(e.start, b)); put("exerciseType", e.type); put("displayName", e.name)
                    put("activeDuration", "${e.minutes * 60}s")
                    put("metricsSummary", buildJsonObject { put("averageHeartRateBeatsPerMinute", e.hr.toString()); put("caloriesKcal", e.minutes * 6) })
                    put("updateTime", iso(b.plusMinutes(5)))
                })
            }
        }
        HealthType.DAILY_RESTING_HR -> daily(d, "beatsPerMinute", restingHr(d).roundToInt().toString(), type)
        HealthType.DAILY_HRV -> daily(d, "averageHeartRateVariabilityMilliseconds", (45.0 * (if (ill(d)) 0.7 else 1.0) - (if (playedDayBefore(d)) 5.0 else 0.0) + rnd(dayIndex(d) * 3).nextDouble(-6.0, 6.0)), type)
        HealthType.DAILY_SPO2 -> daily(d, "averagePercentage", 96.5 + rnd(dayIndex(d) * 5).nextDouble(-1.0, 1.0), type)
        HealthType.DAILY_RESP_RATE -> daily(d, "breathsPerMinute", 14.5 + (if (ill(d)) 1.5 else 0.0) + rnd(dayIndex(d) * 11).nextDouble(-0.6, 0.6), type)
        HealthType.DAILY_SLEEP_TEMP -> daily(d, "nightlyTemperatureDeviationCelsius", (if (ill(d)) 0.8 else 0.0) + rnd(dayIndex(d) * 17).nextDouble(-0.3, 0.3), type)
        else -> emptyList()
    }

    private fun daily(d: LocalDate, field: String, value: Any, type: HealthType): List<Pair<Long, JsonObject>> {
        if (missingDay(d) || sleepFor(d) == null) return emptyList()
        return listOf(ms(d.atStartOfDay()) to buildJsonObject {
            put("dataSource", bandSource)
            put(type.union, buildJsonObject {
                put("date", dateObj(d))
                when (value) { is String -> put(field, value); is Double -> put(field, value); else -> put(field, value.toString()) }
            })
        })
    }

    private fun heartRate(d: LocalDate): List<Pair<Long, JsonObject>> {
        if (missingDay(d)) return emptyList()
        val out = ArrayList<Pair<Long, JsonObject>>(2000)
        var t = d.atStartOfDay()
        val endOfDay = d.plusDays(1).atStartOfDay()
        val rhr = restingHr(d)
        while (t.isBefore(endOfDay)) {
            val ex = exerciseAt(t)
            val step = if (ex != null) 5L else 60L
            if (worn(t)) {
                val r = rnd(ms(t) / 1000)
                val bpm = when {
                    ex != null -> ex.hr + r.nextInt(-18, 18)
                    asleep(t) -> (rhr - 4 + r.nextInt(-3, 4)).roundToInt()
                    else -> (rhr + 14 + r.nextInt(-8, 12)).roundToInt()
                }
                val ctx = if (ex != null) "ACTIVE" else "SEDENTARY"
                out += ms(t) to buildJsonObject {
                    put("dataSource", bandSource)
                    put("heartRate", buildJsonObject {
                        put("sampleTime", buildJsonObject { put("physicalTime", iso(t)); put("utcOffset", offset) })
                        put("metadata", buildJsonObject { put("motionContext", ctx); put("sensorLocation", "WRIST") })
                        put("beatsPerMinute", max(35, bpm).toString())
                    })
                }
            }
            t = t.plusSeconds(step)
        }
        return out
    }

    private fun stepsAndDistance(d: LocalDate, type: HealthType): List<Pair<Long, JsonObject>> {
        if (missingDay(d)) return emptyList()
        val out = mutableListOf<Pair<Long, JsonObject>>()
        var t = d.atTime(7, 0)
        while (t.isBefore(d.atTime(23, 0))) {
            val ex = exerciseAt(t)
            if (worn(t) && !asleep(t)) {
                val r = rnd(ms(t) / 60_000 + 99)
                val steps = when (ex?.type) { "WALKING" -> 95 + r.nextInt(25); "BADMINTON" -> 40 + r.nextInt(40); "MOTORCYCLE" -> 0; else -> if (r.nextDouble() < 0.25) r.nextInt(5, 60) else 0 }
                if (steps > 0) {
                    val e = t.plusMinutes(1)
                    out += ms(t) to buildJsonObject {
                        put("dataSource", bandSource)
                        if (type == HealthType.STEPS) put("steps", buildJsonObject { put("interval", interval(t, e)); put("count", steps.toString()) })
                        else put("distance", buildJsonObject { put("interval", interval(t, e)); put("millimeters", (steps * 750).toString()) })
                    }
                }
            }
            t = t.plusMinutes(1)
        }
        return out
    }

    companion object { private const val DAY = 86_400_000L }
}
