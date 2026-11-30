package dev.kinetic.analytics

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.sqrt

/** Sleep regularity and timing. */
object Regularity {
    const val VERSION = 1

    /**
     * Sleep Regularity Index (Phillips et al., 2017): over consecutive day pairs, the share of minutes in the same
     * state (asleep/awake) 24 h apart, scaled to −100…100. Asleep = inside any non-awake stage (or inside the night
     * when it has no stages). Needs ≥ 5 consecutive pairs with a night on both days.
     */
    fun sri(nights: List<SleepNight>, from: LocalDate, to: LocalDate, zone: ZoneId): Pair<Int, Int>? {
        val grid = HashMap<Long, BooleanArray>() // epochDay → asleep per minute of that local day
        fun mark(a: Long, b: Long) {
            var t = a
            while (t < b) {
                val z = Instant.ofEpochMilli(t).atZone(zone)
                val arr = grid.getOrPut(z.toLocalDate().toEpochDay()) { BooleanArray(1440) }
                arr[z.hour * 60 + z.minute] = true
                t += 60_000
            }
        }
        val covered = HashSet<Long>()
        nights.forEach { n ->
            covered += Instant.ofEpochMilli(n.endMs).atZone(zone).toLocalDate().toEpochDay()
            val asleep = n.stages.filter { it.stage != Stage.AWAKE && it.stage != Stage.UNKNOWN }
            if (asleep.isEmpty()) mark(n.startMs, n.endMs) else asleep.forEach { mark(it.startMs, it.endMs) }
        }
        var same = 0L; var total = 0L; var pairs = 0
        var d = from.toEpochDay()
        while (d < to.toEpochDay()) {
            if (d in covered && d + 1 in covered) {
                val a = grid[d] ?: BooleanArray(1440); val b = grid[d + 1] ?: BooleanArray(1440)
                for (m in 0 until 1440) { if (a[m] == b[m]) same++; total++ }
                pairs++
            }
            d++
        }
        if (pairs < 5) return null
        return Math.round(200.0 * same / total - 100).toInt() to pairs
    }

    /**
     * Social jetlag (Wittmann et al., 2006): |mean sleep midpoint on free days − on work days|, in minutes.
     * Free = nights before Saturday and Sunday. Needs ≥ 2 of each.
     */
    fun socialJetlag(midpoints: Map<Long, Double>): Double? {
        val free = midpoints.filterKeys { LocalDate.ofEpochDay(it).dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) }.values
        val work = midpoints.filterKeys { LocalDate.ofEpochDay(it).dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) }.values
        if (free.size < 2 || work.size < 2) return null
        return abs(free.average() - work.average())
    }
}

data class ChangePoint(val key: String, val atDay: Long, val before: Double, val after: Double, val nBefore: Int, val nAfter: Int, val p: Double)

/**
 * Single change-point search (v1): the split (≥ 10 values each side) with the largest Welch t; reported when
 * p < 0.01 and the shift is at least half a standard deviation. A deterministic stand-in for CUSUM-style detection.
 */
object ChangePoints {
    const val VERSION = 1

    fun find(key: String, days: List<Long>, v: List<Double?>, minSide: Int = 10): ChangePoint? {
        val pts = days.indices.mapNotNull { i -> v[i]?.let { days[i] to it } }
        if (pts.size < 2 * minSide) return null
        val sd = Stats.sd(pts.map { it.second }); if (sd.isNaN() || sd == 0.0) return null
        var best: ChangePoint? = null; var bestT = 0.0
        for (k in minSide..pts.size - minSide) {
            val a = pts.subList(0, k).map { it.second }; val b = pts.subList(k, pts.size).map { it.second }
            val va = Stats.sd(a).let { it * it } / a.size; val vb = Stats.sd(b).let { it * it } / b.size
            if (va + vb == 0.0) continue
            val t = abs(a.average() - b.average()) / sqrt(va + vb)
            if (t > bestT) { bestT = t; best = ChangePoint(key, pts[k].first, a.average(), b.average(), a.size, b.size, Stats.welchP(a, b)) }
        }
        return best?.takeIf { it.p < 0.01 && abs(it.after - it.before) >= 0.5 * sd }
    }
}

object Weekday {
    /** Mean per weekday (Mon…Sun) with counts; null where fewer than 2 values. */
    fun profile(days: List<Long>, v: List<Double?>): List<Pair<Double?, Int>> {
        val g = days.indices.filter { v[it] != null }.groupBy { LocalDate.ofEpochDay(days[it]).dayOfWeek.value - 1 }
        return (0..6).map { d -> val xs = g[d].orEmpty().map { v[it]!! }; (if (xs.size >= 2) xs.average() else null) to xs.size }
    }
}

data class PeriodChange(val key: String, val recent: Double, val previous: Double, val nRecent: Int, val nPrevious: Int, val p: Double) {
    val pct get() = if (previous != 0.0) (recent - previous) / abs(previous) * 100 else null
}

object Periods {
    /** Last [len] days vs the [len] before; each side needs ⅓ of its days. */
    fun compare(key: String, v: List<Double?>, len: Int = 30): PeriodChange? {
        if (v.size < 2 * len) return null
        val r = v.takeLast(len).filterNotNull(); val p = v.dropLast(len).takeLast(len).filterNotNull()
        if (r.size < len / 3 || p.size < len / 3) return null
        return PeriodChange(key, r.average(), p.average(), r.size, p.size, Stats.welchP(r, p))
    }
}

data class Record(val title: String, val value: String, val day: Long)

object Records {
    /** Best value per feature: highest, or lowest when lower is better. Ignores features with < 14 values. */
    fun of(m: DayMatrix): List<Record> = m.features.filter { !it.binary && it.unit != "clock" && it.group != FGroup.FOOD }.mapNotNull { f ->
        val col = m.col(f.key) ?: return@mapNotNull null
        val ix = col.indices.filter { col[it] != null }
        if (ix.size < 14) return@mapNotNull null
        val best = if (f.higherIsBetter < 0) ix.minBy { col[it]!! } else ix.maxBy { col[it]!! }
        if (f.higherIsBetter == 0 && f.group == FGroup.RECOVERY) return@mapNotNull null
        Record(when { f.higherIsBetter < 0 -> "Lowest ${f.label.lowercase()}"; else -> "Highest ${f.label.lowercase()}" }.replace("Highest sleep", "Longest sleep")
            .replace("Highest exercise", "Most exercise").replace("Highest steps", "Most steps").replace("Highest badminton", "Longest badminton day"),
            f.fmt(col[best]!!), m.days[best])
    } + streak(m)

    /** Longest run of nights with ≥ 7 h asleep. */
    private fun streak(m: DayMatrix): List<Record> {
        val s = m.col("sleep_min") ?: return emptyList()
        var best = 0; var cur = 0; var end = -1
        s.forEachIndexed { i, v -> if (v != null && v >= 420) { cur++; if (cur > best) { best = cur; end = i } } else cur = 0 }
        return if (best >= 2) listOf(Record("Longest 7 h+ sleep streak", "$best nights", m.days[end])) else emptyList()
    }
}

data class DriftFlag(val day: Long, val parts: List<Pair<String, Double>>)

/**
 * Early-warning flag v1 (my own heuristic): on a day, at least 3 of resting HR ↑, HRV ↓, breathing rate ↑ and skin
 * temperature ↑ sit ≥ 1 robust SD from your 60-day baseline in the unfavourable direction. Describes a pattern only.
 */
object Drift {
    const val VERSION = 1
    private val dirs = mapOf("rhr" to 1, "hrv" to -1, "resp" to 1, "temp" to 1)

    fun check(m: DayMatrix, dayIndex: Int): DriftFlag? {
        val d = m.days[dayIndex]
        val parts = dirs.mapNotNull { (k, dir) ->
            val col = m.col(k) ?: return@mapNotNull null
            val today = col[dayIndex] ?: return@mapNotNull null
            val series = m.days.mapIndexed { i, day -> DayValue(day, if (k == "hrv") col[i]?.takeIf { it > 0 }?.let(Math::log) else col[i]) }
            val b = Baseline.of(series, d)?.takeIf { it.ready } ?: return@mapNotNull null
            val z = b.z(if (k == "hrv") Math.log(today) else today) * dir
            if (z >= 1.0) k to z else null
        }
        return if (parts.size >= 3) DriftFlag(d, parts) else null
    }
}

object HeartRate {
    /**
     * Night HR dip v1: 1 − (mean HR while asleep ÷ mean HR while awake that day), in %, plus time of the lowest
     * 5-minute mean while asleep. Needs ≥ 60 asleep and ≥ 60 awake readings.
     */
    fun nightDip(asleep: List<Pair<Long, Double>>, awake: List<Pair<Long, Double>>): Pair<Double, Long>? {
        if (asleep.size < 60 || awake.size < 60) return null
        val dip = (1 - asleep.map { it.second }.average() / awake.map { it.second }.average()) * 100
        val lowest = asleep.groupBy { it.first / 300_000 }.minBy { (_, v) -> v.map { it.second }.average() }.key * 300_000 + 150_000
        return dip to lowest
    }

    /**
     * Heart-rate recovery: peak of the last 2 minutes of the session minus the mean HR at +1 and +2 minutes after
     * it ended (±30 s). Null when readings are missing. The band's sampling rate limits precision.
     */
    fun recovery(hr: List<Pair<Long, Double>>, endMs: Long): Pair<Double?, Double?> {
        val peak = hr.filter { it.first in endMs - 120_000..endMs }.maxOfOrNull { it.second } ?: return null to null
        fun at(off: Long) = hr.filter { abs(it.first - (endMs + off)) <= 30_000 }.map { it.second }.takeIf { it.isNotEmpty() }?.average()
        return at(60_000)?.let { peak - it } to at(120_000)?.let { peak - it }
    }

    /** Cardiac drift: mean HR of the second half vs the first half of a session, in %. */
    fun drift(hr: List<Pair<Long, Double>>, startMs: Long, endMs: Long): Double? {
        val mid = (startMs + endMs) / 2
        val a = hr.filter { it.first in startMs until mid }.map { it.second }; val b = hr.filter { it.first in mid until endMs }.map { it.second }
        if (a.size < 5 || b.size < 5) return null
        return (b.average() / a.average() - 1) * 100
    }
}
