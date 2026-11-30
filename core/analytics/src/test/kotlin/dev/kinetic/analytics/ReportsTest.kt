package dev.kinetic.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ReportsTest {
    @Test fun periods() {
        val wed = LocalDate.of(2026, 12, 2)
        assertEquals(LocalDate.of(2026, 11, 23) to LocalDate.of(2026, 11, 29), Reports.lastWeek(wed))
        assertEquals(LocalDate.of(2026, 11, 1) to LocalDate.of(2026, 11, 30), Reports.lastMonth(wed))
    }

    @Test fun weekVsPreviousWeek() {
        val from = LocalDate.of(2026, 11, 23); val days = (from.toEpochDay() - 14..from.toEpochDay() + 6).toList()
        val feats = DayMatrixBuilder.base.filter { it.key in setOf("hrv", "rhr", "steps") }
        val cols = mapOf(
            "hrv" to days.map { if (it >= from.toEpochDay()) 50.0 else 45.0 },
            "rhr" to days.map { if (it >= from.toEpochDay()) 60.0 else 62.0 },
            "steps" to days.map { if (it >= from.toEpochDay() + 5) 8000.0 else null }, // only 2 days this week
        )
        val m = DayMatrix(days, feats, cols)
        val r = ExploreResult(m, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), null, null, null, null, null, null, emptyList())
        val rep = Reports.build(r, from, from.plusDays(6), emptyList(), monthly = false)
        val hrv = rep.lines.first { it.key == "hrv" }
        assertEquals("+5 ms", hrv.change); assertEquals(1, hrv.tone); assertEquals(7, hrv.n)
        assertEquals(1, rep.lines.first { it.key == "rhr" }.tone) // lower resting HR = better
        assertNull(rep.lines.firstOrNull { it.key == "steps" }) // < 3 days → silent
        assertTrue(rep.highlights.any { it.startsWith("HRV 50 ms vs 45 ms") })
        assertEquals("Week of 23 Nov", rep.title)
    }
}
