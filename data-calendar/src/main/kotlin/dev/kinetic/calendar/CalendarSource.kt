package dev.kinetic.calendar

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import dev.kinetic.analytics.CalEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

data class CalInfo(val id: Long, val name: String, val account: String, val color: Int, val visible: Boolean)

/** Read-only calendar access. Nothing here can create, edit or delete an event. */
interface CalendarSource {
    fun hasPermission(): Boolean
    fun calendars(): Flow<List<CalInfo>>
    fun events(fromMs: Long, toMs: Long, calendarIds: Set<Long>?): Flow<List<CalEvent>>
}

/**
 * CalendarContract reader (docs read 2026-11-30): Instances.query(begin, end) for occurrences, Attendees by
 * EVENT_ID for the attendee count, canceled instances and events you declined are skipped. Queries run on IO and
 * re-run when the provider notifies a change.
 */
class ProviderCalendarSource(private val context: Context) : CalendarSource {
    private val cr get() = context.contentResolver

    override fun hasPermission() = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private fun changes(): Flow<Unit> = callbackFlow {
        trySend(Unit)
        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) { override fun onChange(selfChange: Boolean) { trySend(Unit) } }
        runCatching { cr.registerContentObserver(CalendarContract.CONTENT_URI, true, obs) }
        awaitClose { cr.unregisterContentObserver(obs) }
    }.conflate()

    override fun calendars(): Flow<List<CalInfo>> = if (!hasPermission()) flowOf(emptyList()) else changes().map {
        val out = mutableListOf<CalInfo>()
        runCatching {
            cr.query(CalendarContract.Calendars.CONTENT_URI, arrayOf(
                CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.ACCOUNT_NAME,
                CalendarContract.Calendars.CALENDAR_COLOR, CalendarContract.Calendars.VISIBLE,
            ), null, null, null)?.use { c ->
                while (c.moveToNext()) out += CalInfo(c.getLong(0), c.getString(1) ?: "Calendar", c.getString(2) ?: "", c.getInt(3), c.getInt(4) == 1)
            }
        }
        out.sortedWith(compareBy({ it.account }, { it.name }))
    }.flowOn(Dispatchers.IO)

    override fun events(fromMs: Long, toMs: Long, calendarIds: Set<Long>?): Flow<List<CalEvent>> =
        if (!hasPermission() || calendarIds?.isEmpty() == true) flowOf(emptyList()) else changes().map { query(fromMs, toMs, calendarIds) }.flowOn(Dispatchers.IO)

    private fun query(fromMs: Long, toMs: Long, ids: Set<Long>?): List<CalEvent> {
        val proj = arrayOf(
            CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
            CalendarContract.Instances.TITLE, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.RRULE, CalendarContract.Instances.AVAILABILITY,
            CalendarContract.Instances.STATUS, CalendarContract.Instances.SELF_ATTENDEE_STATUS,
        )
        val rows = mutableListOf<CalEvent>()
        runCatching {
            CalendarContract.Instances.query(cr, proj, fromMs, toMs)?.use { c ->
                while (c.moveToNext()) {
                    val cal = c.getLong(5)
                    if (ids != null && cal !in ids) continue
                    if (!c.isNull(9) && c.getInt(9) == CalendarContract.Events.STATUS_CANCELED) continue
                    if (!c.isNull(10) && c.getInt(10) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                    val eventId = c.getLong(0); val begin = c.getLong(1); val end = c.getLong(2)
                    rows += CalEvent(
                        "$eventId:$begin", eventId, cal, c.getString(3)?.takeIf { it.isNotBlank() } ?: "(no title)",
                        begin, maxOf(end, begin), c.getInt(4) == 1, c.getString(6)?.takeIf { it.isNotBlank() }, 0,
                        !c.getString(7).isNullOrBlank(), c.isNull(8) || c.getInt(8) != CalendarContract.Events.AVAILABILITY_FREE,
                    )
                }
            }
        }
        if (rows.isEmpty()) return rows
        val counts = attendeeCounts(rows.map { it.eventId }.distinct())
        return rows.map { it.copy(attendees = counts[it.eventId] ?: 0) }.sortedBy { it.startMs }
    }

    private fun attendeeCounts(eventIds: List<Long>): Map<Long, Int> {
        val out = HashMap<Long, Int>()
        eventIds.chunked(200).forEach { chunk ->
            runCatching {
                cr.query(CalendarContract.Attendees.CONTENT_URI, arrayOf(CalendarContract.Attendees.EVENT_ID, CalendarContract.Attendees.ATTENDEE_STATUS),
                    "${CalendarContract.Attendees.EVENT_ID} IN (${chunk.joinToString { "?" }})", chunk.map { it.toString() }.toTypedArray(), null)?.use { c ->
                    while (c.moveToNext()) if (c.isNull(1) || c.getInt(1) != CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) out.merge(c.getLong(0), 1, Int::plus)
                }
            }
        }
        return out
    }
}

/** Deterministic sample calendar for fake mode, consistent with the fake band data (badminton Mon/Wed/Fri 19:15). */
class FakeCalendarSource(private val zone: ZoneId = ZoneId.systemDefault()) : CalendarSource {
    override fun hasPermission() = true
    override fun calendars() = flowOf(listOf(CalInfo(1, "Work", "sample@kinetic", 0xFF4F8BFF.toInt(), true), CalInfo(2, "Personal", "sample@kinetic", 0xFF44C38A.toInt(), true)))

    override fun events(fromMs: Long, toMs: Long, calendarIds: Set<Long>?): Flow<List<CalEvent>> = flowOf(run {
        val from = java.time.Instant.ofEpochMilli(fromMs).atZone(zone).toLocalDate()
        val to = java.time.Instant.ofEpochMilli(toMs).atZone(zone).toLocalDate()
        generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.flatMap { day(it).asSequence() }
            .filter { it.endMs > fromMs && it.startMs < toMs && (calendarIds == null || it.calendarId in calendarIds) }.toList()
    })

    private fun day(d: LocalDate): List<CalEvent> {
        val r = java.util.Random(d.toEpochDay() * 31)
        fun e(id: Long, cal: Long, title: String, h: Int, m: Int, min: Int, att: Int = 0, rec: Boolean = false): CalEvent {
            val s = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
            return CalEvent("$id:$s", id, cal, title, s, s + min * 60_000L, false, null, att, rec)
        }
        val out = mutableListOf<CalEvent>()
        val wd = d.dayOfWeek
        if (wd.value <= 5) {
            out += e(1, 1, "Standup", 10, 0, 15, 6, true)
            if (r.nextInt(3) > 0) out += e(2, 1, "Deep work", 10, 30, 120)
            if (r.nextBoolean()) out += e(3, 1, "Design review", 14, 0, 60 + 30 * r.nextInt(3), 5)
            if (wd == DayOfWeek.TUESDAY || wd == DayOfWeek.THURSDAY) out += e(4, 1, "1:1 with manager", 16, 30, 30, 2, true)
            if (r.nextInt(4) == 0) out += e(5, 1, "Customer call", 17, 0, 60, 4)
        }
        if (wd in setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)) out += e(6, 2, "Badminton", 19, 15, 60, 0, true)
        if (wd == DayOfWeek.SATURDAY && r.nextBoolean()) out += e(7, 2, "Dinner with friends", 20, 30, 150)
        if (r.nextInt(25) == 0) out += e(8, 2, "Flight to BLR", 6, 40, 110)
        return out.map { it.copy(id = "${it.eventId}:${it.startMs}") }
    }
}
