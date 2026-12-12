package dev.kinetic.analytics

import dev.kinetic.analytics.IntervalMerge.Span
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IntervalMergeTest {
    private val m = 60_000L
    private val t0 = 1_764_460_800_000L // 2025-11-30T00:00:00Z, minute aligned

    private fun minutes(source: String, from: Int, to: Int, each: Double) =
        (from until to).map { Span(t0 + it * m, t0 + (it + 1) * m, each, source) }

    @Test fun `phone and band counting the same walk count once`() {
        val band = minutes("band", 0, 60, 100.0)
        val phone = minutes("phone", 0, 60, 95.0)
        assertEquals(6000.0, IntervalMerge.total(band + phone, t0, t0 + 60 * m)!!, 1e-6)
    }

    @Test fun `minutes only one source saw still count`() {
        val band = minutes("band", 0, 30, 100.0)
        val phone = minutes("phone", 0, 60, 90.0) // band came off after 30 minutes
        assertEquals(30 * 100.0 + 30 * 90.0, IntervalMerge.total(band + phone, t0, t0 + 60 * m)!!, 1e-6)
    }

    @Test fun `a coarse re-report from the same source is a layer, not an addition`() {
        val fine = minutes("band", 0, 10, 100.0)
        val coarse = listOf(Span(t0, t0 + 10 * m, 1000.0, "band"))
        assertEquals(1000.0, IntervalMerge.total(fine + coarse, t0, t0 + 10 * m)!!, 1e-6)
    }

    @Test fun `long phone interval is spread over its minutes`() {
        val phone = listOf(Span(t0, t0 + 10 * m, 500.0, "phone"))
        val band = minutes("band", 0, 5, 80.0) // band higher for 5 of the 10 minutes
        assertEquals(5 * 80.0 + 5 * 50.0, IntervalMerge.total(phone + band, t0, t0 + 10 * m)!!, 1e-6)
    }

    @Test fun `range edges take a proportional share`() {
        val s = listOf(Span(t0, t0 + 10 * m, 1000.0, "band"))
        assertEquals(500.0, IntervalMerge.total(s, t0, t0 + 5 * m)!!, 1e-6)
    }

    @Test fun `no records is missing, not zero`() {
        assertNull(IntervalMerge.total(emptyList(), t0, t0 + m))
    }

    @Test fun `per day uses the record offset`() {
        val ist = 19_800 // +05:30
        val late = Span(t0 - 60 * m, t0 - 59 * m, 50.0, "band", ist) // 23:00Z = 04:30 IST next day
        val days = IntervalMerge.perDay(listOf(late) + minutes("band", 0, 1, 70.0).map { it.copy(offsetSec = ist) })
        assertEquals(1, days.size)
        assertEquals(120.0, days.values.single(), 1e-6)
    }

    @Test fun `contiguous records sharing a boundary minute are not dropped`() {
        val half = 30_000L
        val a = Span(t0 + half, t0 + m + half, 60.0, "band")
        val b = Span(t0 + m + half, t0 + 2 * m + half, 60.0, "band")
        assertEquals(120.0, IntervalMerge.total(listOf(a, b), t0, t0 + 3 * m)!!, 1e-6)
    }

    @Test fun `a better ranked source owns the minute even when a lower one read higher`() {
        val band = minutes("FITBIT|PASSIVELY_MEASURED||", 0, 10, 60.0)
        val phone = minutes("HEALTH_CONNECT|PASSIVELY_MEASURED|PHONE|com.android.healthconnect.phone", 0, 10, 90.0)
        assertEquals(600.0, IntervalMerge.total(band + phone, t0, t0 + 10 * m)!!, 1e-6)
    }

    @Test fun `a lower ranked source fills minutes the band has no record for`() {
        val band = minutes("FITBIT|PASSIVELY_MEASURED||", 0, 5, 60.0)
        val phone = minutes("HEALTH_CONNECT|PASSIVELY_MEASURED|PHONE|com.android.healthconnect.phone", 0, 10, 90.0)
        assertEquals(5 * 60.0 + 5 * 90.0, IntervalMerge.total(band + phone, t0, t0 + 10 * m)!!, 1e-6)
    }

    @Test fun `fit app ranks between the band and the phone`() {
        val fit = minutes("HEALTH_CONNECT|UNKNOWN||com.google.android.apps.fitness", 0, 10, 40.0)
        val phone = minutes("HEALTH_CONNECT|PASSIVELY_MEASURED|PHONE|com.android.healthconnect.phone", 0, 10, 90.0)
        assertEquals(400.0, IntervalMerge.total(fit + phone, t0, t0 + 10 * m)!!, 1e-6)
    }

    @Test fun `a zero from the band does not block the phone`() {
        val band = minutes("FITBIT|PASSIVELY_MEASURED||", 0, 10, 0.0)
        val phone = minutes("HEALTH_CONNECT|PASSIVELY_MEASURED|PHONE|com.android.healthconnect.phone", 0, 10, 20.0)
        assertEquals(200.0, IntervalMerge.total(band + phone, t0, t0 + 10 * m)!!, 1e-6)
    }
}
