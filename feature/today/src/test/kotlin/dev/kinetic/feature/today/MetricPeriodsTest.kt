package dev.kinetic.feature.today

import dev.kinetic.analytics.DayValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class MetricPeriodsTest {
    private val today = LocalDate.of(2026, 12, 3) // a Thursday

    @Test fun windows() {
        Periods.window(Period.WEEK, 0, today).let { assertEquals(LocalDate.of(2026, 11, 30), it.from); assertEquals(LocalDate.of(2026, 12, 6), it.to); assertEquals("This week", it.title) }
        assertEquals(LocalDate.of(2026, 11, 23), Periods.window(Period.WEEK, 1, today).from)
        Periods.window(Period.MONTH, 1, today).let { assertEquals(LocalDate.of(2026, 11, 1), it.from); assertEquals(30, it.days); assertEquals("November", it.title) }
        Periods.window(Period.MONTH, 12, today).let { assertEquals("December 2025", it.title) }
        Periods.window(Period.HALF, 0, today).let { assertEquals(182, it.days); assertEquals(LocalDate.of(2026, 12, 6), it.to) }
        Periods.window(Period.YEAR, 1, today).let { assertEquals(365, it.days); assertEquals("2025", it.title) }
        assertEquals("Yesterday", Periods.window(Period.DAY, 1, today).title)
    }

    @Test fun bucketsAndSummary() {
        val w = Periods.window(Period.YEAR, 0, today)
        val days = listOf(DayValue(LocalDate.of(2026, 1, 1).toEpochDay(), 10.0), DayValue(LocalDate.of(2026, 1, 2).toEpochDay(), 20.0), DayValue(LocalDate.of(2026, 3, 5).toEpochDay(), 7.0))
        val b = Periods.buckets(Period.YEAR, w, days)
        assertEquals(12, b.size)
        assertEquals(15.0, b[0].value!!, 1e-9)
        assertNull("missing stays missing", b[1].value)
        assertEquals(7.0, b[2].value!!, 1e-9)
        val s = Periods.summary(days)
        assertEquals(3, s.n); assertEquals(37.0, s.total!!, 1e-9); assertEquals(7.0, s.min!!.value!!, 1e-9); assertEquals(20.0, s.max!!.value!!, 1e-9)
        assertEquals(26, Periods.buckets(Period.HALF, Periods.window(Period.HALF, 0, today), days).size)
        assertNull(Periods.summary(emptyList()).avg)
    }
}
