package dev.kinetic.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DayMotionTest {
    private val h = 3_600_000L
    private val start = 1_700_000_000_000L
    private fun clock(t: Long) = "${(t - start) / h}:00"

    @Test fun binsZonesAndMoments() {
        // Resting ~60 all day, a run 7–8 am at ~165.
        val hr = (0 until 24 * 60).map { m -> start + m * 60_000L to (if (m in 420 until 480) 165.0 else 62.0) }
        val steps = (0 until 24).map { i -> when (i) { in 0..6 -> 0.0; 7 -> 7000.0; in 10..13 -> 50.0; else -> 400.0 } }
        val night = SleepNight(start - 2 * h, start + 6 * h + 30 * 60_000, 19800,
            listOf(StageSpan(start - 2 * h, start + 6 * h + 30 * 60_000, Stage.LIGHT)), 480, true)
        val run = RawSession("r:1", "exercise", "RUNNING", "Morning run", start + 7 * h, start + 8 * h, false)
        val lunch = RawSession("l:2", "nutrition-log", null, "Lunch", start + 13 * h, start + 13 * h + 15 * 60_000, true)
        val d = DayMotionBuilder.build(start, start + 24 * h, start + 23 * h, hr, steps, listOf(night), listOf(run, lunch), 60.0, 190.0, 8000, ::clock)

        assertEquals(288, d.hr.size)
        assertEquals(165.0, d.hr[7 * 12]!!, 0.01)
        assertEquals(4, d.zone[7 * 12]) // (165−60)/130 = 81 %
        assertEquals(0, d.zone[0])
        assertEquals(60, d.zoneMinutes[4])
        assertEquals(165.0, d.peakHr!!.second, 0.01)
        // Sleep clipped to the day.
        assertEquals(start, d.sleep.first().startMs)

        val kinds = d.moments.map { it.kind }
        assertEquals(listOf(MomentKind.WAKE, MomentKind.ACTIVITY, MomentKind.PEAK, MomentKind.BUSIEST, MomentKind.STILL, MomentKind.MEAL, MomentKind.GOAL), kinds)
        assertTrue(d.moments.first { it.kind == MomentKind.ACTIVITY }.detail!!.contains("avg 165 bpm"))
        assertEquals("Woke up", d.moments.first().title)
        assertEquals("Morning run", d.activityAt(start + 7 * h + 1))
    }

    @Test fun missingStaysMissing() {
        val d = DayMotionBuilder.build(start, start + 24 * h, start + 5 * h, emptyList(), List(24) { null }, emptyList(), emptyList(), null, null, 8000, ::clock)
        assertTrue(d.hr.all { it == null })
        assertTrue(d.zone.all { it == -1 })
        assertNull(d.totalSteps)
        assertNull(d.peakHr)
        assertTrue(d.moments.isEmpty())
    }
}
