package dev.kinetic.analytics

import kotlin.math.abs
import kotlin.math.ln

/** A daily value; null value = missing day (kept so gaps stay visible, never zero-filled). */
data class DayValue(val epochDay: Long, val value: Double?)

data class BaselineStat(
    val n: Int,
    val median: Double,
    /** Robust sigma = 1.4826 × MAD, floored to avoid division blow-ups on very flat series. */
    val sigma: Double,
) {
    fun z(x: Double) = (x - median) / sigma
    val ready get() = n >= Baseline.MIN_N
}

/**
 * Personal baseline: median and MAD over the previous [Baseline.WINDOW_DAYS] days, excluding the day itself.
 * Robust statistics so one illness week does not drag the baseline. Version bump → recompute history.
 */
object Baseline {
    const val VERSION = 1
    const val WINDOW_DAYS = 60
    const val MIN_N = 14

    fun of(series: List<DayValue>, day: Long, window: Int = WINDOW_DAYS, floor: Double = 1e-6): BaselineStat? {
        val xs = series.asSequence().filter { it.epochDay in (day - window) until day }.mapNotNull { it.value }.toList()
        if (xs.isEmpty()) return null
        val med = median(xs)
        val mad = median(xs.map { abs(it - med) })
        return BaselineStat(xs.size, med, maxOf(1.4826 * mad, floor, abs(med) * 0.01))
    }

    fun median(xs: List<Double>): Double {
        require(xs.isNotEmpty())
        val s = xs.sorted(); val m = s.size / 2
        return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2
    }

    fun lnSeries(series: List<DayValue>) = series.map { d -> d.copy(value = d.value?.takeIf { it > 0 }?.let(::ln)) }
}
