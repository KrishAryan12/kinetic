package dev.kinetic.probe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class StatsTest {
    private val t0 = Instant.parse("2026-11-01T00:00:00Z")
    private fun at(sec: Long) = Span(t0.plusSeconds(sec), t0.plusSeconds(sec))

    @Test fun emptySeriesIsMissingNotZero() {
        val s = Stats.compute(emptyList(), t0)
        assertEquals(0, s.count)
        assertNull(s.medianStepSec)
        assertNull(s.newestAgeSec)
    }

    @Test fun regularFiveSecondSamplesWithOneGap() {
        val pts = (0L until 100L).map { at(it * 5) } + (0L until 10L).map { at(5000 + it * 5) }
        val s = Stats.compute(pts.shuffled(), now = t0.plusSeconds(6000))
        assertEquals(110, s.count)
        assertEquals(5.0, s.medianStepSec!!, 0.0)
        assertEquals(1, s.gapCount)
        assertEquals(5000L - 495L, s.largestGapSec)
        assertEquals(6000L - 5045L, s.newestAgeSec)
    }

    @Test fun shortStepsBelowMinGapAreNotGaps() {
        val pts = listOf(at(0), at(1), at(2), at(60))
        assertEquals(0, Stats.compute(pts, t0).gapCount)
    }

    @Test fun percentileNearestRank() {
        val v = listOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0, 9.0, 10.0)
        assertEquals(5.0, Stats.percentile(v, 0.5)!!, 0.0)
        assertEquals(1.0, Stats.percentile(v, 0.1)!!, 0.0)
        assertEquals(9.0, Stats.percentile(v, 0.9)!!, 0.0)
        assertNull(Stats.percentile(emptyList(), 0.5))
    }

    @Test fun withinWindowIsHalfOpen() {
        val pts = listOf(at(0), at(10), at(20))
        assertEquals(2, Stats.within(pts, Span(t0, t0.plusSeconds(20))).size)
    }

    @Test fun hrParserUint8NoRr() {
        val m = HrParser.parse(byteArrayOf(0x00, 72))!!
        assertEquals(72, m.bpm)
        assertNull(m.sensorContact)
        assertEquals(0, m.rrMs.size)
    }

    @Test fun hrParserUint16WithContactEnergyAndRr() {
        // flags: 16-bit HR | contact supported+detected | energy | RR
        val flags = 0x01 or 0x02 or 0x04 or 0x08 or 0x10
        val b = byteArrayOf(flags.toByte(), 0x2C, 0x01, 0x10, 0x00, 0x00, 0x04, 0x00, 0x02)
        val m = HrParser.parse(b)!!
        assertEquals(300, m.bpm)
        assertEquals(true, m.sensorContact)
        assertEquals(16, m.energyKj)
        assertEquals(listOf(1000.0, 500.0), m.rrMs)
    }

    @Test fun hrParserRejectsTruncated() {
        assertNull(HrParser.parse(byteArrayOf(0x01, 0x10)))
        assertNull(HrParser.parse(byteArrayOf()))
    }
}
