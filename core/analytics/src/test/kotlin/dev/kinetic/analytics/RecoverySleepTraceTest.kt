package dev.kinetic.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoverySleepTraceTest {
    private fun series(vararg v: Double?) = v.mapIndexed { i, x -> DayValue(i.toLong(), x) }

    @Test fun baselineIsRobustToOutliersAndExcludesToday() {
        val s = series(*Array(20) { 50.0 + it % 3 }, 500.0) // day 20 is a huge outlier
        val b = Baseline.of(s, 20)!!
        assertEquals(20, b.n)
        assertEquals(51.0, b.median, 1e-9)
        val withOutlier = Baseline.of(s + DayValue(21, 51.0), 21)!!
        assertEquals(51.0, withOutlier.median, 1e-9) // median unmoved by 500
    }

    @Test fun missingDaysAreSkippedNotZero() {
        val s = series(*Array(20) { if (it % 2 == 0) null else 60.0 })
        assertEquals(10, Baseline.of(s, 20)!!.n)
        assertEquals(60.0, Baseline.of(s, 20)!!.median, 1e-9)
    }

    @Test fun normalCdfMatchesKnownValues() {
        assertEquals(0.5, Recovery.normalCdf(0.0), 1e-7)
        assertEquals(0.8413447, Recovery.normalCdf(1.0), 1e-6)
        assertEquals(0.0227501, Recovery.normalCdf(-2.0), 1e-6)
    }

    @Test fun recoveryAtBaselineIs50AndDirectionMatters() {
        val b = BaselineStat(30, 60.0, 4.0)
        val at = Recovery.compute(listOf(RecoveryInput("rhr", "RHR", 60.0, b, -1, 1.0), RecoveryInput("hrv", "HRV", 60.0, b, +1, 1.0))) as RecoveryResult.Score
        assertEquals(50, at.value)
        assertTrue(at.lowConfidence)
        val highRhr = Recovery.compute(listOf(RecoveryInput("rhr", "RHR", 68.0, b, -1, 1.0), RecoveryInput("hrv", "HRV", 60.0, b, +1, 1.0))) as RecoveryResult.Score
        assertTrue(highRhr.value < 50)
    }

    @Test fun recoveryNeedsTwoReadyBaselines() {
        val young = BaselineStat(5, 60.0, 4.0)
        val r = Recovery.compute(listOf(RecoveryInput("rhr", "RHR", 60.0, young, -1, 1.0), RecoveryInput("hrv", "HRV", null, null, 1, 1.0)))
        assertTrue(r is RecoveryResult.Building)
        assertEquals(5, (r as RecoveryResult.Building).progress["rhr"])
    }

    @Test fun recoveryClampsExtremeInputs() {
        val b = BaselineStat(30, 60.0, 1.0)
        val r = Recovery.compute(listOf(RecoveryInput("a", "A", 1000.0, b, 1, 1.0), RecoveryInput("b", "B", 60.0, b, 1, 1.0))) as RecoveryResult.Score
        assertEquals(3.0, r.parts.first().signedZ, 0.0)
        assertTrue(r.value in 1..99)
    }

    @Test fun sleepPrefersApiSummaryAndCountsStages() {
        val m = 60_000L
        val stages = listOf(StageSpan(0, 30 * m, Stage.LIGHT), StageSpan(30 * m, 35 * m, Stage.AWAKE), StageSpan(35 * m, 95 * m, Stage.DEEP))
        val n = SleepNight(0, 95 * m, 19800, stages, apiMinutesAsleep = 88, mainSleep = true)
        val s = SleepCalc.stats(n)
        assertEquals(88, s.asleepMin)
        assertEquals("Google sleep summary", s.source)
        assertEquals(60, s.byStage[Stage.DEEP])
        assertEquals(1, s.awakenings)
        assertEquals(90, SleepCalc.stats(n.copy(apiMinutesAsleep = null)).asleepMin)
    }

    @Test fun sleepNeedFloorsAtSevenHoursAndNeedsBaseline() {
        assertNull(SleepCalc.needMin(series(*Array(5) { 400.0 }), 5))
        assertEquals(420, SleepCalc.needMin(series(*Array(20) { 380.0 }), 20))
        assertEquals(480, SleepCalc.needMin(series(*Array(20) { 480.0 }), 20))
        assertEquals(60 + 30, SleepCalc.debtMin(series(420.0, 360.0, null, 390.0, 500.0), 4, 420, 7))
    }

    @Test fun traceClipsToDayAndLanes() {
        val h = 3_600_000L
        val t = DayTrace.build(listOf(
            RawSession("s", "sleep", "STAGES", null, -2 * h, 6 * h, false),
            RawSession("r", "exercise", "MOTORCYCLE", null, 9 * h, 9 * h + 1_800_000, false),
            RawSession("b", "exercise", "BADMINTON", "Badminton", 19 * h, 20 * h, true),
            RawSession("x", "exercise", "WALKING", null, 30 * h, 31 * h, false),
        ), 0, 24 * h)
        assertEquals(listOf("Sleep", "Motorcycle", "Badminton"), t.map { it.label })
        assertEquals(0L, t[0].startMs)
        assertEquals(Lane.RIDE, t[1].lane)
        assertTrue(t[1].auto)
        assertTrue(!t[2].auto)
    }
}
