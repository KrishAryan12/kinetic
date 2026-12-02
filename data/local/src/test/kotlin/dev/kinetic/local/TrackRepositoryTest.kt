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
}
