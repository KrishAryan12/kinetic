package dev.kinetic.analytics

/**
 * IntervalMerge v1: totals for cumulative interval types (steps, distance) without double counting.
 *
 * Google Health keeps one record stream per data source. When the phone and the band both count steps, the raw
 * records overlap in time and a plain sum counts the same walk twice (the "13,885 vs 6,905" bug). Google's own app
 * merges sources; this does the same, deterministically:
 *
 * 1. Each source's records are split into layers of non-overlapping intervals (greedy interval partitioning), so a
 *    source that re-reports a span at a different granularity becomes a second layer rather than an addition.
 * 2. Each layer spreads every record's value over the minutes it covers, in proportion to the overlap.
 * 3. Every minute takes the **largest** value among all layers of all sources, and those minute values are summed.
 *
 * A minute covered only by the phone (band off the wrist) still counts; a minute covered by both counts once.
 * Full spec in docs/METRICS.md.
 */
object IntervalMerge {
    const val VERSION = 1
    private const val MIN = 60_000L

    data class Span(val startMs: Long, val endMs: Long, val value: Double, val source: String, val offsetSec: Int = 0)

    /** Minute start (UTC ms) → merged value. */
    fun perMinute(spans: List<Span>): Map<Long, Double> {
        val best = HashMap<Long, Double>()
        spans.groupBy { it.source }.values.forEach { own ->
            layers(own).forEach { layer ->
                val acc = HashMap<Long, Double>()
                layer.forEach { s -> spread(s) { m, v -> acc[m] = (acc[m] ?: 0.0) + v } }
                acc.forEach { (m, v) -> if (v > (best[m] ?: Double.NEGATIVE_INFINITY)) best[m] = v }
            }
        }
        return best
    }

    /** Merged total over [fromMs, toMs); null when no record touches the range. */
    fun total(spans: List<Span>, fromMs: Long, toMs: Long): Double? {
        val inRange = spans.filter { (it.endMs > fromMs && it.startMs < toMs) || (it.startMs == it.endMs && it.startMs in fromMs until toMs) }
        if (inRange.isEmpty()) return null
        return perMinute(inRange).entries.sumOf { (m, v) -> v * fraction(m, fromMs, toMs) }
    }

    /**
     * Merged totals per local day (epoch day), each minute placed by the offset of the record it came from.
     * Days with no record are absent (missing, not zero).
     */
    fun perDay(spans: List<Span>): Map<Long, Double> {
        val offsetOfMinute = HashMap<Long, Int>()
        spans.forEach { s -> offsetOfMinute.putIfAbsent(s.startMs / MIN * MIN, s.offsetSec) }
        val out = HashMap<Long, Double>()
        perMinute(spans).forEach { (m, v) ->
            val off = offsetOfMinute[m] ?: spans.firstOrNull()?.offsetSec ?: 0
            val day = Math.floorDiv(m / 1000 + off, 86_400L)
            out[day] = (out[day] ?: 0.0) + v
        }
        return out
    }

    internal fun layers(spans: List<Span>): List<List<Span>> {
        val layers = mutableListOf<MutableList<Span>>()
        val ends = mutableListOf<Long>()
        for (s in spans.sortedWith(compareBy({ it.startMs }, { -it.endMs }))) {
            val i = ends.indexOfFirst { it <= s.startMs }
            if (i >= 0) { layers[i].add(s); ends[i] = maxOf(s.endMs, s.startMs + 1) }
            else { layers.add(mutableListOf(s)); ends.add(maxOf(s.endMs, s.startMs + 1)) }
        }
        return layers
    }

    private inline fun spread(s: Span, put: (Long, Double) -> Unit) {
        if (s.endMs <= s.startMs) { put(s.startMs / MIN * MIN, s.value); return }
        val dur = (s.endMs - s.startMs).toDouble()
        var m = s.startMs / MIN * MIN
        while (m < s.endMs) {
            val ov = minOf(s.endMs, m + MIN) - maxOf(s.startMs, m)
            if (ov > 0) put(m, s.value * ov / dur)
            m += MIN
        }
    }

    /** Share of minute [m] that lies inside [from, to): range edges that cut a minute take a proportional share. */
    private fun fraction(m: Long, from: Long, to: Long): Double {
        val ov = minOf(to, m + MIN) - maxOf(from, m)
        return (ov.coerceIn(0, MIN)).toDouble() / MIN
    }
}
