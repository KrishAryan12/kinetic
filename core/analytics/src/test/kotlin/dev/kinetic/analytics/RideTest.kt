package dev.kinetic.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class RideTest {
    private val lat0 = 32.2432; private val lon0 = 77.1892
    private val k = Math.toRadians(1.0) * Geo.EARTH_M

    private fun at(t: Long, east: Double, north: Double, alt: Double? = null, r: Random? = null): Fix {
        val nx = r?.nextDouble(-1.5, 1.5) ?: 0.0; val ny = r?.nextDouble(-1.5, 1.5) ?: 0.0
        return Fix(t, lat0 + (north + ny) / k, lon0 + (east + nx) / (k * cos(Math.toRadians(lat0))), alt, 4f)
    }

    private fun analyze(fixes: List<Fix>) = TrackBuilder(Sport.MOTO, true).let { b -> fixes.forEach { b.add(it) }; Track.analyze(b.points, Sport.MOTO, true) }

    @Test fun leanOnASteadyCircleMatchesPhysics() {
        // 60 m radius at 15 m/s (54 km/h), anticlockwise (a left-hander), 1 Hz.
        val r = 60.0; val v = 15.0; val w = v / r
        val fixes = (0 until 120).map { s -> val a = w * s; at(s * 1000L, r * cos(a), r * sin(a)) }
        val st = Ride.stats(analyze(fixes))
        val expected = Math.toDegrees(atan(v * v / (r * 9.80665))) // 20.9°
        assertNotNull(st.maxLeanLeftDeg)
        assertEquals(expected, st.maxLeanLeftDeg!!, 3.0)
        assertTrue("left-hander, no right lean", (st.maxLeanRightDeg ?: 0.0) < 3)
        assertTrue(st.corners >= 1)
        assertTrue(st.twistDegPerKm!! > 300)
    }

    @Test fun straightRoadHasNoLeanAndAStop() {
        val rnd = Random(3)
        // 3 km north at 25 m/s, stop 3 min, 3 km more, with GPS noise and a steady 4 % climb.
        val a = (0 until 120).map { s -> at(s * 1000L, 0.0, s * 25.0, 1000 + s * 25.0 * 0.04, rnd) }
        val stop = (120 until 300).map { s -> at(s * 1000L, 0.0, 3000.0, 1120.0, rnd) }
        val b = (300 until 420).map { s -> at(s * 1000L, 0.0, 3000 + (s - 300) * 25.0, 1120 + (s - 300) * 25.0 * 0.04, rnd) }
        val st = Ride.stats(analyze(a + stop + b))
        assertTrue("lean ${st.maxLeanDeg}", (st.maxLeanDeg ?: 0.0) < 10)
        assertEquals(0, st.corners)
        assertEquals(1, st.stops.size)
        assertEquals(180_000.0, st.stops.first().ms.toDouble(), 20_000.0)
        assertEquals(3000.0, st.longestNonStopM, 200.0)
        assertEquals(90.0, st.topSpeedMps!! * 3.6, 6.0)
        assertEquals(4.0, st.maxGradePct!!, 1.5)
        assertEquals(1240.0, st.highestM!!, 15.0)
        // Moving time at ~90 km/h lands in the bands either side of 90, none below 60.
        assertTrue(st.bands.filter { it.fromKmh >= 60 }.sumOf { it.ms } > 200_000)
        assertTrue(st.bands.filter { it.fromKmh < 60 }.sumOf { it.ms } < 40_000) // slowing into and pulling away from the stop
        assertTrue(st.twistLabel == "Mostly straight")
    }
}
