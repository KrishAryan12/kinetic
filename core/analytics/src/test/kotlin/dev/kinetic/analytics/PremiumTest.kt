package dev.kinetic.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class PremiumTest {
    private val thu = LocalDate.of(2026, 12, 3) // a Thursday
    private val zone = ZoneId.of("Asia/Kolkata")

    @Test fun weeklyGoalsCountFromMonday() {
        val mon = thu.minusDays(3).toEpochDay()
        val zm = (mon - 2..thu.toEpochDay()).map { DayValue(it, 40.0) } // two days of last week must not count
        val steps = (mon..thu.toEpochDay()).map { DayValue(it, 10_000.0) }
        val sleep = (mon..thu.toEpochDay()).map { DayValue(it, if (it % 2 == 0L) 450.0 else 380.0) }
        val w = Goals.week(thu, 0.5, zm, steps, sleep, emptyList(), 10_000, 420, List(24) { if (it in 9..12) 400.0 else 0.0 })
        val g = w.goals.associateBy { it.key }
        assertEquals(160.0, g["zone"]!!.value, 0.1)
        assertEquals(106, g["zone"]!!.pct)
        assertEquals(4.0, g["exdays"]!!.value, 0.1) // 40 zone min each day counts
        assertEquals(40_000.0, g["steps"]!!.value, 0.1)
        assertEquals(4.0, g["hours"]!!.value, 0.1)
        assertTrue(w.weekPct in 1..100)
        assertEquals(3.5 / 7, w.paceFraction, 1e-9)
    }

    @Test fun planMovesWorkWhenRecoveryIsLowAndCarriesMissedMinutes() {
        val mon = Goals.weekStart(thu)
        // Mon–Wed did nothing: what's left lands on Thu..Sun.
        val p = FitnessPlans.week(thu, listOf(170.0, 160.0), emptyMap(), listOf("Badminton" to Category.RACKET, "Cycle" to Category.RIDE), Coach.Level.EASY)
        assertEquals(180, p.targetZoneMin) // up 10 % on 165
        assertEquals(PlanStatus.MISSED, p.days[1].status)
        assertEquals(DayKind.EASY, p.days[3].kind) // Thursday capped
        assertNotNull(p.note)
        val ahead = p.days.filter { it.date >= thu }.sumOf { it.zoneMin }
        assertEquals(180.0, ahead.toDouble(), 3.0)
        assertTrue(p.days.any { it.activity == "Badminton" })
        assertEquals(mon, p.weekStart)
    }

    @Test fun heartAlertsIgnoreExerciseAndShortSpikes() {
        val t0 = 1_000_000_000L
        val hr = (0 until 60).map { t0 + it * 60_000L to (if (it in 5..20) 125.0 else if (it in 30..33) 130.0 else 70.0) } +
            (60 until 90).map { t0 + it * 60_000L to 150.0 }
        val alerts = HeartAlerts.find(hr, listOf(t0 + 60 * 60_000L..t0 + 90 * 60_000L), { 0.0 }, 120, 40)
        assertEquals(1, alerts.size)
        assertTrue(alerts[0].high)
        assertEquals(15 * 60_000L, alerts[0].ms)
    }

    @Test fun sleepProfileNeedsTwoWeeksAndFindsChronotype() {
        fun night(day: Int, bedH: Int, wakeH: Int): SleepNight {
            val d = LocalDate.of(2026, 11, 1).plusDays(day.toLong())
            val s = (if (bedH < 12) d.plusDays(1) else d).atTime(bedH, 0).atZone(zone).toInstant().toEpochMilli()
            val e = d.plusDays(1).atTime(wakeH, 0).atZone(zone).toInstant().toEpochMilli()
            val stages = listOf(StageSpan(s, s + 3_600_000, Stage.DEEP), StageSpan(s + 3_600_000, e - 3_600_000, Stage.LIGHT), StageSpan(e - 3_600_000, e, Stage.REM))
            return SleepNight(s, e, 19800, stages, null, true)
        }
        assertNull(SleepProfiles.build((0 until 10).map { night(it, 23, 7) }, emptyList(), zone, 0, emptyList()))
        val p = SleepProfiles.build((0 until 28).map { night(it, 23, 7) }, emptyList(), zone, 2, emptyList())!!
        assertEquals(Chronotype.MIDDLE, p.chronotype) // midpoint 03:00
        val late = SleepProfiles.build((0 until 28).map { night(it, 2, 10) }, emptyList(), zone, 0, emptyList())!!
        assertEquals(Chronotype.LATE, late.chronotype)
        assertTrue(p.measures.any { it.key == "deep" })
    }
}
