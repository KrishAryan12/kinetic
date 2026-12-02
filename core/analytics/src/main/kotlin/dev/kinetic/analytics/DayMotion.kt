package dev.kinetic.analytics

import kotlin.math.roundToInt

/**
 * One day as a single picture: heart rate in 5-minute bins (with zone), steps per hour, sleep stages, sessions,
 * and the day's "moments" in order. Pure; built from what's stored, nothing invented. Missing stays missing.
 */
data class DayMotion(
    val startMs: Long,
    val endMs: Long,
    val nowMs: Long,
    /** 288 five-minute bins: mean heart rate or null. */
    val hr: List<Double?>,
    /** Zone per bin: 0 below zone 1, 1–5, or -1 when there's no reading. */
    val zone: List<Int>,
    /** 24 hourly step totals, null where nothing was recorded. */
    val steps: List<Double?>,
    val sleep: List<StageSpan>,
    val sessions: List<RawSession>,
    val moments: List<Moment>,
    val totalSteps: Double?,
    val peakHr: Pair<Long, Double>?,
    val zoneMinutes: IntArray,
) {
    val binMs: Long get() = BIN_MS
    fun binAt(t: Long): Int = ((t - startMs) / BIN_MS).toInt().coerceIn(0, BINS - 1)

    /** What was happening at [t]: a session covering it, or a sleep stage. */
    fun activityAt(t: Long): String? =
        sessions.firstOrNull { t in it.startMs until it.endMs }?.let { it.title ?: it.subtype ?: it.kind }
            ?: sleep.firstOrNull { t in it.startMs until it.endMs }?.let { "Asleep · ${it.stage.name.lowercase().replaceFirstChar(Char::uppercase)}" }

    companion object { const val BINS = 288; const val BIN_MS = 300_000L }
}

enum class MomentKind { WAKE, SLEEP, ACTIVITY, MEAL, PEAK, BUSIEST, STILL, GOAL }

data class Moment(val t: Long, val kind: MomentKind, val title: String, val detail: String? = null, val key: String? = null)

object DayMotionBuilder {
    private const val H = 3_600_000L

    /** Heart-rate zone by reserve (Karvonen): 0 below 50 %, 1 = 50–60 % … 5 = 90 %+. */
    fun zoneOf(hr: Double, rest: Double?, max: Double?): Int {
        val r = rest ?: 60.0; val m = max ?: 190.0
        if (m <= r) return 0
        val f = (hr - r) / (m - r)
        return when { f < 0.5 -> 0; f < 0.6 -> 1; f < 0.7 -> 2; f < 0.8 -> 3; f < 0.9 -> 4; else -> 5 }
    }

    fun build(
        startMs: Long,
        endMs: Long,
        nowMs: Long,
        hr: List<Pair<Long, Double>>,
        stepsHourly: List<Double?>,
        nights: List<SleepNight>,
        sessions: List<RawSession>,
        rest: Double?,
        max: Double?,
        stepGoal: Int,
        clock: (Long) -> String,
    ): DayMotion {
        // Heart rate into 5-minute bins.
        val sum = DoubleArray(DayMotion.BINS); val n = IntArray(DayMotion.BINS)
        hr.forEach { (t, v) -> if (t in startMs until endMs && v in 25.0..240.0) { val i = ((t - startMs) / DayMotion.BIN_MS).toInt(); if (i in 0 until DayMotion.BINS) { sum[i] += v; n[i]++ } } }
        val bins = (0 until DayMotion.BINS).map { if (n[it] > 0) sum[it] / n[it] else null }
        val zones = bins.map { v -> v?.let { zoneOf(it, rest, max) } ?: -1 }
        val zoneMin = IntArray(6); zones.forEach { if (it >= 0) zoneMin[it] += 5 }
        val peak = hr.filter { it.first in startMs until endMs && it.second in 25.0..240.0 }.maxByOrNull { it.second }

        val sleep = nights.flatMap { it.stages }.mapNotNull { s ->
            val a = maxOf(s.startMs, startMs); val b = minOf(s.endMs, endMs)
            if (b > a && s.stage != Stage.UNKNOWN) StageSpan(a, b, s.stage) else null
        }.sortedBy { it.startMs }
        val day = sessions.filter { it.kind != "sleep" && it.endMs > startMs && it.startMs < endMs }.sortedBy { it.startMs }

        val moments = mutableListOf<Moment>()
        // Waking: the main night that ended today; falling asleep: a night that started this evening.
        nights.filter { it.mainSleep && it.endMs in startMs until endMs }.maxByOrNull { it.endMs }?.let { nt ->
            val asleep = nt.apiMinutesAsleep?.toDouble() ?: nt.stages.filter { it.stage != Stage.AWAKE }.sumOf { it.minutes }
            moments += Moment(nt.endMs, MomentKind.WAKE, "Woke up", "after ${hm(asleep.roundToInt())} asleep")
        }
        nights.filter { it.startMs in startMs until endMs && it.startMs > startMs + 12 * H }.minByOrNull { it.startMs }?.let { nt ->
            moments += Moment(nt.startMs, MomentKind.SLEEP, "Went to sleep", null)
        }
        day.forEach { s ->
            val min = ((s.endMs - s.startMs) / 60_000).toInt()
            when (s.kind) {
                "exercise" -> {
                    val inBins = (binIdx(s.startMs, startMs)..binIdx(s.endMs - 1, startMs)).mapNotNull { bins.getOrNull(it) }
                    val avg = inBins.takeIf { it.isNotEmpty() }?.average()
                    moments += Moment(s.startMs, MomentKind.ACTIVITY, s.title ?: "Activity",
                        listOfNotNull(hm(min), avg?.let { "avg ${it.roundToInt()} bpm" }).joinToString(" · "), s.id)
                }
                "nutrition-log" -> moments += Moment(s.startMs, MomentKind.MEAL, s.title ?: "Meal", null, s.id)
            }
        }
        peak?.takeIf { it.second >= (rest ?: 60.0) + 40 }?.let { moments += Moment(it.first, MomentKind.PEAK, "Peak heart rate", "${it.second.roundToInt()} bpm") }
        stepsHourly.withIndex().filter { (it.value ?: 0.0) >= 800 }.maxByOrNull { it.value ?: 0.0 }?.let { (i, v) ->
            moments += Moment(startMs + i * H, MomentKind.BUSIEST, "Busiest hour", "${fmt(v!!)} steps, ${clock(startMs + i * H)}–${clock(startMs + (i + 1) * H)}")
        }
        // Step goal: the hour your running total crossed it.
        var run = 0.0
        for ((i, v) in stepsHourly.withIndex()) {
            val before = run; run += v ?: 0.0
            if (before < stepGoal && run >= stepGoal) {
                val f = if (v != null && v > 0) ((stepGoal - before) / v).coerceIn(0.0, 1.0) else 0.0
                moments += Moment(startMs + i * H + (f * H).toLong(), MomentKind.GOAL, "Hit ${fmt(stepGoal.toDouble())} steps", null); break
            }
        }
        // Longest still stretch while awake (9:00–21:00, up to now): hours with < 120 steps.
        val wake = (9 until 21).filter { startMs + (it + 1) * H <= nowMs }
        var best = 0; var bestAt = -1; var cur = 0
        for (h in wake) { val v = stepsHourly.getOrNull(h); if (v != null && v < 120) { cur++; if (cur > best) { best = cur; bestAt = h - cur + 1 } } else cur = 0 }
        if (best >= 2 && day.none { it.kind == "exercise" && it.startMs < startMs + (bestAt + best) * H && it.endMs > startMs + bestAt * H })
            moments += Moment(startMs + bestAt * H, MomentKind.STILL, "Longest still stretch", "about ${best} h with little movement")

        val total = stepsHourly.filterNotNull().takeIf { it.isNotEmpty() }?.sum()
        return DayMotion(startMs, endMs, nowMs, bins, zones, stepsHourly, sleep, day, moments.sortedBy { it.t }, total, peak, zoneMin)
    }

    private fun binIdx(t: Long, start: Long) = ((t - start) / DayMotion.BIN_MS).toInt().coerceIn(0, DayMotion.BINS - 1)
    fun hm(min: Int): String = if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min"
    private fun fmt(v: Double): String = "%,d".format(v.roundToInt())
}
