package dev.kinetic.analytics

import dev.kinetic.model.HealthType
import dev.kinetic.model.SampleRecord
import dev.kinetic.model.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class CoverageAndRetentionTest {
    private val min = 60_000L
    private val hour = 60 * min

    @Test fun emptyIsMissingNotZero() {
        val c = CoverageCalc.compute(emptyList(), 0)
        assertEquals(0, c.count)
        assertNull(c.newestAgeMs)
        assertNull(c.medianStepMs)
    }

    @Test fun minuteStepsWithOneLongGap() {
        val pts = (0L until 60L).map { it * min } + (0L until 30L).map { 5 * hour + it * min }
        val c = CoverageCalc.compute(pts.shuffled(), nowMs = 6 * hour)
        assertEquals(min, c.medianStepMs)
        assertEquals(1, c.gaps.size)
        assertEquals(5 * hour - 59 * min, c.largestGapMs)
        assertEquals(6 * hour - (5 * hour + 29 * min), c.newestAgeMs)
    }

    @Test fun notWornIncludesLeadingAndTrailingGaps() {
        val hr = listOf(3 * hour, 3 * hour + min, 4 * hour)
        val gaps = CoverageCalc.notWornGaps(hr, 0, 10 * hour)
        assertEquals(listOf(Gap(0, 3 * hour), Gap(4 * hour, 10 * hour)), gaps)
    }

    @Test fun dayCoverageCountsDistinctDatesInWindow() {
        val today = LocalDate.of(2026, 11, 29)
        val dates = listOf(today, today, today.minusDays(1), today.minusDays(10))
        assertEquals(2.0 / 7, CoverageCalc.dayCoverage(dates, today, 7), 1e-9)
    }

    @Test fun compactKeepsSourcesSeparateAndAggregatesPerMinute() {
        val band = Source("FITBIT", "PASSIVELY_MEASURED", "FITNESS_BAND", null)
        val phone = Source("FITBIT", "PASSIVELY_MEASURED", "PHONE", "x")
        fun s(t: Long, v: Double, src: Source = band) = SampleRecord(HealthType.HEART_RATE, t, t, 19800, v, "beatsPerMinute", src)
        val aggs = Retention.compactToMinutes(listOf(s(0, 60.0), s(10_000, 70.0), s(59_999, 80.0), s(60_000, 90.0), s(5_000, 100.0, phone)))
        assertEquals(3, aggs.size)
        val first = aggs.first { it.minuteStartMs == 0L && it.source == band }
        assertEquals(3, first.count); assertEquals(60.0, first.min, 0.0); assertEquals(80.0, first.max, 0.0); assertEquals(70.0, first.mean, 1e-9)
    }

    @Test fun detailCutoffOnlyForCompactedTypes() {
        assertEquals(1_000L * 86_400_000L - 90L * 86_400_000L, Retention.detailCutoffMs(HealthType.HEART_RATE, 1_000L * 86_400_000L))
        assertNull(Retention.detailCutoffMs(HealthType.STEPS, 0))
    }
}
