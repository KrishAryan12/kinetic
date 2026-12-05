package dev.kinetic.analytics

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One location fix. [alt] is metres (barometric when the phone has a barometer, else GPS), [acc] the horizontal
 * accuracy in metres. [brk] marks the first fix after a manual pause: no distance is counted from the fix before it.
 */
data class Fix(val t: Long, val lat: Double, val lon: Double, val alt: Double?, val acc: Float, val brk: Boolean = false)

/** Sports Kinetic can record. [type] is the Google Health exercise type the saved session gets. */
enum class Sport(
    val type: String, val label: String, val verb: String, val usesPace: Boolean,
    /** Below this speed over the last few seconds you're stopped (auto-pause). */
    val moveMps: Double,
    /** A fix implying more than this speed from the last one is a GPS jump and is dropped. */
    val maxMps: Double,
    /** Typical speed: the Kalman filter's process noise. */
    val typicalMps: Double,
    /** What a recording is called in a title: "Morning Ride", "Evening Motorcycle ride". */
    val noun: String,
) {
    RUN("RUNNING", "Run", "Running", true, 1.0, 12.5, 3.2, "Run"),
    WALK("WALKING", "Walk", "Walking", true, 0.45, 4.5, 1.4, "Walk"),
    HIKE("HIKING", "Hike", "Hiking", true, 0.3, 4.5, 1.2, "Hike"),
    RIDE("BIKING", "Cycle", "Cycling", false, 1.8, 30.0, 7.0, "Ride"),
    /** Not exercise: no calories, no heart-rate zones, no training load. Speeds up to 250 km/h. */
    MOTO("MOTORCYCLE", "Motorcycle", "Riding", false, 2.5, 75.0, 16.0, "Motorcycle ride");

    /** Minimum step between counted points (metres). */
    val stepM: Double get() = when (this) { MOTO -> 20.0; RIDE -> 15.0; else -> 8.0 }

    /** Half-width of the window speed is averaged over (ms). Shorter for a motorcycle so top speed isn't flattened. */
    val speedWindowMs: Long get() = if (this == MOTO) 4_000 else 10_000

    /** A motorised ride: not exercise. */
    val motor: Boolean get() = this == MOTO

    /** Distances for best efforts (metres). */
    val efforts: List<Pair<Double, String>> get() = when (this) {
        MOTO -> listOf(1_000.0 to "1 km", 10_000.0 to "10 km", 50_000.0 to "50 km", 100_000.0 to "100 km", 200_000.0 to "200 km", 500_000.0 to "500 km")
        RIDE -> listOf(5_000.0 to "5 km", 10_000.0 to "10 km", 20_000.0 to "20 km", 40_000.0 to "40 km", 50_000.0 to "50 km", 100_000.0 to "100 km")
        else -> listOf(400.0 to "400 m", 1_000.0 to "1 km", 1_609.344 to "1 mile", 5_000.0 to "5 km", 10_000.0 to "10 km", 21_097.5 to "Half marathon", 42_195.0 to "Marathon")
    }

    companion object { fun of(type: String?): Sport? = entries.firstOrNull { it.type == type } }
}

object Geo {
    const val EARTH_M = 6_371_008.8

    /** Great-circle distance in metres (haversine). */
    fun distance(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val p1 = Math.toRadians(aLat); val p2 = Math.toRadians(bLat)
        val dp = p2 - p1; val dl = Math.toRadians(bLon - aLon)
        val h = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * EARTH_M * asin(min(1.0, sqrt(h)))
    }

    fun distance(a: Fix, b: Fix) = distance(a.lat, a.lon, b.lat, b.lon)
}

/** A one-dimensional Kalman filter on position, with variance in m² from each fix's accuracy. */
internal class PositionSmoother(private val qMps: Double) {
    private var lat = 0.0; private var lon = 0.0; private var t = 0L
    private var variance = -1.0

    fun reset() { variance = -1.0 }

    fun process(f: Fix): Pair<Double, Double> {
        val acc = max(f.acc.toDouble(), 1.0)
        if (variance < 0) { lat = f.lat; lon = f.lon; t = f.t; variance = acc * acc; return lat to lon }
        val dt = f.t - t
        if (dt > 0) { variance += dt * qMps * qMps / 1000.0; t = f.t }
        val k = variance / (variance + acc * acc)
        lat += k * (f.lat - lat); lon += k * (f.lon - lon)
        variance *= (1 - k)
        return lat to lon
    }
}

/** A finished kilometre (or the final partial one). Times are moving time; [startT]/[endT] are clock times. */
data class Split(val index: Int, val distanceM: Double, val movingMs: Long, val elevDeltaM: Double?, val startT: Long, val endT: Long) {
    /** Seconds per km, or null for a tiny final piece. */
    val paceSecPerKm: Double? get() = if (distanceM < 100) null else movingMs / 1000.0 / (distanceM / 1000.0)
}

data class Effort(val label: String, val distanceM: Double, val movingMs: Long, val startT: Long, val endT: Long)

/**
 * Running totals over smoothed fixes. Used live by [TrackBuilder] and again by [Track.analyze] over saved fixes,
 * so what you see while recording is exactly what's saved.
 */
class TrackStats(private val sport: Sport, private val baro: Boolean) {
    var distanceM = 0.0; private set
    var movingMs = 0L; private set
    var gainM = 0.0; private set
    var lossM = 0.0; private set
    var moving = false; private set
    val splits = ArrayList<Split>()

    private var last: Fix? = null
    private var anchor: Fix? = null; private var anchorMoving = 0L
    private val window = ArrayDeque<Fix>()
    private var altS: Double? = null; private var altRef: Double? = null
    private var splitStartMoving = 0L; private var splitStartT = 0L; private var splitStartAlt: Double? = null

    /** Cumulative distance and moving time at each added fix, for charts and best efforts. */
    val cumDist = ArrayList<Double>(); val cumMoving = ArrayList<Long>(); val altSmooth = ArrayList<Double?>()

    fun add(f: Fix) {
        val prev = last
        if (prev == null) { splitStartT = f.t }
        // Auto-pause: speed over the last ~10 s.
        window.addLast(f)
        while (window.size > 2 && f.t - window.first().t > 10_000) window.removeFirst()
        if (f.brk) { window.clear(); window.addLast(f) }
        val span = f.t - window.first().t
        val winSpeed = if (span >= 3_000) Geo.distance(window.first(), f) / (span / 1000.0) else null
        // Hysteresis: starting needs a clearer signal than carrying on, so GPS wobble at a standstill isn't movement.
        if (winSpeed != null) moving = if (moving) winSpeed >= sport.moveMps else winSpeed >= sport.moveMps * 1.4

        // Moving time, fix to fix.
        if (prev != null && !f.brk) {
            val dt = f.t - prev.t
            val v = if (dt > 0) Geo.distance(prev, f) / (dt / 1000.0) else 0.0
            if (moving || (dt > 15_000 && v >= sport.moveMps)) movingMs += dt
        }
        // Distance, anchor to anchor: only once you're a few metres from the last counted point, so the sideways
        // wobble left in smoothed GPS doesn't add up over thousands of fixes.
        val a = anchor
        if (a == null || f.brk) { anchor = f; anchorMoving = movingMs }
        else {
            val d = Geo.distance(a, f)
            if (d >= sport.stepM) {
                val dt = f.t - a.t
                if (moving || (dt > 15_000 && d / (dt / 1000.0) >= sport.moveMps)) {
                    val before = distanceM
                    distanceM += d
                    // A kilometre boundary inside this step closes a split, interpolated to the boundary.
                    var nextKm = (splits.size + 1) * 1000.0
                    while (distanceM >= nextKm) {
                        val frac = (nextKm - before) / d
                        val atMoving = anchorMoving + ((movingMs - anchorMoving) * frac).toLong()
                        val atT = a.t + (dt * frac).toLong()
                        val alt = altS
                        splits += Split(splits.size + 1, 1000.0, atMoving - splitStartMoving, if (alt != null && splitStartAlt != null) alt - splitStartAlt!! else null, splitStartT, atT)
                        splitStartMoving = atMoving; splitStartT = atT; splitStartAlt = alt
                        nextKm = (splits.size + 1) * 1000.0
                    }
                }
                anchor = f; anchorMoving = movingMs
            }
        }

        // Elevation: smooth, then count only changes beyond a threshold so noise doesn't add up to fake climbing.
        f.alt?.let { a ->
            val s = altS?.let { it + (if (baro) 0.35 else 0.15) * (a - it) } ?: a
            altS = s
            if (altRef == null) { altRef = s; if (splitStartAlt == null) splitStartAlt = s }
            val thr = if (baro) 1.5 else 4.0
            val diff = s - altRef!!
            if (diff >= thr) { gainM += diff; altRef = s } else if (diff <= -thr) { lossM -= diff; altRef = s }
        }
        cumDist += distanceM; cumMoving += movingMs; altSmooth += altS
        last = f
    }

    /** The final partial kilometre, if any distance was covered after the last full one. */
    fun tail(endT: Long): Split? {
        val rest = distanceM - splits.size * 1000.0
        if (rest < 20) return null
        val alt = altS
        return Split(splits.size + 1, rest, movingMs - splitStartMoving, if (alt != null && splitStartAlt != null) alt - splitStartAlt!! else null, splitStartT, endT)
    }
}

/**
 * Turns raw fixes into a clean track while recording: drops inaccurate fixes and GPS jumps, smooths positions,
 * thins out fixes while you stand still, and keeps live totals.
 */
class TrackBuilder(val sport: Sport, val baro: Boolean) {
    val points = ArrayList<Fix>()
    val stats = TrackStats(sport, baro)
    private val smoother = PositionSmoother(sport.typicalMps)
    private var lastRaw: Fix? = null
    private var pendingBreak = false
    /** Fixes refused (accuracy or jumps), for the GPS quality line. */
    var rejected = 0; private set

    /** Call after a manual pause: the next fix starts a new segment. */
    fun breakSegment() { pendingBreak = true; smoother.reset(); lastRaw = null }

    /** Returns true when the fix was kept. */
    fun add(raw: Fix): Boolean {
        if (raw.acc > MAX_ACC_M) { rejected++; return false }
        val prevRaw = lastRaw
        if (prevRaw != null) {
            val dt = raw.t - prevRaw.t
            if (dt <= 0) return false
            val v = Geo.distance(prevRaw, raw) / (dt / 1000.0)
            // A jump beyond what the sport allows (with slack for the two fixes' own error) is a GPS glitch.
            if (v > sport.maxMps && Geo.distance(prevRaw, raw) > (prevRaw.acc + raw.acc) * 1.5) { rejected++; return false }
        }
        lastRaw = raw
        val (lat, lon) = smoother.process(raw)
        val f = Fix(raw.t, lat, lon, raw.alt, raw.acc, brk = pendingBreak)
        pendingBreak = false
        val last = points.lastOrNull()
        // Standing still: keep a fix every 20 s rather than every second.
        if (last != null && !f.brk && !stats.moving && Geo.distance(last, f) < 4 && f.t - last.t < 20_000) {
            return true
        }
        points += f
        stats.add(f)
        return true
    }

    /** Current speed (m/s) over the last 20 s, or null when stopped or not enough data. */
    fun currentSpeed(): Double? {
        if (!stats.moving || points.size < 2) return null
        val end = points.last()
        val window = if (sport.motor) 5_000 else 20_000
        var i = points.size - 1
        while (i > 0 && end.t - points[i - 1].t <= window && !points[i].brk) i--
        val dt = end.t - points[i].t
        if (dt < (if (sport.motor) 2_000 else 4_000)) return null
        return stats.cumDist.last().minus(stats.cumDist[i]) / (dt / 1000.0)
    }

    companion object { const val MAX_ACC_M = 25f }
}

/** Everything the summary screen needs, computed from saved fixes. */
data class TrackAnalysis(
    val sport: Sport,
    val points: List<Fix>,
    val distanceM: Double,
    val movingMs: Long,
    val elapsedMs: Long,
    val gainM: Double,
    val lossM: Double,
    val splits: List<Split>,
    val efforts: List<Effort>,
    /** Per point: cumulative distance (m), smoothed speed (m/s), smoothed altitude (m, null without altitude). */
    val cumDist: DoubleArray,
    val speed: DoubleArray,
    val alt: List<Double?>,
    val maxSpeedMps: Double?,
) {
    val avgSpeedMps: Double? get() = if (movingMs < 1_000 || distanceM < 10) null else distanceM / (movingMs / 1000.0)
    val paceSecPerKm: Double? get() = avgSpeedMps?.let { 1000.0 / it }
}

object Track {
    fun analyze(points: List<Fix>, sport: Sport, baro: Boolean): TrackAnalysis {
        val st = TrackStats(sport, baro)
        points.forEach(st::add)
        val n = points.size
        val cum = DoubleArray(n) { st.cumDist[it] }
        // Speed over a ±10 s window of moving distance.
        val speed = DoubleArray(n)
        var lo = 0; var hi = 0
        for (i in 0 until n) {
            val w = sport.speedWindowMs
            while (points[i].t - points[lo].t > w) lo++
            if (hi < i) hi = i
            while (hi + 1 < n && points[hi + 1].t - points[i].t <= w) hi++
            val dt = (points[hi].t - points[lo].t) / 1000.0
            speed[i] = if (dt >= minOf(4.0, w / 1000.0)) (cum[hi] - cum[lo]) / dt else 0.0
        }
        val splits = st.splits.toMutableList()
        if (n > 0) st.tail(points.last().t)?.let { splits += it }
        val efforts = sport.efforts.mapNotNull { (d, label) -> bestEffort(points, cum, st.cumMoving, d, label) }
        return TrackAnalysis(
            sport, points, st.distanceM, st.movingMs, if (n > 1) points.last().t - points.first().t else 0L, st.gainM, st.lossM,
            splits, efforts, cum, speed, st.altSmooth.toList(), speed.maxOrNull()?.takeIf { it > 0 },
        )
    }

    /** Fastest stretch of [target] metres by moving time (stops don't count), interpolated at both ends. */
    fun bestEffort(points: List<Fix>, cum: DoubleArray, moving: List<Long>, target: Double, label: String): Effort? {
        val n = points.size
        if (n < 2 || cum[n - 1] < target) return null
        var best: Effort? = null
        var i = 0
        for (j in 1 until n) {
            if (cum[j] < target) continue
            // Latest start index i with cum[j] - cum[i] >= target.
            while (i + 1 < j && cum[j] - cum[i + 1] >= target) i++
            val startD = cum[j] - target
            val segD = cum[i + 1] - cum[i]
            val frac = if (segD > 0) ((startD - cum[i]) / segD).coerceIn(0.0, 1.0) else 0.0
            val startMoving = moving[i] + ((moving[i + 1] - moving[i]) * frac).toLong()
            val startT = points[i].t + ((points[i + 1].t - points[i].t) * frac).toLong()
            val ms = moving[j] - startMoving
            if (ms > 0 && (best == null || ms < best.movingMs)) best = Effort(label, target, ms, startT, points[j].t)
        }
        return best
    }

    /** A default title from the time of day: "Morning Run", "Evening Ride". */
    fun title(sport: Sport, hour: Int): String {
        val part = when (hour) { in 5..11 -> "Morning"; in 12..16 -> "Afternoon"; in 17..20 -> "Evening"; else -> "Night" }
        return "$part ${sport.noun}"
    }
}

/** The route in local metres (x east, y north), simplified for drawing. [idx] maps each kept vertex to its fix. */
class RouteShape(val xs: FloatArray, val ys: FloatArray, val idx: IntArray, val segStart: BooleanArray, private val lat0: Double, private val lon0: Double) {
    /** Any fix in the same local metres as [xs]/[ys]. */
    fun project(f: Fix): Pair<Float, Float> {
        val k = Math.toRadians(1.0) * Geo.EARTH_M
        return ((f.lon - lon0) * k * cos(Math.toRadians(lat0))).toFloat() to ((f.lat - lat0) * k).toFloat()
    }

    val minX = xs.minOrNull() ?: 0f; val maxX = xs.maxOrNull() ?: 0f
    val minY = ys.minOrNull() ?: 0f; val maxY = ys.maxOrNull() ?: 0f
    val width get() = maxX - minX
    val height get() = maxY - minY

    companion object {
        fun of(points: List<Fix>, toleranceM: Double = 2.0): RouteShape? {
            if (points.size < 2) return null
            val lat0 = points.sumOf { it.lat } / points.size
            val lon0 = points.sumOf { it.lon } / points.size
            val k = Math.toRadians(1.0) * Geo.EARTH_M
            val cx = cos(Math.toRadians(lat0))
            val x = DoubleArray(points.size) { (points[it].lon - lon0) * k * cx }
            val y = DoubleArray(points.size) { (points[it].lat - lat0) * k }
            val keep = BooleanArray(points.size)
            // Simplify each segment (between manual pauses) on its own so breaks stay where they are.
            var s = 0
            for (i in 1..points.size) {
                if (i == points.size || points[i].brk) { simplify(x, y, s, i - 1, toleranceM, keep); s = i }
            }
            val kept = (points.indices).filter { keep[it] }
            return RouteShape(
                FloatArray(kept.size) { x[kept[it]].toFloat() }, FloatArray(kept.size) { y[kept[it]].toFloat() },
                kept.toIntArray(), BooleanArray(kept.size) { it == 0 || points[kept[it]].brk }, lat0, lon0,
            )
        }

        /** Douglas–Peucker, iterative. */
        private fun simplify(x: DoubleArray, y: DoubleArray, from: Int, to: Int, tol: Double, keep: BooleanArray) {
            keep[from] = true; keep[to] = true
            if (to - from < 2) return
            val stack = ArrayDeque<Pair<Int, Int>>(); stack.addLast(from to to)
            while (stack.isNotEmpty()) {
                val (a, b) = stack.removeLast()
                var maxD = 0.0; var at = -1
                val dx = x[b] - x[a]; val dy = y[b] - y[a]; val len = sqrt(dx * dx + dy * dy)
                for (i in a + 1 until b) {
                    val d = if (len < 1e-9) sqrt((x[i] - x[a]).let { it * it } + (y[i] - y[a]).let { it * it })
                    else abs(dy * x[i] - dx * y[i] + x[b] * y[a] - y[b] * x[a]) / len
                    if (d > maxD) { maxD = d; at = i }
                }
                if (at >= 0 && maxD > tol) { keep[at] = true; stack.addLast(a to at); stack.addLast(at to b) }
            }
        }
    }
}

/** Compact binary form of a track (about 10 bytes a fix): varint deltas, 1e-6° positions, decimetre altitude. */
object TrackCodec {
    private const val VERSION = 1

    fun encode(points: List<Fix>): ByteArray {
        val out = java.io.ByteArrayOutputStream(points.size * 10 + 8)
        out.write(VERSION)
        uvar(out, points.size.toLong())
        var t = 0L; var la = 0L; var lo = 0L; var al = 0L
        for (p in points) {
            val flags = (if (p.alt != null) 1 else 0) or (if (p.brk) 2 else 0)
            out.write(flags)
            val nt = p.t; val nla = Math.round(p.lat * 1e6); val nlo = Math.round(p.lon * 1e6)
            svar(out, nt - t); svar(out, nla - la); svar(out, nlo - lo)
            t = nt; la = nla; lo = nlo
            if (p.alt != null) { val na = Math.round(p.alt * 10); svar(out, na - al); al = na }
            uvar(out, Math.round(p.acc * 10.0).coerceAtLeast(0))
        }
        return out.toByteArray()
    }

    fun decode(bytes: ByteArray): List<Fix> {
        val r = Reader(bytes)
        require(r.byte() == VERSION) { "Unknown track format" }
        val n = r.uvar().toInt()
        val out = ArrayList<Fix>(n)
        var t = 0L; var la = 0L; var lo = 0L; var al = 0L
        repeat(n) {
            val flags = r.byte()
            t += r.svar(); la += r.svar(); lo += r.svar()
            val alt = if (flags and 1 != 0) { al += r.svar(); al / 10.0 } else null
            val acc = r.uvar() / 10f
            out += Fix(t, la / 1e6, lo / 1e6, alt, acc, brk = flags and 2 != 0)
        }
        return out
    }

    private fun uvar(out: java.io.ByteArrayOutputStream, v: Long) {
        var x = v
        while (x and 0x7FL.inv() != 0L) { out.write(((x and 0x7F) or 0x80).toInt()); x = x ushr 7 }
        out.write(x.toInt())
    }
    private fun svar(out: java.io.ByteArrayOutputStream, v: Long) = uvar(out, (v shl 1) xor (v shr 63))

    private class Reader(val b: ByteArray) {
        var i = 0
        fun byte(): Int = b[i++].toInt() and 0xFF
        fun uvar(): Long { var shift = 0; var r = 0L; while (true) { val x = byte(); r = r or ((x and 0x7F).toLong() shl shift); if (x and 0x80 == 0) return r; shift += 7 } }
        fun svar(): Long { val u = uvar(); return (u ushr 1) xor -(u and 1) }
    }
}

/** Pace and speed text. */
object Pace {
    fun pace(secPerKm: Double?): String {
        if (secPerKm == null || secPerKm.isNaN() || secPerKm > 3600 || secPerKm <= 0) return "–:––"
        val s = Math.round(secPerKm); return "%d:%02d".format(s / 60, s % 60)
    }
    fun paceOf(mps: Double?): String = pace(mps?.takeIf { it > 0.2 }?.let { 1000.0 / it })
    fun speed(mps: Double?): String = mps?.let { "%.1f".format(it * 3.6) } ?: "–"
    fun km(m: Double): String = if (m < 10_000) "%.2f".format(m / 1000) else "%.1f".format(m / 1000)
    fun clock(ms: Long): String {
        val s = ms / 1000; val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }
}
