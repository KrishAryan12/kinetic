package dev.kinetic.feature.today

import dev.kinetic.analytics.DayValue
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

/** Google Health-style views of one metric. */
enum class Period(val short: String) { DAY("D"), WEEK("W"), MONTH("M"), HALF("6M"), YEAR("Y") }

data class Window(val from: LocalDate, val to: LocalDate, val title: String) {
    val days: Int get() = (to.toEpochDay() - from.toEpochDay() + 1).toInt()
}

/** One chart point: a day, or a week/month bucket starting at [epochDay]. */
data class Bucket(val epochDay: Long, val value: Double?, val days: Int = 1)

data class Summary(val avg: Double?, val min: DayValue?, val max: DayValue?, val total: Double?, val n: Int)

object Periods {
    private val dm = DateTimeFormatter.ofPattern("d MMM")
    private val dmy = DateTimeFormatter.ofPattern("d MMM yyyy")

    fun window(p: Period, offset: Int, today: LocalDate): Window = when (p) {
        Period.DAY -> today.minusDays(offset.toLong()).let { d ->
            Window(d, d, when (offset) { 0 -> "Today"; 1 -> "Yesterday"; else -> d.format(DateTimeFormatter.ofPattern("EEE d MMM")) })
        }
        Period.WEEK -> {
            val mon = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(offset.toLong())
            Window(mon, mon.plusDays(6), when (offset) { 0 -> "This week"; 1 -> "Last week"; else -> range(mon, mon.plusDays(6)) })
        }
        Period.MONTH -> {
            val first = today.withDayOfMonth(1).minusMonths(offset.toLong())
            Window(first, first.with(TemporalAdjusters.lastDayOfMonth()), if (offset == 0) "This month" else first.format(DateTimeFormatter.ofPattern(if (first.year == today.year) "MMMM" else "MMMM yyyy")))
        }
        Period.HALF -> {
            val end = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).minusWeeks(26L * offset)
            val start = end.minusWeeks(26).plusDays(1)
            Window(start, end, if (offset == 0) "Last 6 months" else range(start, end))
        }
        Period.YEAR -> {
            val first = today.withDayOfYear(1).minusYears(offset.toLong())
            Window(first, first.with(TemporalAdjusters.lastDayOfYear()), if (offset == 0) "This year" else "${first.year}")
        }
    }

    private fun range(a: LocalDate, b: LocalDate) = if (a.year == b.year) "${a.format(dm)} – ${b.format(dmy)}" else "${a.format(dmy)} – ${b.format(dmy)}"

    /** Daily values for the window; 6 months as weekly averages, a year as monthly averages (of days with data). */
    fun buckets(p: Period, w: Window, days: List<DayValue>): List<Bucket> {
        val by = days.associateBy { it.epochDay }
        val daily = (w.from.toEpochDay()..w.to.toEpochDay()).map { Bucket(it, by[it]?.value) }
        return when (p) {
            Period.HALF -> daily.chunked(7).map { ch -> Bucket(ch.first().epochDay, ch.mapNotNull { it.value }.takeIf { it.isNotEmpty() }?.average(), ch.size) }
            Period.YEAR -> daily.groupBy { LocalDate.ofEpochDay(it.epochDay).monthValue }.values.map { ch ->
                Bucket(ch.first().epochDay, ch.mapNotNull { it.value }.takeIf { it.isNotEmpty() }?.average(), ch.size)
            }
            else -> daily
        }
    }

    fun summary(days: List<DayValue>): Summary {
        val v = days.filter { it.value != null }
        if (v.isEmpty()) return Summary(null, null, null, null, 0)
        return Summary(v.map { it.value!! }.average(), v.minByOrNull { it.value!! }, v.maxByOrNull { it.value!! }, v.sumOf { it.value!! }, v.size)
    }

    fun bucketLabel(p: Period, b: Bucket): String {
        val d = LocalDate.ofEpochDay(b.epochDay)
        return when (p) {
            Period.HALF -> "Week of ${d.format(dm)}"
            Period.YEAR -> d.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
            else -> d.format(DateTimeFormatter.ofPattern("EEE d MMM"))
        }
    }
}
