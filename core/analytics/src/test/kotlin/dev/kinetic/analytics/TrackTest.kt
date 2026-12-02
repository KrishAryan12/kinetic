package dev.kinetic.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TrackTest {
    private val lat0 = 12.9716; private val lon0 = 77.5946
    private val mPerDegLat = Math.toRadians(1.0) * Geo.EARTH_M

    /** A straight run north at [mps], one fix a second, with seeded GPS noise of about [noiseM]. */
    private fun run(seconds: Int, mps: Double, noiseM: Double = 3.0, alt: (Int) -> Double? = { null }, seed: Int = 7, startT: Long = 0L, startNorthM: Double = 0.0): List<Fix> {
        val r = Random(seed)
        return (0 until seconds).map { s ->
            val north = startNorthM + s * mps
            Fix(startT + s * 1000L, lat0 + (north + r.nextDouble(-noiseM, noiseM)) / mPerDegLat, lon0 + r.nextDouble(-noiseM, noiseM) / mPerDegLat, alt(s), 5f)
        }
    }

    private fun build(fixes: List<Fix>, sport: Sport = Sport.RUN, baro: Boolean = false) =
        TrackBuilder(sport, baro).also { b -> fixes.forEach { b.add(it) } }

    @Test fun distanceAndMovingTimeOfASteadyRun() {
        val b = build(run(700, 3.0)) // 2.1 km in 11:40
        val a = Track.analyze(b.points, Sport.RUN, false)
        assertEquals(2100.0, a.distanceM, 2100 * 0.03)
        assertEquals(700_000.0, a.movingMs.toDouble(), 30_000.0)
        assertEquals(2, a.splits.count { it.distanceM == 1000.0 })
        val pace = a.splits.first().paceSecPerKm!!
        assertEquals(333.0, pace, 20.0)
        assertEquals("1 km", a.efforts[1].label)
        assertEquals(333_000.0, a.efforts.first { it.label == "1 km" }.movingMs.toDouble(), 20_000.0)
        assertNull("no 5 km effort in 2 km", a.efforts.firstOrNull { it.label == "5 km" })
    }

    @Test fun standingStillAddsNoDistance() {
        val b = build(run(300, 0.0, noiseM = 4.0))
        assertTrue("jitter distance ${b.stats.distanceM}", b.stats.distanceM < 15)
        assertTrue("moving ${b.stats.movingMs}", b.stats.movingMs < 15_000)
        assertTrue("thinned to ${b.points.size}", b.points.size < 60)
    }

    @Test fun autoPauseInTheMiddle() {
        val first = run(300, 3.0)
        val stop = run(120, 0.0, startT = 300_000, startNorthM = 900.0, seed = 3)
        val second = run(300, 3.0, startT = 420_000, startNorthM = 900.0, seed = 5)
        val a = Track.analyze(build(first + stop + second).points, Sport.RUN, false)
        assertEquals(1800.0, a.distanceM, 1800 * 0.04)
        assertEquals(600_000.0, a.movingMs.toDouble(), 40_000.0)
        assertEquals(720_000.0, a.elapsedMs.toDouble(), 2_000.0)
    }

    @Test fun gpsJumpIsDropped() {
        val fixes = run(200, 3.0).toMutableList()
        fixes[100] = fixes[100].copy(lat = fixes[100].lat + 500 / mPerDegLat)
        val b = build(fixes)
        assertEquals(1, b.rejected)
        assertEquals(600.0, b.stats.distanceM, 30.0)
    }

    @Test fun inaccurateFixesAreDropped() {
        val fixes = run(100, 3.0).map { if (it.t in 10_000L..19_000L) it.copy(acc = 60f) else it }
        val b = build(fixes)
        assertEquals(10, b.rejected)
    }

    @Test fun manualPauseBreaksTheSegment() {
        val b = TrackBuilder(Sport.RUN, false)
        run(200, 3.0).forEach { b.add(it) }
        b.breakSegment()
        // Resumes 400 m further on (walked there while paused): that gap must not count.
        run(200, 3.0, startT = 400_000, startNorthM = 1000.0).forEach { b.add(it) }
        assertEquals(1200.0, b.stats.distanceM, 60.0)
        assertTrue(b.points.any { it.brk })
    }

    @Test fun elevationNoiseIsNotClimbing() {
        val r = Random(11)
        val flat = build(run(600, 3.0, alt = { 900 + r.nextDouble(-1.0, 1.0) }), baro = true)
        assertTrue("flat gain ${flat.stats.gainM}", flat.stats.gainM < 4)
        val climb = build(run(600, 3.0, alt = { 900 + it * 0.1 }), baro = true) // 60 m up
        assertEquals(60.0, climb.stats.gainM, 6.0)
        val gpsNoise = Random(13)
        val gps = build(run(600, 3.0, alt = { 900 + gpsNoise.nextDouble(-3.0, 3.0) }), baro = false)
        assertTrue("gps flat gain ${gps.stats.gainM}", gps.stats.gainM < 12)
    }

    @Test fun codecRoundTrip() {
        val pts = build(run(300, 3.0, alt = { 900.0 + it / 10.0 })).points.mapIndexed { i, f -> if (i == 50) f.copy(brk = true, alt = null) else f }
        val back = TrackCodec.decode(TrackCodec.encode(pts))
        assertEquals(pts.size, back.size)
        pts.zip(back).forEach { (a, b) ->
            assertEquals(a.t, b.t); assertEquals(a.lat, b.lat, 1e-6); assertEquals(a.lon, b.lon, 1e-6)
            assertEquals(a.brk, b.brk); assertEquals(a.alt == null, b.alt == null)
            if (a.alt != null) assertEquals(a.alt!!, b.alt!!, 0.06)
            assertEquals(a.acc.toDouble(), b.acc.toDouble(), 0.06)
        }
        assertTrue("compact: ${TrackCodec.encode(pts).size} bytes for ${pts.size}", TrackCodec.encode(pts).size < pts.size * 14)
    }

    @Test fun routeShapeSimplifiesAStraightLine() {
        val s = RouteShape.of(build(run(600, 3.0, noiseM = 0.5)).points)
        assertNotNull(s)
        assertTrue("kept ${s!!.xs.size}", s.xs.size < 40)
        assertEquals(1800.0, s.height.toDouble(), 60.0)
    }

    @Test fun formatting() {
        assertEquals("5:33", Pace.pace(333.0))
        assertEquals("–:––", Pace.pace(null))
        assertEquals("1:02:03", Pace.clock(3_723_000))
        assertEquals("2.10", Pace.km(2100.0))
        assertEquals("Morning Run", Track.title(Sport.RUN, 7))
    }
}
