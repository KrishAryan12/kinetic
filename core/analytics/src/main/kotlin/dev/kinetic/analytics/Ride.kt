package dev.kinetic.analytics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sqrt

/** A speed band and the moving time spent in it. */
data class SpeedBand(val fromKmh: Int, val toKmh: Int?, val ms: Long) {
    val label: String get() = if (toKmh == null) "$fromKmh+" else "$fromKmh–$toKmh"
}

/** A stop: standing still for at least a minute (manual pauses count). */
data class Stop(val startT: Long, val endT: Long, val atIndex: Int) { val ms: Long get() = endT - startT }

/**
 * What a rider wants from a ride, from GPS (and the barometer) alone. Lean angle is estimated from physics: a bike in
 * a steady turn leans by atan(v·ω / g), where v is speed and ω the rate of turning. It's an estimate, good to a few
 * degrees on a smooth corner, and shown as one.
 */
data class RideStats(
    val topSpeedMps: Double?,
    val avgMovingMps: Double?,
    val movingMs: Long,
    val stoppedMs: Long,
    val stops: List<Stop>,
    val longestNonStopM: Double,
    val maxLeanDeg: Double?,
    val maxLeanLeftDeg: Double?,
    val maxLeanRightDeg: Double?,
    /** Corners taken at 15° or more of lean, each held for at least 2 s. */
    val corners: Int,
    /** Total change of direction per km while moving (°/km). */
    val twistDegPerKm: Double?,
    val highestM: Double?,
    val lowestM: Double?,
    /** Steepest sustained climb over ≥ 300 m of road (%). */
    val maxGradePct: Double?,
    val bands: List<SpeedBand>,
    /** Per point: estimated lean (°, + right / − left), null when not computable (slow, stopped, too few fixes). */
    val lean: List<Double?>,
) {
    val twistLabel: String? get() = twistDegPerKm?.let { when { it < 60 -> "Mostly straight"; it < 150 -> "Flowing"; it < 300 -> "Twisty"; else -> "Very twisty" } }
}

object Ride {
    private const val G = 9.80665

    /** Speed bands in km/h: wider for a motorcycle. */
    fun bandEdges(sport: Sport): List<Int> = if (sport.motor) listOf(0, 30, 60, 90, 120) else listOf(0, 15, 25, 35)

    fun stats(a: TrackAnalysis): RideStats {
        val p = a.points
        val n = p.size
        val lean = leanSeries(a)
        val filtered = median(lean, 5)
        val left = filtered.filterNotNull().filter { it < 0 }.minOrNull()?.let { -it }
        val right = filtered.filterNotNull().filter { it > 0 }.maxOrNull()
        val maxLean = listOfNotNull(left, right).maxOrNull()

        // Corners: runs of |lean| ≥ 15° lasting ≥ 2 s, ended when lean drops under 8°.
        var corners = 0; var inCorner = false; var cornerStart = 0L; var counted = false
        for (i in 0 until n) {
            val l = filtered[i]?.let(::abs)
            if (!inCorner && l != null && l >= 15) { inCorner = true; cornerStart = p[i].t; counted = false }
            else if (inCorner && (l == null || l < 8)) inCorner = false
            if (inCorner && !counted && p[i].t - cornerStart >= 2_000) { corners++; counted = true }
        }

        // Stops: stretches below the sport's moving speed lasting ≥ 60 s, plus manual pauses.
        val stops = ArrayList<Stop>()
        var sStart = -1
        for (i in 0 until n) {
            if (i > 0 && p[i].brk && p[i].t - p[i - 1].t >= 60_000) stops += Stop(p[i - 1].t, p[i].t, i)
            val slow = a.speed[i] < a.sport.moveMps
            if (slow && sStart < 0) sStart = i
            if ((!slow || i == n - 1) && sStart >= 0) {
                val end = if (slow) i else i - 1
                if (end > sStart && p[end].t - p[sStart].t >= 60_000 && sStart > 0 && end < n - 1) stops += Stop(p[sStart].t, p[end].t, sStart)
                sStart = -1
            }
        }
        stops.sortBy { it.startT }
        var longest = 0.0; var from = 0.0
        stops.forEach { s -> longest = max(longest, a.cumDist[s.atIndex] - from); from = a.cumDist[s.atIndex] }
        if (n > 0) longest = max(longest, a.cumDist[n - 1] - from)

        // Twistiness: turning on a 15 m-simplified line, counted only where the road is long enough to mean it.
        val twist = RouteShape.of(p, 15.0)?.let { sh ->
            var deg = 0.0
            for (k in 1 until sh.xs.size - 1) {
                if (sh.segStart[k] || sh.segStart[k + 1]) continue
                val h1 = atan2((sh.ys[k] - sh.ys[k - 1]).toDouble(), (sh.xs[k] - sh.xs[k - 1]).toDouble())
                val h2 = atan2((sh.ys[k + 1] - sh.ys[k]).toDouble(), (sh.xs[k + 1] - sh.xs[k]).toDouble())
                deg += abs(wrap(h2 - h1)) * 180 / PI
            }
            if (a.distanceM >= 1_000) deg / (a.distanceM / 1000) else null
        }

        val alts = a.alt.filterNotNull()
        // Steepest climb: smoothed altitude over windows of at least 300 m.
        var grade: Double? = null
        if (alts.size > 10) {
            var j = 0
            for (i in 0 until n) {
                val ai = a.alt[i] ?: continue
                while (j < n && a.cumDist[j] - a.cumDist[i] < 300) j++
                if (j >= n) break
                val aj = a.alt[j] ?: continue
                val g = (aj - ai) / (a.cumDist[j] - a.cumDist[i]) * 100
                if (g > (grade ?: 0.0)) grade = g
            }
        }

        // Time in speed bands, fix to fix while moving.
        val edges = bandEdges(a.sport)
        val ms = LongArray(edges.size)
        for (i in 1 until n) {
            if (p[i].brk) continue
            val v = a.speed[i]
            if (v < a.sport.moveMps) continue
            val kmh = v * 3.6
            val b = edges.indexOfLast { kmh >= it }.coerceAtLeast(0)
            ms[b] += (p[i].t - p[i - 1].t).coerceAtMost(30_000)
        }
        val bands = edges.mapIndexed { i, e -> SpeedBand(e, edges.getOrNull(i + 1), ms[i]) }

        return RideStats(
            a.maxSpeedMps, a.avgSpeedMps, a.movingMs, (a.elapsedMs - a.movingMs).coerceAtLeast(0), stops, longest,
            maxLean, left, right, corners, twist, alts.maxOrNull(), alts.minOrNull(), grade?.takeIf { it > 0.5 }, bands, filtered,
        )
    }

    /** Lean per point from speed and turn rate over ±2 s, only above 25 km/h where GPS headings are trustworthy. */
    fun leanSeries(a: TrackAnalysis): List<Double?> {
        val p = a.points; val n = p.size
        val out = MutableList<Double?>(n) { null }
        if (n < 5) return out
        val lat0 = p[0].lat; val k = Math.toRadians(1.0) * Geo.EARTH_M; val cx = cos(Math.toRadians(lat0))
        val x = DoubleArray(n) { (p[it].lon - p[0].lon) * k * cx }
        val y = DoubleArray(n) { (p[it].lat - lat0) * k }
        var lo = 0; var hi = 0
        for (i in 0 until n) {
            val v = a.speed[i]
            if (v < 7.0) continue
            while (lo < i && p[i].t - p[lo + 1].t >= 2_000) lo++
            if (hi < i) hi = i
            while (hi < n - 1 && p[hi].t - p[i].t < 2_000) hi++
            if (lo >= i || hi <= i) continue
            if ((lo + 1..hi).any { p[it].brk }) continue
            val d1 = sqrt((x[i] - x[lo]).let { it * it } + (y[i] - y[lo]).let { it * it })
            val d2 = sqrt((x[hi] - x[i]).let { it * it } + (y[hi] - y[i]).let { it * it })
            if (d1 < 8 || d2 < 8) continue
            val h1 = atan2(y[i] - y[lo], x[i] - x[lo]); val h2 = atan2(y[hi] - y[i], x[hi] - x[i])
            val dt = (p[hi].t - p[lo].t) / 2000.0
            if (dt <= 0) continue
            val omega = wrap(h2 - h1) / dt // rad/s, + = turning left (counter-clockwise)
            val deg = atan(v * abs(omega) / G) * 180 / PI
            if (deg > 62) continue // beyond what a road bike does: a GPS glitch
            out[i] = if (omega > 0) -deg else deg
        }
        return out
    }

    private fun wrap(r: Double): Double { var d = r; while (d > PI) d -= 2 * PI; while (d < -PI) d += 2 * PI; return d }

    /** Median over a centred window, ignoring nulls; null where the centre is null. */
    private fun median(xs: List<Double?>, w: Int): List<Double?> = xs.indices.map { i ->
        if (xs[i] == null) null else {
            val win = (maxOf(0, i - w / 2)..minOf(xs.size - 1, i + w / 2)).mapNotNull { xs[it] }.sorted()
            win[win.size / 2]
        }
    }
}
