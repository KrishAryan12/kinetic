package dev.kinetic.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class CoachTest {
    private val b = BaselineStat(n = 30, median = 60.0, sigma = 2.0)

    @Test fun `signals flag only the unfavourable side past 1·5 sigma`() {
        val s = Coach.signals(listOf(
            Coach.Vital("rhr", "Resting HR", 64.0, b, better = -1),   // +2σ, worse
            Coach.Vital("rhr2", "Other", 56.0, b, better = -1),       // −2σ, better
            Coach.Vital("x", "Neutral", 70.0, b, better = 0),
            Coach.Vital("y", "Small", 62.0, b, better = -1),          // +1σ only
            Coach.Vital("z", "Missing", null, b, better = -1),
        ))
        assertEquals(listOf("rhr"), s.map { it.key })
    }

    @Test fun `unready baselines never flag`() {
        assertTrue(Coach.signals(listOf(Coach.Vital("rhr", "R", 90.0, b.copy(n = 5), better = -1))).isEmpty())
    }

    @Test fun `recovery sets the level and each strain steps it down`() {
        assertEquals(Coach.Level.GO, Coach.plan(80, emptyList(), 0, 1.0, 10.0).level)
        assertEquals(Coach.Level.STEADY, Coach.plan(50, emptyList(), null, null, null).level)
        assertEquals(Coach.Level.EASY, Coach.plan(20, emptyList(), null, null, null).level)
        assertEquals(Coach.Level.STEADY, Coach.plan(null, emptyList(), null, null, null).level)
        // Go, minus sleep debt, minus load spike = Easy.
        assertEquals(Coach.Level.EASY, Coach.plan(80, emptyList(), 240, 1.7, null).level)
        // Never below Recover.
        assertEquals(Coach.Level.REST, Coach.plan(10, emptyList(), 400, 2.0, null).level)
    }

    @Test fun `two body signals cap the day at Steady and say why`() {
        val sig = listOf(Coach.Signal("rhr", "Resting HR", 2.0, ""), Coach.Signal("hrv", "HRV", 2.0, ""))
        val p = Coach.plan(90, sig, 0, 1.0, null)
        assertEquals(Coach.Level.STEADY, p.level)
        assertTrue(p.reasons.any { "off your normal" in it })
    }

    @Test fun `progress and status`() {
        val p = Coach.plan(80, emptyList(), 0, 1.0, 30.0)
        assertEquals(30f / 75f, p.progress!!, 1e-6f)
        assertTrue(p.status.startsWith("30 of 45"))
        assertNull(Coach.plan(80, emptyList(), 0, 1.0, null).progress)
    }

    @Test fun `bedtime from usual wake time, need, debt and latency`() {
        val zone = ZoneId.of("Asia/Kolkata")
        val today = LocalDate.of(2026, 12, 2).toEpochDay()
        fun at(day: Long, h: Int, m: Int) = LocalDate.ofEpochDay(day).atStartOfDay(zone).plusHours(h.toLong()).plusMinutes(m.toLong()).toInstant().toEpochMilli()
        val wakes = listOf(at(today, 7, 0), at(today - 1, 7, 10), at(today - 2, 6, 50))
        val bed = Coach.bedtime(today, zone, needMin = 450, debtMin = 120, recentWakes = wakes)!!
        // Wake 07:00 tomorrow − (450 + 30 + 15) min = 22:45 tonight.
        assertEquals(at(today, 22, 45), bed.lightsOutMs)
        assertNull(Coach.bedtime(today, zone, null, 0, wakes))
        assertNull(Coach.bedtime(today, zone, 450, 0, wakes.take(2)))
    }
}
