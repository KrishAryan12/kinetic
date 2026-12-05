package dev.kinetic.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.kinetic.analytics.Fix
import dev.kinetic.analytics.Sport
import dev.kinetic.analytics.TrackBuilder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TrackRepositoryTest {
    private lateinit var db: KineticDatabase

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), KineticDatabase::class.java).allowMainThreadQueries().build()
    }
    @After fun tearDown() = db.close()

    private fun points(seconds: Int, mps: Double, t0: Long): List<Fix> {
        val b = TrackBuilder(Sport.RUN, false)
        val m = Math.toRadians(1.0) * 6_371_008.8
        (0 until seconds).forEach { s -> b.add(Fix(t0 + s * 1000L, 12.97 + s * mps / m, 77.59, 900.0, 4f)) }
        return b.points
    }

    @Test fun finishSavesAnActivityWithItsRoute() = runTest {
        val holder = DatabaseHolder.forTest(db, ApplicationProvider.getApplicationContext())
        val logs = LogRepository(holder)
        val repo = TrackRepository(holder, logs)
        val pts = points(1300, 3.2, 1_700_000_000_000L) // about 4.2 km

        repo.saveDraft("t1", Sport.RUN, false, pts.take(100), 300.0, 100_000, 0.0)
        assertNotNull(repo.draft())
        assertTrue("drafts aren't listed", repo.summaries.first().isEmpty())

        val logId = repo.finish("t1", Sport.RUN, false, pts, null, 6, null)
        assertNull("draft replaced", repo.draft())
        val log = db.dao().log(logId)!!
        assertEquals("RUNNING", log.type)
        assertTrue(log.title!!.endsWith("Run"))

        val saved = repo.forLog(logId).first()!!
        assertEquals(4160.0, saved.analysis.distanceM, 150.0)
        assertEquals(4, saved.analysis.splits.count { it.distanceM == 1000.0 })

        val all = repo.summaries.first()
        assertEquals(1, all.size)
        val rec = TrackRepository.records(all)
        assertTrue(rec.any { it.label == "1 km" } && rec.any { it.label == "1 mile" })
        assertEquals(1, TrackRepository.rank(all, Sport.RUN, "1 km", 300_000, Long.MAX_VALUE))

        // A deleted activity takes its route out of the lists.
        logs.delete(logId)
        assertTrue(repo.summaries.first().isEmpty())
    }

    @Test fun tripsCollectRidesAcrossDaysAndChangingSportRecomputes() = runTest {
        val holder = DatabaseHolder.forTest(db, ApplicationProvider.getApplicationContext())
        val logs = LogRepository(holder)
        val tracks = TrackRepository(holder, logs)
        val trips = TripRepository(holder)
        val day = 86_400_000L; val t0 = 1_700_000_000_000L

        val tripId = trips.create("Spiti", activate = true)
        val a = tracks.finish("r1", Sport.RIDE, false, points(900, 12.0, t0), null, null, null)
        assertEquals("Spiti", trips.attachToActive("r1"))
        tracks.finish("r2", Sport.RIDE, false, points(900, 12.0, t0 + day), null, null, null)
        trips.attachToActive("r2")
        trips.setActive(null)
        tracks.finish("r3", Sport.RIDE, false, points(300, 12.0, t0 + 2 * day), null, null, null)
        assertNull(trips.attachToActive("r3"))

        val sum = trips.trips.first().single()
        assertEquals(2, sum.legs)
        assertEquals(false, sum.active)
        val view = trips.trip(tripId).first()!!
        assertEquals(2, view.analysis.days.size)
        assertEquals(listOf(1, 2), view.analysis.days.map { it.index })
        assertTrue(view.analysis.distanceM > 20_000)

        // Recorded as a bike ride, it was a motorcycle: the log and track follow.
        tracks.changeSport(a, Sport.MOTO)
        assertEquals("MOTORCYCLE", db.dao().trackForLog(a)!!.sport)
        assertEquals("MOTORCYCLE", db.dao().log(a)!!.type)
        assertTrue(db.dao().log(a)!!.title!!.endsWith("Motorcycle ride"))

        // Removing a ride from a trip, or deleting the trip, never deletes the ride.
        trips.remove(tripId, "r2")
        assertEquals(1, trips.trips.first().single().legs)
        trips.delete(tripId)
        assertTrue(trips.trips.first().isEmpty())
        assertEquals(3, tracks.summaries.first().size)
    }
}
