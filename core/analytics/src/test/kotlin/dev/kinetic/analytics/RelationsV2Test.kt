package dev.kinetic.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RelationsV2Test {
    private val days = (0L until 90L).map { 20_000L + it }
    private val feats = DayMatrixBuilder.base.filter { it.key in setOf("steps", "exercise_min", "hrv", "deep_min", "rhr") }

    @Test fun `planted next-morning effect is found, replicated, with a range that excludes zero`() {
        val rnd = java.util.Random(11)
        val ex = days.map { if (rnd.nextDouble() < 0.4) 60.0 + rnd.nextInt(30) else 0.0 }
        val hrv = days.indices.map { i -> 50 - (if (i > 0) ex[i - 1] / 10 else 0.0) + rnd.nextGaussian() * 2 }
        val m = DayMatrix(days, feats, mapOf(
            "exercise_min" to ex, "hrv" to hrv,
            "steps" to days.map { 6000.0 + rnd.nextInt(4000) }, "deep_min" to days.map { 60 + rnd.nextGaussian() * 8 }, "rhr" to days.map { 58 + rnd.nextGaussian() * 2 },
        ))
        val f = Relations.findings(Relations.focused(m)).first()
        assertEquals("exercise_min", f.x.key); assertEquals("hrv", f.y.key); assertEquals(1, f.lag)
        assertEquals(true, f.replicated); assertTrue(f.directionSettled); assertTrue(f.ciHigh!! < 0)
        assertTrue(f.effectText().startsWith("−"))
    }

    @Test fun `two series that only drift together give no finding`() {
        val rnd = java.util.Random(5)
        // Steps creep up and resting HR creeps up over three months: a shared trend, not a day-to-day link.
        val m = DayMatrix(days, feats, mapOf(
            "steps" to days.indices.map { 5000.0 + it * 60 + rnd.nextGaussian() * 300 },
            "rhr" to days.indices.map { 55.0 + it * 0.08 + rnd.nextGaussian() * 0.6 },
            "hrv" to days.map { 50 + rnd.nextGaussian() * 4 }, "deep_min" to days.map { 60 + rnd.nextGaussian() * 8 },
            "exercise_min" to days.map { rnd.nextInt(40).toDouble() },
        ))
        // v1 sees a strong raw correlation; v2 detrends it away.
        assertTrue(Relations.all(m, adjust = false).any { it.x.key == "steps" && it.y.key == "rhr" && it.confidence == Confidence.SOLID })
        assertTrue(Relations.findings(Relations.focused(m)).none { it.x.key == "steps" && it.y.key == "rhr" })
    }

    @Test fun `bootstrap is deterministic`() {
        val x = (0 until 30).map { it.toDouble() }; val y = x.map { it * 2 }
        assertEquals(Relations.bootstrap(false, x, y, 42), Relations.bootstrap(false, x, y, 42))
    }

    @Test fun `detrend removes a straight line`() {
        val v = (0 until 40).map { 3.0 * it }
        val d = Relations.detrend(v).drop(10).dropLast(10).filterNotNull()
        assertTrue(d.all { kotlin.math.abs(it) < 1e-9 })
    }
}
