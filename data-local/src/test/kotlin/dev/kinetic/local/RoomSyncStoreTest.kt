package dev.kinetic.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.kinetic.health.FakeHealthSource
import dev.kinetic.health.SyncEngine
import dev.kinetic.model.HealthType
import dev.kinetic.model.SampleRecord
import dev.kinetic.model.SessionRecord
import dev.kinetic.model.Source
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId

/** Runs against plain (unencrypted) in-memory Room; SQLCipher is a drop-in open-helper and is exercised on device. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RoomSyncStoreTest {
    private lateinit var db: KineticDatabase
    private lateinit var store: RoomSyncStore
    private val now = Instant.parse("2026-11-29T12:00:00Z").toEpochMilli()
    private val band = Source("FITBIT", "PASSIVELY_MEASURED", "FITNESS_BAND", null)

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), KineticDatabase::class.java).allowMainThreadQueries().build()
        store = RoomSyncStore(db)
    }

    @After fun tearDown() = db.close()

    @Test fun samplesUpsertIdempotently() = runTest {
        val s = SampleRecord(HealthType.STEPS, now, now + 60_000, 19800, 80.0, "count", band)
        store.upsertSamples(listOf(s, s))
        store.upsertSamples(listOf(s.copy(value = 81.0)))
        val stats = db.dao().observeSampleStats().first()
        assertEquals(1, stats.single().count)
    }

    @Test fun sessionTombstoneAndResurrection() = runTest {
        val s = SessionRecord(HealthType.EXERCISE, "n/1", now, now + 3_600_000, 19800, 19800, "BADMINTON", "Badminton", band, null, "{}")
        store.upsertSessions(listOf(s))
        assertEquals(setOf("n/1"), store.liveSessionNames(HealthType.EXERCISE, now - 1, now + 1))
        store.markSessionsDeleted(setOf("n/1"), now)
        assertTrue(store.liveSessionNames(HealthType.EXERCISE, now - 1, now + 1).isEmpty())
        store.upsertSessions(listOf(s)) // reappears remotely → live again
        assertEquals(1, store.liveSessionNames(HealthType.EXERCISE, now - 1, now + 1).size)
    }

    @Test fun retentionCompactsOldHeartRateIntoMinutes() = runTest {
        val old = now - 100L * 86_400_000L
        val samples = (0 until 120).map { i -> SampleRecord(HealthType.HEART_RATE, old + i * 5_000L, old + i * 5_000L, 19800, 60.0 + i % 10, "beatsPerMinute", band) }
        val recent = SampleRecord(HealthType.HEART_RATE, now - 60_000, now - 60_000, 19800, 70.0, "beatsPerMinute", band)
        store.upsertSamples(samples + recent)
        val compacted = store.applyRetention(now)
        assertEquals(120, compacted)
        assertEquals(1, db.dao().observeSampleStats().first().single { it.type == "heart-rate" }.count)
        assertEquals(10, db.dao().observeAggStats().first().single().count) // 120 samples × 5 s = 10 minutes
    }

    @Test fun endToEndFakeSyncIntoRoom() = runTest {
        val zone = ZoneId.of("Asia/Kolkata")
        val engine = SyncEngine(FakeHealthSource(zone, clock = { now }), store, { zone }, { now })
        val rep = engine.run(listOf(HealthType.SLEEP, HealthType.EXERCISE, HealthType.STEPS, HealthType.DAILY_RESTING_HR), backfillChunks = 1)
        assertTrue(rep.errors.toString(), rep.errors.isEmpty())
        val again = engine.run(listOf(HealthType.SLEEP, HealthType.EXERCISE, HealthType.STEPS, HealthType.DAILY_RESTING_HR), backfillChunks = 0)
        assertTrue(again.errors.isEmpty())
        val sessions = db.dao().observeSessionStats().first().associateBy { it.type }
        assertTrue(sessions.getValue("exercise").count > 10)
        val days = db.dao().observeDays(now - 7 * 86_400_000L).first().filter { it.type == "steps" }.map { it.day }.toSet()
        assertTrue("steps days=$days", days.size >= 6)
    }
}
