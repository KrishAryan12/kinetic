package dev.kinetic.analytics

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

enum class CalCategory(val label: String) { MEETING("Meeting"), FOCUS("Focus work"), TRAVEL("Travel"), SPORT("Sport"), SOCIAL("Social"), OTHER("Other") }

/** One occurrence of a calendar event (recurring events give one per instance). Read-only copy of CalendarContract. */
data class CalEvent(
    val id: String, val eventId: Long, val calendarId: Long, val title: String,
    val startMs: Long, val endMs: Long, val allDay: Boolean,
    val location: String? = null, val attendees: Int = 0, val recurring: Boolean = false, val busy: Boolean = true,
) { val minutes get() = ((endMs - startMs) / 60_000).toInt() }

enum class ClassSource { CORRECTION, RULE, ATTENDEES, DEFAULT }
data class Classified(val event: CalEvent, val category: CalCategory, val source: ClassSource, val matched: String?)

/**
 * Calendar classification v1: your correction for this title always wins; then keyword rules in a fixed order
 * (travel, sport, social, focus, meeting); then "has other attendees" → meeting; otherwise other.
 * Corrections are keyed by the normalised title so "Badminton w/ Rahul" and "badminton w/ rahul 2" share one.
 */
object CalendarClassifier {
    const val VERSION = 1

    private val rules: List<Pair<CalCategory, Regex>> = listOf(
        CalCategory.TRAVEL to "flight|airport|boarding|check.?in|train|railway|station|bus to|cab to|uber|ola|trip|travel|\\bto [a-z]{3}\\b|indigo|vistara|air india|akasa|✈",
        CalCategory.SPORT to "badminton|gym|workout|run|running|jog|yoga|swim|football|cricket|tennis|squash|pickleball|basketball|cycling|cycle|hike|trek|training|match|tournament|pilates|climb",
        CalCategory.SOCIAL to "dinner|lunch with|brunch|party|birthday|bday|drinks|wedding|hangout|hang out|movie|date night|coffee with|get.?together|reunion|concert|festival",
        CalCategory.FOCUS to "focus|deep work|heads.?down|no meetings|study|studying|revision|writing|reading|block|dnd|exam prep|thesis",
        CalCategory.MEETING to "meeting|sync|call|stand.?up|standup|1:1|1-1|one.on.one|interview|review|demo|retro|planning|catch.?up|zoom|google meet|teams|townhall|all.?hands|class|lecture|seminar|webinar|workshop",
    ).map { (c, p) -> c to Regex("(?i)(?<![a-z])($p)(?![a-z])") }

    fun key(title: String): String = title.lowercase().replace(Regex("[^\\p{L} ]"), " ").replace(Regex("\\s+"), " ").trim()

    fun classify(e: CalEvent, corrections: Map<String, CalCategory>): Classified {
        corrections[key(e.title)]?.let { return Classified(e, it, ClassSource.CORRECTION, null) }
        val hay = e.title + " " + (e.location ?: "")
        for ((c, r) in rules) r.find(hay)?.let { return Classified(e, c, ClassSource.RULE, it.value.lowercase()) }
        if (e.attendees >= 2) return Classified(e, CalCategory.MEETING, ClassSource.ATTENDEES, null)
        return Classified(e, CalCategory.OTHER, ClassSource.DEFAULT, null)
    }

    fun why(c: Classified): String = when (c.source) {
        ClassSource.CORRECTION -> "You set this"
        ClassSource.RULE -> "Matched \"${c.matched}\""
        ClassSource.ATTENDEES -> "Has ${c.event.attendees} attendees"
        ClassSource.DEFAULT -> "No rule matched"
    }
}

data class Bedtime(val bedMs: Long, val wakeMs: Long, val needMin: Int, val reason: String)
data class Brief(val lines: List<String>, val bedtime: Bedtime?, val today: List<Classified>, val tomorrowFirst: Classified?)

/**
 * Morning brief v1: today's recovery next to today's plan, and a suggested bedtime from tomorrow's first event.
 * Templated from numbers; one suggestion per sport event at most.
 */
object MorningBrief {
    const val VERSION = 1
    const val PREP_MIN = 60
    const val TRAVEL_PREP_MIN = 90
    const val LATENCY_MIN = 15
    private val hhmm = DateTimeFormatter.ofPattern("HH:mm")

    fun build(
        recovery: Int?, today: List<Classified>, tomorrow: List<Classified>, nowMs: Long, tomorrowDate: LocalDate,
        needMin: Int?, usualWakeMin: Int?, zone: ZoneId,
    ): Brief {
        fun t(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).format(hhmm)
        val timed = today.filter { !it.event.allDay }.sortedBy { it.event.startMs }
        val lines = mutableListOf<String>()
        val upcoming = timed.filter { it.event.endMs > nowMs }
        upcoming.filter { it.category == CalCategory.SPORT }.take(2).forEach { s ->
            val name = s.event.title.trim()
            lines += when {
                recovery == null -> "$name at ${t(s.event.startMs)}. Recovery isn't ready yet."
                recovery < 34 -> "$name at ${t(s.event.startMs)}, recovery is low ($recovery): consider a lighter session."
                recovery >= 67 -> "$name at ${t(s.event.startMs)}, recovery is high ($recovery): a good day to push."
                else -> "$name at ${t(s.event.startMs)}, recovery is around your baseline ($recovery)."
            }
        }
        upcoming.filter { it.category == CalCategory.TRAVEL }.take(1).forEach { lines += "Travel: ${it.event.title.trim()} at ${t(it.event.startMs)}." }
        val meetMin = timed.filter { it.category == CalCategory.MEETING }.sumOf { it.event.minutes }
        if (meetMin >= 180) {
            val gap = longestGap(timed.map { it.event.startMs to it.event.endMs }, maxOf(nowMs, timed.first().event.startMs), timed.maxOf { it.event.endMs })
            lines += "${hm(meetMin)} of meetings today" + (gap?.takeIf { (it.second - it.first) >= 45 * 60_000L }?.let { ", longest free stretch ${t(it.first)}–${t(it.second)}" } ?: "") + "."
        } else if (upcoming.isNotEmpty() && lines.isEmpty()) {
            lines += "${upcoming.size} ${if (upcoming.size == 1) "event" else "events"} left today, next ${upcoming.first().event.title.trim()} at ${t(upcoming.first().event.startMs)}."
        }
        if (timed.isEmpty() && today.none { it.event.allDay }) lines += "Nothing on your calendar today."

        val first = tomorrow.filter { !it.event.allDay && Instant.ofEpochMilli(it.event.startMs).atZone(zone).hour < 13 }.minByOrNull { it.event.startMs }
        return Brief(lines, bedtime(first, tomorrowDate, needMin, usualWakeMin, zone), today, first)
    }

    /** Wake target: tomorrow's first event before 13:00 minus prep (90 min for travel), else your usual wake time. */
    fun bedtime(first: Classified?, tomorrow: LocalDate, needMin: Int?, usualWakeMin: Int?, zone: ZoneId): Bedtime? {
        fun t(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).format(hhmm)
        val need = needMin ?: return null
        val midnight = tomorrow.atStartOfDay(zone).toInstant().toEpochMilli()
        val usualWakeMs = usualWakeMin?.let { midnight + it * 60_000L }
        val prep = if (first?.category == CalCategory.TRAVEL) TRAVEL_PREP_MIN else PREP_MIN
        val eventWake = first?.let { it.event.startMs - prep * 60_000L }
        val (wake, reason) = when {
            eventWake != null && (usualWakeMs == null || eventWake < usualWakeMs) ->
                eventWake to "First event tomorrow: ${first.event.title.trim()} at ${t(first.event.startMs)}. With $prep min to get ready"
            usualWakeMs != null -> usualWakeMs to "Nothing early tomorrow, so this uses your usual wake time of ${t(usualWakeMs)}. With"
            else -> return null
        }
        val bed = wake - (need + LATENCY_MIN) * 60_000L
        val text = if (reason.endsWith("With")) "$reason your sleep need of ${hm(need)} and $LATENCY_MIN min to fall asleep, be in bed by ${t(bed)}."
        else "$reason, your sleep need of ${hm(need)} and $LATENCY_MIN min to fall asleep, be in bed by ${t(bed)}."
        return Bedtime(bed, wake, need, text)
    }

    fun longestGap(spans: List<Pair<Long, Long>>, from: Long, to: Long): Pair<Long, Long>? {
        var cursor = from; var best: Pair<Long, Long>? = null
        spans.sortedBy { it.first }.forEach { (s, e) ->
            if (s > cursor && (best == null || s - cursor > best!!.second - best!!.first)) best = cursor to s
            cursor = maxOf(cursor, e)
        }
        if (to > cursor && (best == null || to - cursor > best!!.second - best!!.first)) best = cursor to to
        return best
    }

    private fun hm(m: Int) = if (m >= 60) "${m / 60} h ${"%02d".format(m % 60)} m" else "$m min"
}

/** Calendar features for Explore: minutes per category, event count, first start and last end per local day. */
object CalendarFeatures {
    private fun f(key: String, label: String, unit: String = "min", hib: Int = 0) = Feature("cal:$key", label, unit, FGroup.CALENDAR, Phase.DAY, higherIsBetter = hib)
    val meeting = f("meeting_min", "Meetings"); val focus = f("focus_min", "Focus blocks"); val travel = f("travel_min", "Travel")
    val social = f("social_min", "Social"); val sport = f("sport_min", "Sport (calendar)"); val count = f("events", "Events", unit = "")
    val first = f("first_event", "First event", unit = "clock"); val last = f("last_event", "Last event ends", unit = "clock")

    fun build(events: List<Classified>, fromDay: Long, toDay: Long, zone: ZoneId): List<Pair<Feature, Map<Long, Double>>> {
        val byDay = events.filter { !it.event.allDay }.groupBy { Instant.ofEpochMilli(it.event.startMs).atZone(zone).toLocalDate().toEpochDay() }
        val days = (fromDay..toDay)
        fun minutes(c: CalCategory) = days.associateWith { d -> byDay[d].orEmpty().filter { it.category == c }.sumOf { it.event.minutes }.toDouble() }
        fun clockOf(ms: Long, day: Long): Double { val z = Instant.ofEpochMilli(ms).atZone(zone); return (z.toLocalDate().toEpochDay() - day) * 1440.0 + z.hour * 60 + z.minute }
        return listOf(
            meeting to minutes(CalCategory.MEETING), focus to minutes(CalCategory.FOCUS), travel to minutes(CalCategory.TRAVEL),
            social to minutes(CalCategory.SOCIAL), sport to minutes(CalCategory.SPORT),
            count to days.associateWith { (byDay[it]?.size ?: 0).toDouble() },
            first to days.mapNotNull { d -> byDay[d]?.minOfOrNull { it.event.startMs }?.let { d to clockOf(it, d) } }.toMap(),
            last to days.mapNotNull { d -> byDay[d]?.maxOfOrNull { it.event.endMs }?.let { d to clockOf(it, d) } }.toMap(),
        ).filter { (_, m) -> m.values.any { it != 0.0 } }
    }
}

/**
 * Calendar impact v1 ("after the fact"): for past timed events, average heart rate during the event minus that
 * day's resting heart rate (excluding time inside recorded exercise), and the following night's sleep on days
 * with vs without the category. Always reports sample sizes; groups under 3 are not shown.
 */
object CalendarImpact {
    const val VERSION = 1
    const val MIN_N = 3

    data class Group(val label: String, val n: Int, val hrDelta: Double?, val nHr: Int)
    data class SleepEffect(val category: CalCategory, val withMin: Double, val withoutMin: Double, val nWith: Int, val nWithout: Int, val p: Double)
    data class Result(val byCategory: List<Group>, val byTime: List<Group>, val recurring: List<Group>, val sleep: List<SleepEffect>, val events: Int)

    fun compute(
        events: List<Classified>, hr: List<Pair<Long, Double>>, exercise: List<Pair<Long, Long>>,
        restingByDay: Map<Long, Double>, sleepByWakeDay: Map<Long, Double>, zone: ZoneId,
    ): Result {
        val sorted = hr.sortedBy { it.first }
        val times = sorted.map { it.first }.toLongArray()
        fun hrDuring(s: Long, e: Long): Double? {
            var i = java.util.Arrays.binarySearch(times, s).let { if (it < 0) -it - 1 else it }
            var sum = 0.0; var n = 0
            while (i < times.size && times[i] < e) {
                val t = times[i]
                if (exercise.none { (a, b) -> t in a until b }) { sum += sorted[i].second; n++ }
                i++
            }
            return if (n >= 5) sum / n else null
        }
        val timed = events.filter { !it.event.allDay && it.event.minutes in 10..360 }
        data class Row(val c: Classified, val day: Long, val delta: Double?)
        val rows = timed.map { c ->
            val day = Instant.ofEpochMilli(c.event.startMs).atZone(zone).toLocalDate().toEpochDay()
            val rest = restingByDay[day]
            Row(c, day, if (c.category == CalCategory.SPORT || rest == null) null else hrDuring(c.event.startMs, c.event.endMs)?.minus(rest))
        }
        fun group(label: String, rs: List<Row>) = Group(label, rs.size, rs.mapNotNull { it.delta }.takeIf { it.size >= MIN_N }?.let(Baseline::median), rs.count { it.delta != null })
        val byCat = rows.groupBy { it.c.category }.map { (c, rs) -> group(c.label, rs) }.filter { it.n >= MIN_N }.sortedByDescending { it.hrDelta ?: -99.0 }
        val byTime = rows.groupBy { r -> Instant.ofEpochMilli(r.c.event.startMs).atZone(zone).hour.let { h -> when { h < 12 -> "Morning (before 12)"; h < 17 -> "Afternoon (12–17)"; else -> "Evening (after 17)" } } }
            .map { (k, rs) -> group(k, rs) }.filter { it.n >= MIN_N }
        val recurring = rows.filter { it.c.event.recurring }.groupBy { it.c.event.eventId }
            .map { (_, rs) -> group(rs.first().c.event.title.trim(), rs) }.filter { it.nHr >= 4 && it.hrDelta != null }
            .sortedByDescending { abs(it.hrDelta!!) }.take(5)
        val catDays = rows.groupBy { it.c.category }.mapValues { (_, rs) -> rs.map { it.day }.toSet() }
        val allDays = sleepByWakeDay.keys.map { it - 1 }.toSet()
        val sleep = catDays.mapNotNull { (c, days) ->
            val with = days.mapNotNull { sleepByWakeDay[it + 1] }
            val without = (allDays - days).mapNotNull { sleepByWakeDay[it + 1] }
            if (with.size < MIN_N || without.size < MIN_N) null
            else SleepEffect(c, with.average(), without.average(), with.size, without.size, Stats.welchP(with, without))
        }.sortedBy { it.withMin - it.withoutMin }
        return Result(byCat, byTime, recurring, sleep, timed.size)
    }
}
