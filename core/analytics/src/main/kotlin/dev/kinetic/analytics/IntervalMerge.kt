package dev.kinetic.analytics

/**
 * IntervalMerge v2: totals for cumulative interval types (steps, distance) without double counting.
 *
 * Google Health keeps one record stream per data source. When the phone and the band both count steps, the raw
 * records overlap in time and a plain sum counts the same walk twice (the "13,885 vs 6,905" bug). Google's own app
 * merges sources; this does the same, deterministically:
 *
 * 1. Each source's records are split into layers of non-overlapping intervals (greedy interval partitioning), so a
 *    source that re-reports a span at a different granularity becomes a second layer rather than an addition.
 * 2. Each layer spreads every record's value over the minutes it covers, in proportion to the overlap.
 * 3. Every minute takes the value of its **best-ranked source** (see [SourceRank]; equal ranks take the larger
 *    value), and those minute values are summed. v1 took the largest value across all sources, which ran about 4 %
 *    above Health Connect, the total other apps (the stepathon app) read.
 *
 * A minute covered only by the phone (band off the wrist) still counts; a minute covered by both counts once.
 * Full spec in docs/METRICS.md.
 */
object IntervalMerge {
    const val VERSION = 2
    private const val MIN = 60_000L

    data class Span(val startMs: Long, val endMs: Long, val value: Double, val source: String, val offsetSec: Int = 0)

    /**
     * Merged value per minute for minutes [baseMin, baseMin + n), as a primitive array (NaN = no record). Records
     * outside the window only contribute the share that falls inside it. No boxing, so a few months of records merge
     * in milliseconds.
     */
    internal fun merged(spans: List<Span>, baseMin: Long, n: Int): DoubleArray {
        val best = DoubleArray(n) { Double.NaN }
        if (n <= 0) return best
        val bestRank = IntArray(n) { Int.MAX_VALUE }
        val acc = DoubleArray(n)
        var touched = IntArray(256); var nt = 0
        spans.groupBy { it.source }.values.forEach { own ->
            val rank = SourceRank.of(own.first().source)
            layers(own).forEach { layer ->
                layer.forEach { s ->
                    spread(s) { m, v ->
                        val i = (m / MIN - baseMin)
                        if (i in 0 until n) {
                            val k = i.toInt()
                            if (acc[k] == 0.0) { if (nt == touched.size) touched = touched.copyOf(nt * 2); touched[nt++] = k }
                            acc[k] += v
                        }
                    }
                }
                for (j in 0 until nt) {
                    val k = touched[j]; val v = acc[k]
                    // A better-ranked source owns the minute outright; equal ranks keep the larger reading. A zero reading
                    // counts as no data (as in Health Connect), so a lower-ranked source can still fill that minute.
                    if (best[k].isNaN()) { best[k] = v; bestRank[k] = rank }
                    else if (v > 0.0 && (best[k] == 0.0 || rank < bestRank[k])) { best[k] = v; bestRank[k] = rank }
                    else if (rank == bestRank[k] && v > best[k]) best[k] = v
                    acc[k] = 0.0
                }
                nt = 0
            }
        }
        return best
    }

    /** Minute start (UTC ms) → merged value. */
    fun perMinute(spans: List<Span>): Map<Long, Double> {
        if (spans.isEmpty()) return emptyMap()
        val base = spans.minOf { it.startMs } / MIN
        val end = spans.maxOf { maxOf(it.endMs, it.startMs + 1) }
        val n = ((end + MIN - 1) / MIN - base).toInt()
        val arr = merged(spans, base, n)
        val out = HashMap<Long, Double>()
        arr.forEachIndexed { i, v -> if (!v.isNaN()) out[(base + i) * MIN] = v }
        return out
    }

    /** Merged total over [fromMs, toMs); null when no record touches the range. */
    fun total(spans: List<Span>, fromMs: Long, toMs: Long): Double? {
        val inRange = spans.filter { (it.endMs > fromMs && it.startMs < toMs) || (it.startMs == it.endMs && it.startMs in fromMs until toMs) }
        if (inRange.isEmpty()) return null
        val base = fromMs / MIN
        val n = ((toMs + MIN - 1) / MIN - base).toInt()
        val arr = merged(inRange, base, n)
        var sum = 0.0
        for (i in 0 until n) { val v = arr[i]; if (!v.isNaN()) sum += v * fraction((base + i) * MIN, fromMs, toMs) }
        return sum
    }

    /**
     * Merged totals per local day (epoch day), each minute placed by the offset of the record that starts in it.
     * Days with no record are absent (missing, not zero).
     */
    fun perDay(spans: List<Span>): Map<Long, Double> {
        if (spans.isEmpty()) return emptyMap()
        val base = spans.minOf { it.startMs } / MIN
        val end = spans.maxOf { maxOf(it.endMs, it.startMs + 1) }
        val n = ((end + MIN - 1) / MIN - base).toInt()
        val arr = merged(spans, base, n)
        val defaultOff = spans.first().offsetSec
        val off = IntArray(n) { Int.MIN_VALUE }
        spans.forEach { s -> val i = (s.startMs / MIN - base).toInt(); if (i in 0 until n && off[i] == Int.MIN_VALUE) off[i] = s.offsetSec }
        val out = HashMap<Long, Double>()
        for (i in 0 until n) {
            val v = arr[i]; if (v.isNaN()) continue
            val o = off[i].takeIf { it != Int.MIN_VALUE } ?: defaultOff
            val day = Math.floorDiv((base + i) * 60 + o, 86_400L)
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

/**
 * Which source wins a minute. Mirrors the order Health Connect uses for steps when the band is ranked first: the
 * Fitbit band, then the Fit app, then the phone's own counter. Unknown sources rank with the band, so they never
 * fall silent; two sources of the same rank keep the larger reading.
 */
object SourceRank {
    fun of(sourceKey: String): Int = when {
        sourceKey.startsWith("FITBIT|") -> 0
        sourceKey.contains("com.google.android.apps.fitness") -> 1
        sourceKey.contains("com.android.healthconnect.phone") -> 2
        else -> 0
    }
}
