package dev.kinetic.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ExperimentsTest {
    private val e = Experiment("x", "No caffeine after 14:00", "No coffee after 2 pm", "deep_min", true, 1000, 14, 14, 1)

    @Test fun phases() {
        assertNull(e.phaseOn(999)); assertEquals(ExpPhase.BASELINE, e.phaseOn(1000)); assertEquals(ExpPhase.INTERVENTION, e.phaseOn(1014))
        assertEquals(ExpPhase.DONE, e.phaseOn(1028)); assertEquals(1027L, e.endDay)
    }

    @Test fun clearImprovementWithCi() {
        // Outcome is recorded the morning after (lag 1). Baseline ~60, intervention ~75.
        val out = (1000L..1029L).associateWith { d -> (if (d - 1 >= 1014) 75.0 else 60.0) + (d % 3) }
        val done = (1014L..1027L).associateWith { true }
        val r = Experiments.evaluate(e, out, done, today = 1030)
        assertEquals(ExpVerdict.BETTER, r.verdict)
        assertEquals(15.0, r.diff!!, 0.5); assertTrue(r.ciLow!! > 0 && r.ciHigh!! > r.diff!!)
        assertEquals(1.0, r.adherence!!, 1e-9); assertEquals(14, r.nIntervention)
    }

    @Test fun noChangeLowAdherenceAndRunning() {
        val rnd = java.util.Random(4)
        val out = (1000L..1029L).associateWith { 60 + rnd.nextGaussian() * 5 }
        val all = (1014L..1027L).associateWith { true }
        assertEquals(ExpVerdict.NO_CLEAR_CHANGE, Experiments.evaluate(e, out, all, 1030).verdict)
        val few = (1014L..1027L).associateWith { it % 3 == 0L } // ~33 %
        val low = Experiments.evaluate(e, (1000L..1029L).associateWith { d -> if (d - 1 >= 1014) 80.0 + d % 2 else 60.0 + d % 2 }, few, 1030)
        assertEquals(ExpVerdict.LOW_ADHERENCE, low.verdict)
        assertEquals(ExpVerdict.RUNNING, Experiments.evaluate(e, out, emptyMap(), 1005).verdict)
    }

    @Test fun tCritMatchesTables() {
        assertEquals(2.228, Experiments.tCrit(10.0), 0.002); assertEquals(2.042, Experiments.tCrit(30.0), 0.002)
    }

    @Test fun partialRemovesConfounder() {
        // z drives both x and y; x has no direct effect on y.
        val rnd = java.util.Random(9)
        val z = (0 until 80).map { rnd.nextGaussian() }
        val x = z.map { it + rnd.nextGaussian() * 0.3 }; val y = z.map { it + rnd.nextGaussian() * 0.3 }
        val raw = Stats.spearman(x, y)
        val (p, n) = Partial.spearman(x, y, z)!!
        assertTrue(raw > 0.7); assertTrue(abs(p) < 0.3); assertEquals(80, n)
    }

    @Test fun insightTextGuard() {
        val t = "Resting HR has risen since 3 Nov. Average 64 bpm over 12 days, vs 61 bpm over the 30 days before."
        assertTrue(InsightText.valid(t, "Since 3 Nov your resting heart rate averages 64 bpm (12 days), up from 61 bpm over the previous 30 days."))
        assertFalse(InsightText.valid(t, "Resting HR averages 65 bpm over 12 days, vs 61 bpm over 30 days since 3 Nov.")) // changed number
        assertFalse(InsightText.valid(t, "Great job! Resting HR 64 bpm, 12 days, 61 bpm, 30 days, 3 Nov.")) // banned
        assertEquals(t, InsightText.choose(t, "Stay hydrated: 64, 12, 61, 30, 3"))
        assertNotNull(InsightText.bannedIn("Consider staying hydrated"))
    }
}
