package dev.kinetic.analytics

/** A stretch of heart rate above or below your limits while you weren't exercising. */
data class HeartAlert(val high: Boolean, val startMs: Long, val endMs: Long, val peakBpm: Double) { val ms get() = endMs - startMs }

/**
 * Heart-rate notifications like a watch's: heart rate above [highBpm] (or below [lowBpm]) for at least 10 minutes
 * while you seem inactive: not in a workout or recording, and fewer than 300 steps in that hour. A notice, not a
 * diagnosis; many things raise heart rate (stress, caffeine, a hot room, illness).
 */
object HeartAlerts {
    const val MIN_MS = 10 * 60_000L

    fun find(
        hr: List<Pair<Long, Double>>, exercise: List<LongRange>, hourlySteps: (Long) -> Double?,
        highBpm: Int, lowBpm: Int,
    ): List<HeartAlert> {
        if (hr.size < 3) return emptyList()
        val pts = hr.sortedBy { it.first }
        fun inactive(t: Long) = exercise.none { t in it } && (hourlySteps(t) ?: 0.0) < 300
        val out = ArrayList<HeartAlert>()
        for (high in listOf(true, false)) {
            var s = -1; var peak = 0.0
            for (i in pts.indices) {
                val (t, v) = pts[i]
                val gap = i > 0 && t - pts[i - 1].first > 5 * 60_000L
                val hit = inactive(t) && (if (high) v > highBpm else v < lowBpm)
                if (gap && s >= 0) { close(pts, s, i - 1, high, peak)?.let(out::add); s = -1 }
                if (hit) { if (s < 0) { s = i; peak = v } else peak = if (high) maxOf(peak, v) else minOf(peak, v) }
                else if (s >= 0) { close(pts, s, i - 1, high, peak)?.let(out::add); s = -1 }
            }
            if (s >= 0) close(pts, s, pts.lastIndex, high, peak)?.let(out::add)
        }
        return out.sortedBy { it.startMs }
    }

    private fun close(p: List<Pair<Long, Double>>, a: Int, b: Int, high: Boolean, peak: Double): HeartAlert? =
        if (p[b].first - p[a].first >= MIN_MS) HeartAlert(high, p[a].first, p[b].first, peak) else null
}
