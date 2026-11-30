package dev.kinetic.analytics

import java.time.LocalDate
import kotlin.math.ceil

/** A stretch with no data. */
data class Gap(val startMs: Long, val endMs: Long) {
    val durationMs get() = endMs - startMs
}

data class Coverage(
    val count: Int,
    val firstMs: Long?,
    val lastMs: Long?,
    /** Typical spacing between consecutive points; null if fewer than 2 points. */
    val medianStepMs: Long?,
    val gaps: List<Gap>,
    /** Age of the newest point relative to now; null if no data. A proxy for sync delay. */
    val newestAgeMs: Long?,
) {
    val largestGapMs: Long? get() = gaps.maxOfOrNull { it.durationMs }

    companion object { val EMPTY = Coverage(0, null, null, null, emptyList(), null) }
}

/**
 * Data-health computations. Pure functions, version 1.
 * A gap is a step between consecutive points longer than max(3 × median step, [minGapMs]).
 */
object CoverageCalc {
    const val VERSION = 1

    fun compute(pointMs: List<Long>, nowMs: Long, minGapMs: Long = 10 * 60_000L): Coverage {
        if (pointMs.isEmpty()) return Coverage.EMPTY
        val s = pointMs.sorted()
        val steps = s.zipWithNext { a, b -> b - a }
        val median = percentile(steps.map { it.toDouble() }, 0.5)?.toLong()
        val threshold = maxOf((median ?: 0L) * 3, minGapMs)
        val gaps = s.zipWithNext().filter { (a, b) -> b - a > threshold }.map { (a, b) -> Gap(a, b) }
        return Coverage(s.size, s.first(), s.last(), median, gaps, nowMs - s.last())
    }

    /**
     * Gaps of at least [minGapMs] in heart-rate data inside [windowStartMs, windowEndMs), including leading and
     * trailing gaps. Long HR gaps are the best available "band not worn or not syncing" signal.
     */
    fun notWornGaps(hrMs: List<Long>, windowStartMs: Long, windowEndMs: Long, minGapMs: Long = 2 * 3600_000L): List<Gap> {
        val s = hrMs.filter { it in windowStartMs until windowEndMs }.sorted()
        val edges = listOf(windowStartMs) + s + listOf(windowEndMs)
        return edges.zipWithNext().filter { (a, b) -> b - a >= minGapMs }.map { (a, b) -> Gap(a, b) }
    }

    /** Fraction of the last [days] local dates (ending at [today], inclusive) that have at least one record. */
    fun dayCoverage(dates: Collection<LocalDate>, today: LocalDate, days: Int): Double {
        val window = (0 until days).map { today.minusDays(it.toLong()) }.toSet()
        return dates.toSet().count { it in window }.toDouble() / days
    }

    /** Nearest-rank percentile; null for empty input. */
    fun percentile(values: List<Double>, p: Double): Double? {
        if (values.isEmpty()) return null
        val s = values.sorted()
        return s[(ceil(p * s.size).toInt() - 1).coerceIn(0, s.size - 1)]
    }
}
