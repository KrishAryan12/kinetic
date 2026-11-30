package dev.kinetic.analytics

enum class Stage { AWAKE, LIGHT, DEEP, REM, ASLEEP, UNKNOWN;
    companion object { fun of(s: String?) = entries.firstOrNull { it.name == s } ?: UNKNOWN }
}

data class StageSpan(val startMs: Long, val endMs: Long, val stage: Stage) { val minutes get() = (endMs - startMs) / 60_000.0 }

data class SleepNight(
    val startMs: Long,
    val endMs: Long,
    val offsetSec: Int,
    val stages: List<StageSpan>,
    /** Google's own summary when present (verified field: summary.minutesAsleep). */
    val apiMinutesAsleep: Int?,
    val mainSleep: Boolean,
)

data class SleepStats(
    val asleepMin: Int,
    val inBedMin: Int,
    val efficiency: Double,
    val byStage: Map<Stage, Int>,
    val awakenings: Int,
    /** Where asleepMin came from: the API summary or our stage sum (shown in "How is this calculated?"). */
    val source: String,
)

object SleepCalc {
    const val VERSION = 1

    fun stats(n: SleepNight): SleepStats {
        val inBed = ((n.endMs - n.startMs) / 60_000).toInt()
        val by = n.stages.groupBy { it.stage }.mapValues { (_, v) -> v.sumOf { it.minutes }.toInt() }
        val stageAsleep = by.filterKeys { it != Stage.AWAKE && it != Stage.UNKNOWN }.values.sum()
        val asleep = n.apiMinutesAsleep ?: if (n.stages.isNotEmpty()) stageAsleep else inBed
        return SleepStats(
            asleepMin = asleep, inBedMin = inBed,
            efficiency = if (inBed > 0) asleep.toDouble() / inBed else 0.0,
            byStage = by,
            awakenings = n.stages.count { it.stage == Stage.AWAKE },
            source = when { n.apiMinutesAsleep != null -> "Google sleep summary"; n.stages.isNotEmpty() -> "sum of sleep stages"; else -> "time in bed (no stages)" },
        )
    }

    /** Sleep need v1: personal 60-night median of main-sleep duration, floored at 7 h. Own heuristic. */
    fun needMin(history: List<DayValue>, day: Long): Int? =
        Baseline.of(history, day)?.takeIf { it.ready }?.median?.toInt()?.coerceAtLeast(420)

    /** Sleep debt over the last [days] nights: sum of (need − asleep), only for nights with data. */
    fun debtMin(history: List<DayValue>, day: Long, need: Int, days: Int = 7): Int =
        history.filter { it.epochDay in (day - days + 1)..day }.mapNotNull { it.value }.sumOf { (need - it).coerceAtLeast(0.0) }.toInt()
}
