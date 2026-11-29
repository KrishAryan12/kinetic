package dev.kinetic.analytics

import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class InsightsTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    private fun inputs(shift: Boolean): ExploreInputs {
        val to = LocalDate.of(2026, 11, 30); val from = to.minusDays(89)
        val rnd = java.util.Random(11)
        val rhr = (from.toEpochDay()..to.toEpochDay()).associateWith { d -> (if (shift && d > to.toEpochDay() - 15) 62.0 else 56.0) + rnd.nextGaussian() }
        val hrv = (from.toEpochDay() - 60..to.toEpochDay()).associateWith { 45 + rnd.nextGaussian() * 4 }
        return ExploreInputs(from, to, zone, mapOf("rhr" to rhr, "hrv" to hrv), emptyList(), emptyMap(), emptyList(), emptyList(), emptyMap(), null, null, null)
    }

    @Test fun atMostThreeAndShiftDetected() {
        val r = Explore.analyze(inputs(shift = true))
        assertTrue(r.insights.size <= 3)
        assertTrue(r.insights.any { it.type == InsightType.SHIFT && it.title.startsWith("Resting HR has risen") })
        // Every number in the body comes from the result (templated), e.g. the after-mean.
        val cp = r.changePoints.first { it.key == "rhr" }
        assertTrue(r.insights.first { it.type == InsightType.SHIFT }.body.contains(r.matrix.feature("rhr")!!.fmt(cp.after)))
    }

    @Test fun mutedAndDismissedAreHidden() {
        val r = Explore.analyze(inputs(shift = true), muted = setOf(InsightType.SHIFT))
        assertTrue(r.insights.none { it.type == InsightType.SHIFT })
    }

    @Test fun silenceWhenNothingChanged() {
        assertTrue(Explore.analyze(inputs(shift = false)).insights.none { it.type == InsightType.SHIFT })
    }
}
