package dev.kinetic.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CourtTest {
    /** Four 12-minute games at ~160 bpm with 4-minute breaks at ~100, readings every 5 s. */
    private fun session(lateFade: Boolean = false): List<Pair<Long, Double>> {
        val out = ArrayList<Pair<Long, Double>>()
        var t = 0L
        repeat(4) { g ->
            val peak = if (lateFade && g >= 2) 145.0 else 162.0
            repeat(144) { k -> out += t to (peak - 8 + (k % 6) * 3.0); t += 5_000 }
            if (g < 3) repeat(48) { k -> out += t to maxOf(95.0, 150.0 - k * 4.0); t += 5_000 }
        }
        return out
    }

    @Test fun findsGamesAndBreaks() {
        val hr = session()
        val a = Court.analyze(hr, 0, hr.last().first, 60.0, 190.0)
        assertNotNull(a)
        assertEquals(4, a!!.games.size)
        assertEquals(3, a.breaks.size)
        assertTrue("recovery drop ${a.avgRecoveryDrop}", a.avgRecoveryDrop!! > 20)
        assertTrue(a.playShare in 0.7..0.85)
    }

    @Test fun flagsLateFade() {
        val hr = session(lateFade = true)
        val a = Court.analyze(hr, 0, hr.last().first, 60.0, 190.0)!!
        assertTrue("fade ${a.peakFadeBpm}", a.peakFadeBpm!! < -6)
        assertTrue(a.tips.any { it.contains("peaked") })
    }

    @Test fun tooShortIsNothing() {
        val hr = (0 until 60).map { it * 5_000L to 150.0 }
        assertEquals(null, Court.analyze(hr, 0, hr.last().first, 60.0, 190.0))
    }
}
