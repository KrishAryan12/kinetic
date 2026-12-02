package dev.kinetic.analytics

import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Coach v1: one plan for the day from numbers Kinetic already has. Own heuristic, not medical advice.
 *
 * - **Body signals** ([signals]): each nightly vital is compared with your own 60-day baseline (robust z). A vital
 *   counts as "off" when it sits ≥ 1.5 σ on its unfavourable side (resting HR up, HRV down, breathing rate up,
 *   skin temperature up). Two or more off together is the pattern worth noticing; one alone is often noise.
 * - **Intensity** ([plan]): start from recovery (≥ 67 Go, 34–66 Steady, < 34 Easy), then step down one level for
 *   each of: two or more body signals off, sleep debt over 3 h this week, training load ratio above 1.5. Never above
 *   Steady when signals are off. Missing inputs don't count against you; with no recovery score it starts at Steady.
 * - **Target** is active zone minutes for the day (Google's own measure), so progress is visible live.
 * - **Bedtime** ([bedtime]): your usual wake time (median of recent main sleeps), minus sleep need, minus a quarter of
 *   this week's debt (capped at 45 min), minus 15 min to fall asleep.
 */
object Coach {
    const val VERSION = 1

    enum class Level(val label: String, val target: IntRange, val line: String) {
        REST("Recover", 0..10, "Take it easy: a walk or mobility is plenty today."),
        EASY("Easy", 10..25, "Keep it light: easy movement, nothing that leaves you breathless."),
        STEADY("Steady", 25..45, "A normal training day: moderate effort, keep some in the tank."),
        GO("Go", 45..75, "You're well recovered: a good day for a hard session."),
    }

    data class Signal(val key: String, val label: String, val z: Double, val text: String)

    data class Plan(
        val level: Level,
        val reasons: List<String>,
        val zoneMinToday: Double?,
        val offSignals: List<Signal>,
    ) {
        val target get() = level.target
        /** 0..1 of the top of the target band, null when zone minutes are missing. */
        val progress: Float? get() = zoneMinToday?.let { (it / level.target.last.coerceAtLeast(1)).toFloat().coerceIn(0f, 1f) }
        val status: String get() {
            val z = zoneMinToday ?: return "Zone minutes appear after the next sync"
            return when {
                z >= level.target.last -> if (level <= Level.EASY) "Target reached. Ease off for the rest of the day" else "Target reached"
                z >= level.target.first -> "In your range: ${z.roundToInt()} of ${level.target.first}–${level.target.last} zone min"
                else -> "${z.roundToInt()} of ${level.target.first}–${level.target.last} zone min so far"
            }
        }
    }

    /** One vital's reading against its baseline. [better] is +1 when higher is better, −1 when lower is better. */
    data class Vital(val key: String, val label: String, val today: Double?, val baseline: BaselineStat?, val better: Int, val logScale: Boolean = false)

    fun signals(vitals: List<Vital>): List<Signal> = vitals.mapNotNull { v ->
        val b = v.baseline?.takeIf { it.ready } ?: return@mapNotNull null
        val t = v.today ?: return@mapNotNull null
        if (v.better == 0) return@mapNotNull null
        val x = if (v.logScale) kotlin.math.ln(t.coerceAtLeast(1e-6)) else t
        val strain = -v.better * b.z(x) // positive = unfavourable side
        if (strain < 1.5) return@mapNotNull null
        val dir = if (v.better > 0) "lower" else "higher"
        Signal(v.key, v.label, strain, "${v.label} is $dir than usual for you")
    }

    fun plan(recovery: Int?, offSignals: List<Signal>, sleepDebtMin: Int?, loadRatio: Double?, zoneMinToday: Double?): Plan {
        val reasons = mutableListOf<String>()
        var level = when {
            recovery == null -> Level.STEADY.also { reasons += "No recovery score yet, so a middle-of-the-road day" }
            recovery >= 67 -> Level.GO.also { reasons += "Recovery $recovery" }
            recovery >= 34 -> Level.STEADY.also { reasons += "Recovery $recovery" }
            else -> Level.EASY.also { reasons += "Recovery $recovery is low" }
        }
        fun down() { level = Level.entries[(level.ordinal - 1).coerceAtLeast(0)] }
        if (offSignals.size >= 2) { down(); reasons += offSignals.joinToString(" and ") { it.label.lowercase() } + " are off your normal" }
        if ((sleepDebtMin ?: 0) > 180) { down(); reasons += "Sleep debt ${sleepDebtMin!! / 60} h ${sleepDebtMin % 60} min this week" }
        if ((loadRatio ?: 0.0) > 1.5) { down(); reasons += "Training load jumped (7-day vs 28-day ratio ${"%.1f".format(loadRatio)})" }
        if (offSignals.size >= 2 && level > Level.STEADY) level = Level.STEADY
        return Plan(level, reasons, zoneMinToday, offSignals)
    }

    data class Bed(val lightsOutMs: Long, val wakeMs: Long, val reason: String)

    /**
     * Tonight's lights-out. [wakeMs] is tomorrow's wake time if known (e.g. from the calendar); otherwise the median
     * wake time of [recentWakes] (epoch ms of recent main-sleep ends) is used, placed on tomorrow.
     */
    fun bedtime(today: Long, zone: ZoneId, needMin: Int?, debtMin: Int?, recentWakes: List<Long>, wakeMs: Long? = null): Bed? {
        val need = needMin ?: return null
        val wake = wakeMs ?: run {
            if (recentWakes.size < 3) return null
            val mins = recentWakes.map { Instant.ofEpochMilli(it).atZone(zone).let { z -> z.hour * 60 + z.minute } }.sorted()
            val med = mins[mins.size / 2]
            java.time.LocalDate.ofEpochDay(today + 1).atStartOfDay(zone).plusMinutes(med.toLong()).toInstant().toEpochMilli()
        }
        val extra = ((debtMin ?: 0) / 4).coerceAtMost(45)
        val lightsOut = wake - (need + extra + 15) * 60_000L
        val why = buildString {
            append("${need / 60} h ${need % 60} min of sleep")
            if (extra > 0) append(" + $extra min to pay down debt")
            append(" + 15 min to fall asleep, before ")
            append(if (wakeMs != null) "your first event" else "your usual wake time")
        }
        return Bed(lightsOut, wake, why)
    }
}
