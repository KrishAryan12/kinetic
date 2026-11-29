package dev.kinetic.feature.today

import dev.kinetic.analytics.DayValue
import dev.kinetic.analytics.RecoveryResult
import dev.kinetic.analytics.SleepStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TodayModelTest {
    private fun flat(v: Double, n: Int = 40, today: Double? = v) = (0 until n).map { DayValue(it.toLong(), if (it == n - 1) today else v + (it % 3 - 1)) }

    @Test fun recoveryAppearsOnlyWithEnoughBaseline() {
        val young = TodayModel.build(4, mapOf("rhr" to flat(60.0, 5), "hrv" to flat(45.0, 5)), null, emptyList())
        assertTrue(young.recovery is RecoveryResult.Building)
        val ready = TodayModel.build(39, mapOf("rhr" to flat(60.0), "hrv" to flat(45.0), "sleep" to flat(450.0)), null, emptyList())
        assertTrue(ready.recovery is RecoveryResult.Score)
    }

    @Test fun missingTodayStaysNullAndDeltaNull() {
        val f = TodayModel.build(39, mapOf("rhr" to flat(60.0, today = null)), null, emptyList())
        val rhr = f.tiles.first { it.def.key == "rhr" }
        assertNull(rhr.today); assertNull(rhr.delta)
    }

    @Test fun hrvDeltaIsInMillisecondsDespiteLogBaseline() {
        val f = TodayModel.build(39, mapOf("hrv" to flat(45.0, today = 40.0)), null, emptyList())
        assertEquals(-5.0, f.tiles.first { it.def.key == "hrv" }.delta!!, 0.01)
    }

    @Test fun worseRestingHrLowersScore() {
        val base = mapOf("hrv" to flat(45.0), "sleep" to flat(450.0))
        val ok = TodayModel.build(39, base + ("rhr" to flat(60.0)), null, emptyList()).recovery as RecoveryResult.Score
        val bad = TodayModel.build(39, base + ("rhr" to flat(60.0, today = 70.0)), null, emptyList()).recovery as RecoveryResult.Score
        assertTrue(bad.value < ok.value)
    }

    @Test fun briefUsesOnlyInputNumbers() {
        val sleep = SleepStats(400, 420, 0.95, emptyMap(), 1, "Google sleep summary")
        val lines = TodayModel.brief(RecoveryResult.Score(41, emptyList(), emptyList(), false), sleep, 450)
        assertEquals(listOf("Recovery 41: around your baseline.", "Slept 6 h 40 m, 50 m under your need of 7 h 30 m."), lines)
    }
}
