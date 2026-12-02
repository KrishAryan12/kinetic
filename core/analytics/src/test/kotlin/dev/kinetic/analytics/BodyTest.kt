package dev.kinetic.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BodyTest {
    private val me = Profile(birthYear = 2000, sex = Sex.MALE, heightCm = 178.0, weightKg = 72.0)

    @Test fun bmiAndHealthyRange() {
        assertEquals(22.7, Body.bmi(me)!!, 0.1)
        assertEquals("in the healthy range", Body.bmiBand(22.7))
        val r = Body.healthyWeight(me)!!
        assertEquals(58.6, r.start, 0.2); assertEquals(78.9, r.endInclusive, 0.2)
        assertNull(Body.bmi(Profile()))
    }

    @Test fun restingEnergyMifflinStJeor() {
        // 10×72 + 6.25×178 − 5×26 + 5 = 1707.5
        assertEquals(1707.5, Body.bmr(me, 2026)!!, 0.01)
        assertEquals(1541.5, Body.bmr(me.copy(sex = Sex.FEMALE), 2026)!!, 0.01)
    }

    @Test fun maxHeartRate() {
        assertEquals(189.8, Body.maxHr(me, 2026, null)!!, 0.01)
        assertEquals(196.0, Body.maxHr(me, 2026, 196.0)!!, 0.01) // you've gone higher: use it
        assertEquals(189.8, Body.maxHr(me, 2026, 250.0)!!, 0.01) // implausible reading ignored
        assertEquals(185.0, Body.maxHr(me.copy(maxHrOverride = 185), 2026, 196.0)!!, 0.01)
    }

    @Test fun vo2AndFitnessAge() {
        val v = Body.vo2max(190.0, 55.0)!!
        assertEquals(52.85, v, 0.01)
        assertTrue(Body.fitnessAge(v, Sex.MALE)!! < 20)
        assertEquals("excellent for your age", Body.vo2Band(v, 26, Sex.MALE))
        assertNull(Body.vo2max(190.0, null))
    }

    @Test fun zonesSplitTheReserve() {
        val z = Body.zones(190.0, 60.0)
        assertEquals(5, z.size)
        assertEquals(125, z[0].first); assertEquals(177, z[4].first)
    }

    @Test fun activityEnergy() {
        // 30 min at 3 m/s (180 m/min): VO₂ 39.5 → 39.5 × 72 / 1000 × 5 × 30 ≈ 427 kcal.
        assertEquals(426.6, Body.activityKcal(Sport.RUN, 72.0, 30 * 60_000L, 3.0)!!, 1.0)
        assertTrue(Body.activityKcal(Sport.WALK, 72.0, 30 * 60_000L, 1.4)!! < 200)
        assertNull(Body.activityKcal(Sport.RUN, null, 30 * 60_000L, 3.0))
    }

    @Test fun targets() {
        assertEquals(2520, Body.waterMl(me))
        assertEquals(86..115, Body.proteinG(me))
        assertEquals(7.0..9.0, Body.sleepHours(26))
    }
}
