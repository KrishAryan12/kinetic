package dev.kinetic.analytics

import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** One measure of a month of sleep, against a typical adult range and against last month. */
data class SleepMeasure(
    val key: String, val label: String, val value: Double, val text: String,
    /** Typical adult range (population guidance, not a diagnosis), or null where there isn't one. */
    val typical: ClosedFloatingPointRange<Double>?, val typicalText: String?,
    val previous: Double?, val better: Int, val about: String,
) {
    val inRange: Boolean? get() = typical?.let { value in it }
}

enum class Chronotype(val label: String, val line: String) {
    EARLY("Early riser", "Your sleep sits early: mornings are likely your sharpest time."),
    MIDDLE("In between", "Your sleep sits mid-range: neither a strong lark nor an owl."),
    LATE("Night owl", "Your sleep sits late: evenings likely suit you, early starts cost you."),
}

/** A month of sleep in one page: about ten measures, your chronotype and what stands out. */
data class SleepProfile(
    val nights: Int, val fromDay: Long, val toDay: Long,
    val measures: List<SleepMeasure>, val chronotype: Chronotype?, val midpointMin: Int?,
    val highlights: List<String>,
)

object SleepProfiles {
    const val MIN_NIGHTS = 14

    private data class N(val start: Long, val end: Long, val st: SleepStats, val day: Long)

    /** [nights] are main sleeps of the last month; [prev] those of the month before (for change). */
    fun build(nights: List<SleepNight>, prev: List<SleepNight>, zone: ZoneId, naps: Int, restingHr: List<DayValue>): SleepProfile? {
        fun parse(l: List<SleepNight>) = l.filter { it.mainSleep }.map { N(it.startMs, it.endMs, SleepCalc.stats(it), Instant.ofEpochMilli(it.endMs).atZone(zone).toLocalDate().toEpochDay()) }
        val cur = parse(nights); val old = parse(prev)
        if (cur.size < MIN_NIGHTS) return null

        fun clockMin(ms: Long, shift: Int = 0): Double { val z = Instant.ofEpochMilli(ms).atZone(zone); return ((z.hour * 60 + z.minute + shift) % 1440).toDouble() }
        // Bed times wrap midnight: measure minutes after noon so 23:30 and 00:30 are an hour apart, not 23.
        fun bed(l: List<N>) = l.map { clockMin(it.start, 720) }
        fun wake(l: List<N>) = l.map { clockMin(it.end) }
        fun sd(xs: List<Double>): Double? = if (xs.size < 3) null else { val m = xs.average(); sqrt(xs.sumOf { (it - m) * (it - m) } / (xs.size - 1)) }
        fun med(xs: List<Double>) = xs.sorted().let { it[it.size / 2] }
        fun avgOf(l: List<N>, f: (N) -> Double?) = l.mapNotNull(f).takeIf { it.isNotEmpty() }?.average()
        fun stagePct(n: N, s: Stage): Double? = n.st.byStage[s]?.let { if (n.st.asleepMin > 0) it * 100.0 / n.st.asleepMin else null }
        fun hm(min: Double) = "${(min / 60).toInt()} h ${(min % 60).roundToInt()} min"
        fun clock(min: Double) = "%02d:%02d".format(((min.roundToInt() % 1440) + 1440) % 1440 / 60, ((min.roundToInt() % 1440) + 1440) % 1440 % 60)

        val m = ArrayList<SleepMeasure>()
        val dur = avgOf(cur) { it.st.asleepMin.toDouble() }!!
        m += SleepMeasure("duration", "Time asleep", dur, hm(dur), 420.0..540.0, "7–9 h", avgOf(old) { it.st.asleepMin.toDouble() }, 0, "Average per night")
        val enough = cur.count { it.st.asleepMin >= 420 } * 100.0 / cur.size
        m += SleepMeasure("enough", "Nights of 7 h+", enough, "${enough.roundToInt()} %", 70.0..100.0, "most nights", old.takeIf { it.isNotEmpty() }?.let { o -> o.count { it.st.asleepMin >= 420 } * 100.0 / o.size }, 1, "Share of nights with at least 7 hours")
        val bedMed = med(bed(cur)); val wakeMed = med(wake(cur))
        m += SleepMeasure("bed", "Usual bedtime", bedMed, clock(bedMed - 720), null, null, old.takeIf { it.size >= 3 }?.let { med(bed(it)) }, 0, "Median time you fell asleep")
        m += SleepMeasure("wake", "Usual wake time", wakeMed, clock(wakeMed), null, null, old.takeIf { it.size >= 3 }?.let { med(wake(it)) }, 0, "Median time you woke")
        sd(bed(cur))?.let { m += SleepMeasure("bedvar", "Bedtime consistency", it, "± ${it.roundToInt()} min", 0.0..45.0, "within ± 45 min", sd(bed(old)), -1, "How much your bedtime moves night to night (standard deviation)") }
        sd(wake(cur))?.let { m += SleepMeasure("wakevar", "Wake consistency", it, "± ${it.roundToInt()} min", 0.0..45.0, "within ± 45 min", sd(wake(old)), -1, "How much your wake time moves") }
        avgOf(cur) { stagePct(it, Stage.DEEP) }?.let { m += SleepMeasure("deep", "Deep sleep", it, "${it.roundToInt()} %", 10.0..25.0, "10–25 %", avgOf(old) { n -> stagePct(n, Stage.DEEP) }, 1, "Share of sleep in deep stages") }
        avgOf(cur) { stagePct(it, Stage.REM) }?.let { m += SleepMeasure("rem", "REM sleep", it, "${it.roundToInt()} %", 15.0..30.0, "15–30 %", avgOf(old) { n -> stagePct(n, Stage.REM) }, 1, "Share of sleep in REM") }
        avgOf(cur) { it.st.efficiency * 100 }?.let { m += SleepMeasure("eff", "Sleep efficiency", it, "${it.roundToInt()} %", 85.0..100.0, "85 % or more", avgOf(old) { n -> n.st.efficiency * 100 }, 1, "Time asleep out of time in bed") }
        avgOf(cur) { it.st.awakenings.toDouble() }?.let { m += SleepMeasure("wakeups", "Awakenings", it, "%.1f a night".format(it), null, null, avgOf(old) { n -> n.st.awakenings.toDouble() }, -1, "Times you woke during the night") }
        // Weekend shift: how much later you sleep on free days ("social jet lag").
        val wkd = cur.filter { java.time.LocalDate.ofEpochDay(it.day).dayOfWeek.value in 6..7 }; val wk = cur - wkd.toSet()
        if (wkd.size >= 3 && wk.size >= 5) {
            fun mid(l: List<N>) = med(l.map { ((it.start + it.end) / 2).let { t -> clockMin(t, 720) } })
            val shift = mid(wkd) - mid(wk)
            m += SleepMeasure("social", "Weekend shift", shift, "${if (shift >= 0) "+" else "−"}${hm(kotlin.math.abs(shift))}", -60.0..60.0, "under 1 h", null, -1, "How much later your sleep's midpoint sits at weekends")
        }
        m += SleepMeasure("naps", "Naps", naps.toDouble(), "$naps this month", null, null, null, 0, "Daytime sleeps your band recorded")
        val rhr = restingHr.mapNotNull { it.value }
        if (rhr.size >= 10) m += SleepMeasure("rhr", "Resting heart rate", rhr.average(), "${rhr.average().roundToInt()} bpm", null, null, null, -1, "Average over the month")

        // Chronotype from the sleep midpoint on free days when there are enough, else all nights.
        val base = if (wkd.size >= 4) wkd else cur
        val midMin = med(base.map { clockMin((it.start + it.end) / 2) }.map { if (it > 720) it - 1440 else it })
        val chrono = when { midMin < 3 * 60 -> Chronotype.EARLY; midMin <= 4 * 60 + 30 -> Chronotype.MIDDLE; else -> Chronotype.LATE }

        val hl = buildList {
            m.filter { it.inRange == false }.forEach { add("${it.label} (${it.text}) is outside the typical ${it.typicalText}.") }
            m.filter { it.previous != null && it.better != 0 }.forEach { x ->
                val d = x.value - x.previous!!
                val rel = if (x.previous == 0.0) 0.0 else kotlin.math.abs(d / x.previous)
                if (rel >= 0.1) add("${x.label} ${if (d * x.better > 0) "improved" else "slipped"} from last month.")
            }
        }.take(4)
        return SleepProfile(cur.size, cur.minOf { it.day }, cur.maxOf { it.day }, m, chrono, ((midMin + 1440) % 1440).roundToInt(), hl)
    }
}
