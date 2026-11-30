package dev.kinetic.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class CalendarTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.of(2026, 12, 1)
    private fun ms(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun ev(title: String, h: Int, m: Int = 0, min: Int = 60, d: LocalDate = day, attendees: Int = 0, allDay: Boolean = false, id: Long = title.hashCode().toLong(), rec: Boolean = false) =
        CalEvent("$id:${ms(d, h, m)}", id, 1, title, ms(d, h, m), ms(d, h, m) + min * 60_000L, allDay, attendees = attendees, recurring = rec)

    @Test fun rulesCorrectionsAndAttendees() {
        val c = CalendarClassifier
        assertEquals(CalCategory.SPORT, c.classify(ev("Badminton w/ Rahul", 19), emptyMap()).category)
        assertEquals(CalCategory.TRAVEL, c.classify(ev("Flight 6E 2131 BOM", 6), emptyMap()).category)
        assertEquals(CalCategory.MEETING, c.classify(ev("Weekly sync", 10), emptyMap()).category)
        assertEquals(CalCategory.FOCUS, c.classify(ev("Deep work", 14), emptyMap()).category)
        assertEquals(CalCategory.SOCIAL, c.classify(ev("Dinner at Toit", 20), emptyMap()).category)
        assertEquals(CalCategory.MEETING, c.classify(ev("Project X", 11, attendees = 3), emptyMap()).category)
        assertEquals(CalCategory.OTHER, c.classify(ev("Dentist", 11), emptyMap()).category)
        // "running late" contains run as a word, but "brunch" must not match "run" inside a word.
        assertEquals(CalCategory.SOCIAL, c.classify(ev("Brunch", 11), emptyMap()).category)
        // Correction wins and is keyed by normalised title.
        val corr = mapOf(c.key("Badminton w/ Rahul") to CalCategory.SOCIAL)
        val r = c.classify(ev("badminton W/ rahul!", 19), corr)
        assertEquals(CalCategory.SOCIAL, r.category); assertEquals(ClassSource.CORRECTION, r.source)
    }

    @Test fun briefLinksSportToRecovery() {
        val now = ms(day, 8)
        val today = listOf(ev("Badminton", 19), ev("Standup", 10, min = 15)).map { CalendarClassifier.classify(it, emptyMap()) }
        val low = MorningBrief.build(28, today, emptyList(), now, day.plusDays(1), 480, 420, zone)
        assertEquals("Badminton at 19:00, recovery is low (28): consider a lighter session.", low.lines.first())
        val high = MorningBrief.build(80, today, emptyList(), now, day.plusDays(1), 480, 420, zone)
        assertTrue(high.lines.first().contains("recovery is high (80)"))
        val empty = MorningBrief.build(50, emptyList(), emptyList(), now, day.plusDays(1), 480, 420, zone)
        assertEquals(listOf("Nothing on your calendar today."), empty.lines)
    }

    @Test fun bedtimeFromFirstEventOrUsualWake() {
        val tomorrow = day.plusDays(1)
        val first = CalendarClassifier.classify(ev("Standup", 8, 30, d = tomorrow), emptyMap())
        // 08:30 − 60 prep = 07:30 wake; − (450 need + 15) = 23:45
        val b = MorningBrief.bedtime(first, tomorrow, 450, 480, zone)!!
        assertEquals(ms(tomorrow, 7, 30), b.wakeMs); assertEquals(ms(day, 23, 45), b.bedMs)
        // Event later than usual wake → usual wake (07:00) used.
        val late = CalendarClassifier.classify(ev("Review", 11, d = tomorrow), emptyMap())
        val u = MorningBrief.bedtime(late, tomorrow, 450, 420, zone)!!
        assertEquals(ms(tomorrow, 7), u.wakeMs); assertTrue(u.reason.startsWith("Nothing early tomorrow"))
        // Travel gets 90 min prep.
        val fl = CalendarClassifier.classify(ev("Flight to BLR", 6, d = tomorrow), emptyMap())
        assertEquals(ms(tomorrow, 4, 30), MorningBrief.bedtime(fl, tomorrow, 450, 420, zone)!!.wakeMs)
        assertNull(MorningBrief.bedtime(first, tomorrow, null, 420, zone))
    }

    @Test fun longestGap() {
        val g = MorningBrief.longestGap(listOf(10L to 20L, 15L to 30L, 50L to 60L), 0, 70)!!
        assertEquals(30L to 50L, g)
    }

    @Test fun featuresAndImpact() {
        val days = (0L until 21L).map { day.plusDays(it) }
        val events = days.flatMap { d ->
            listOf(ev("Standup", 10, min = 30, d = d, id = 1, rec = true)) + if (d.dayOfWeek.value <= 5) listOf(ev("Review", 15, d = d, attendees = 4, id = 2)) else listOf(ev("Dinner party", 20, min = 120, d = d, id = 3))
        }.map { CalendarClassifier.classify(it, emptyMap()) }
        val feats = CalendarFeatures.build(events, days.first().toEpochDay(), days.last().toEpochDay(), zone).toMap()
        val meet = feats[CalendarFeatures.meeting]!!
        assertEquals(90.0, meet[day.toEpochDay()]!!, 1e-9) // Tue: standup 30 + review 60
        assertEquals(600.0, feats[CalendarFeatures.first]!![day.toEpochDay()]!!, 1e-9)

        // HR: 60 bpm baseline, +15 during meetings; resting 55 every day. Sleep shorter after dinner parties.
        val hr = days.flatMap { d -> (0 until 24 * 60 step 2).map { m -> ms(d, 0) + m * 60_000L } }.map { t ->
            val inMeet = events.any { it.category == CalCategory.MEETING && t in it.event.startMs until it.event.endMs }
            t to if (inMeet) 75.0 else 60.0
        }
        val rest = days.associate { it.toEpochDay() to 55.0 }
        val sleep = days.associate { d -> d.plusDays(1).toEpochDay() to if (d.dayOfWeek.value >= 6) 380.0 else 450.0 }
        val r = CalendarImpact.compute(events, hr, emptyList(), rest, sleep, zone)
        val m = r.byCategory.first { it.label == "Meeting" }
        assertEquals(20.0, m.hrDelta!!, 1e-9); assertTrue(m.nHr >= 3)
        val social = r.sleep.first { it.category == CalCategory.SOCIAL }
        assertEquals(380.0, social.withMin, 1e-9); assertTrue(social.withoutMin > 440); assertTrue(social.nWith >= 3)
        assertNotNull(r.recurring.firstOrNull { it.label == "Standup" })
    }
}
