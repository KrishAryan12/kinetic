package dev.kinetic.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class TimeUtilTest {
    private val ist = 19800

    @Test fun parsesOffsets() {
        assertEquals(19800, TimeUtil.parseOffsetSec("19800s"))
        assertEquals(-3, TimeUtil.parseOffsetSec("-3.5s"))
        assertNull(TimeUtil.parseOffsetSec("19800"))
        assertNull(TimeUtil.parseOffsetSec(null))
    }

    @Test fun parsesDurations() {
        assertEquals(1_831_000L, TimeUtil.parseDurationMs("1831s"))
        assertEquals(1_500L, TimeUtil.parseDurationMs("1.5s"))
        assertNull(TimeUtil.parseDurationMs("abc"))
    }

    @Test fun localDateUsesRecordOffsetNotDeviceZone() {
        // 2026-11-28T20:00Z is 29 Nov 01:30 in IST but still 28 Nov in London.
        val ms = Instant.parse("2026-11-28T20:00:00Z").toEpochMilli()
        assertEquals(LocalDate.of(2026, 11, 29), TimeUtil.localDate(ms, ist))
        assertEquals(LocalDate.of(2026, 11, 28), TimeUtil.localDate(ms, 0))
    }

    @Test fun sleepBelongsToWakeDateAcrossMidnight() {
        val start = Instant.parse("2026-11-28T17:30:00Z").toEpochMilli() // 23:00 IST on the 28th
        val end = Instant.parse("2026-11-29T01:30:00Z").toEpochMilli()   // 07:00 IST on the 29th
        val s = SessionRecord(HealthType.SLEEP, "n", start, end, ist, ist, "STAGES", null, Source.UNKNOWN, null, "{}")
        assertEquals(LocalDate.of(2026, 11, 29), s.localDate)
        val e = s.copy(type = HealthType.EXERCISE)
        assertEquals(LocalDate.of(2026, 11, 28), e.localDate)
    }

    @Test fun travelChangesLocalDateWithOffset() {
        // Same instant, flight from IST to UTC-5: the day boundary follows each record's own offset.
        val ms = Instant.parse("2026-12-01T03:00:00Z").toEpochMilli()
        assertEquals(LocalDate.of(2026, 12, 1), TimeUtil.localDate(ms, ist))
        assertEquals(LocalDate.of(2026, 11, 30), TimeUtil.localDate(ms, -5 * 3600))
    }

    @Test fun sourceKeyRoundTrips() {
        val s = Source("FITBIT", "MANUAL", "PHONE", null)
        assertEquals(s, Source.parse(s.key))
        assertEquals(true, s.isManual)
    }

    @Test fun filterPrefixIsSnakeCase() {
        assertEquals("heart_rate", HealthType.HEART_RATE.filterPrefix)
        assertEquals("daily_sleep_temperature_derivations", HealthType.DAILY_SLEEP_TEMP.filterPrefix)
    }
}
