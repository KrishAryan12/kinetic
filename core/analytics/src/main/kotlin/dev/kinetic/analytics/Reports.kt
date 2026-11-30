package dev.kinetic.analytics

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

/** One line of a report: a signal's value this period vs the previous one. */
data class ReportLine(val key: String, val label: String, val now: String, val before: String?, val change: String?, val tone: Int, val n: Int)

data class Report(
    val title: String, val from: LocalDate, val to: LocalDate,
    val lines: List<ReportLine>, val highlights: List<String>, val sessions: Int, val sessionMinutes: Int,
)

/**
 * Weekly report (Mon–Sun) and monthly "release notes" v1, built from Explore's day table: each signal's mean in the
 * period vs the previous equal period, with days counted. Highlights are templated: shifts, records set in the
 * period, the top new finding. Nothing is said about signals with fewer than 3 days of data.
 */
object Reports {
    const val VERSION = 1
    private val keys = listOf("recovery", "hrv", "rhr", "sleep_min", "deep_min", "sleep_eff", "bedtime", "steps", "exercise_min", "load", "kcal", "cal:meeting_min")
    private val d = DateTimeFormatter.ofPattern("d MMM")

    fun lastWeek(today: LocalDate): Pair<LocalDate, LocalDate> {
        val mon = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1)
        return mon to mon.plusDays(6)
    }

    fun lastMonth(today: LocalDate): Pair<LocalDate, LocalDate> {
        val first = today.withDayOfMonth(1).minusMonths(1)
        return first to first.withDayOfMonth(first.lengthOfMonth())
    }

    fun build(r: ExploreResult, from: LocalDate, to: LocalDate, sessions: List<Activity>, monthly: Boolean): Report {
        val m = r.matrix
        val len = (to.toEpochDay() - from.toEpochDay() + 1)
        val pFrom = from.toEpochDay() - len; val pTo = from.toEpochDay() - 1
        fun vals(k: String, a: Long, b: Long): List<Double> { val c = m.col(k) ?: return emptyList(); return m.days.indices.filter { m.days[it] in a..b }.mapNotNull { c[it] } }
        val lines = keys.mapNotNull { k ->
            val f = m.feature(k) ?: return@mapNotNull null
            val now = vals(k, from.toEpochDay(), to.toEpochDay()); if (now.size < 3) return@mapNotNull null
            val before = vals(k, pFrom, pTo)
            val nm = now.average(); val bm = before.takeIf { it.size >= 3 }?.average()
            val diff = bm?.let { nm - it }
            val tone = when { diff == null || f.higherIsBetter == 0 -> 0; abs(diff) < 1e-9 -> 0; (diff > 0) == (f.higherIsBetter > 0) -> 1; else -> -1 }
            val change = diff?.let { dd -> if (f.unit == "clock") "${if (dd >= 0) "+" else "−"}${abs(dd).toInt()} min" else (if (dd >= 0) "+" else "−") + f.fmt(abs(dd)) }
            ReportLine(k, f.label, f.fmt(nm), bm?.let(f::fmt), change, tone, now.size)
        }
        val inPeriod = sessions.filter { !it.rejected && it.category != Category.RIDE && LocalDate.ofEpochDay(it.startMs / 86_400_000L) in from..to.plusDays(1) }
        val highlights = buildList {
            r.changePoints.filter { it.atDay in from.toEpochDay()..to.toEpochDay() }.forEach { c ->
                val f = m.feature(c.key) ?: return@forEach
                add("${f.label} shifted ${if (c.after > c.before) "up" else "down"} on ${LocalDate.ofEpochDay(c.atDay).format(d)}: ${f.fmt(c.before)} → ${f.fmt(c.after)}.")
            }
            r.records.filter { it.day in from.toEpochDay()..to.toEpochDay() }.take(3).forEach { add("Record: ${it.title.lowercase()}, ${it.value} on ${LocalDate.ofEpochDay(it.day).format(d)}.") }
            lines.filter { it.tone != 0 && it.change != null }.sortedByDescending { abs(it.tone) }.take(if (monthly) 3 else 2).forEach { l ->
                add("${l.label} ${l.now} vs ${l.before} the ${if (monthly) "month" else "week"} before (${l.change}, ${l.n} days).")
            }
            if (monthly) r.findings.firstOrNull()?.let { add("Strongest link so far: ${it.sentence()}") }
        }
        val title = if (monthly) "Release notes · ${from.month.name.lowercase().replaceFirstChar(Char::uppercase)} ${from.year}" else "Week of ${from.format(d)}"
        return Report(title, from, to, lines, highlights, inPeriod.size, inPeriod.sumOf { it.minutes })
    }
}
