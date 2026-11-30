package dev.kinetic.analytics

/**
 * Live session v1: zones by heart-rate reserve (Karvonen) from your own resting and max HR.
 * Z1 < 60 %, Z2 60–70, Z3 70–80, Z4 80–90, Z5 ≥ 90 %. Time-in-zone accrues the gap to the next reading, capped at
 * 5 s so a dropped connection never counts as time spent in a zone.
 */
object Live {
    const val VERSION = 1
    const val MAX_GAP_MS = 5_000L
    private val edges = doubleArrayOf(0.6, 0.7, 0.8, 0.9)

    /** 0..4, or null when baselines are unknown or implausible. */
    fun zone(bpm: Int, rest: Double?, max: Double?): Int? {
        if (rest == null || max == null || max <= rest + 20) return null
        val pct = (bpm - rest) / (max - rest)
        return edges.indexOfFirst { pct < it }.let { if (it < 0) 4 else it }
    }

    data class Session(val startMs: Long, val lastMs: Long?, val lastBpm: Int?, val zoneMs: LongArray, val sum: Long, val n: Int, val peak: Int, val rr: List<Double>) {
        val avg get() = if (n == 0) null else (sum.toDouble() / n)
        val minutes get() = ((lastMs ?: startMs) - startMs) / 60_000.0
    }

    fun start(nowMs: Long) = Session(nowMs, null, null, LongArray(5), 0, 0, 0, emptyList())

    fun add(s: Session, bpm: Int, atMs: Long, rr: List<Double>, rest: Double?, max: Double?): Session {
        val z = s.zoneMs.copyOf()
        if (s.lastMs != null && s.lastBpm != null) zone(s.lastBpm, rest, max)?.let { z[it] += (atMs - s.lastMs).coerceIn(0, MAX_GAP_MS) }
        return Session(s.startMs, atMs, bpm, z, s.sum + bpm, s.n + 1, maxOf(s.peak, bpm), (s.rr + rr).takeLast(2_000))
    }
}
