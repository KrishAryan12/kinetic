package dev.kinetic.health

import dev.kinetic.model.HealthType
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class SyncEngineTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = Instant.parse("2026-11-29T12:00:00Z").toEpochMilli()
    private val day = 86_400_000L

    private fun engine(source: HealthSource, store: SyncStore, clock: () -> Long = { now }) =
        SyncEngine(source, store, { zone }, clock)

    @Test fun learnsSnakeCaseFiltersAndStoresData() = runTest {
        val store = InMemoryStore()
        val fake = FakeHealthSource(zone, clock = { now })
        val rep = engine(fake, store).run(listOf(HealthType.HEART_RATE, HealthType.EXERCISE, HealthType.DAILY_RESTING_HR, HealthType.TOTAL_CALORIES), backfillChunks = 0)
        assertTrue(rep.errors.toString(), rep.errors.isEmpty())
        assertEquals("heart_rate.sample_time.physical_time|RFC3339", store.states[HealthType.HEART_RATE]!!.filterField)
        // Fake (like the live API) rejects interval.start_time for exercise, so civil_start_time must be learned.
        assertEquals("exercise.interval.civil_start_time|CIVIL_DATETIME", store.states[HealthType.EXERCISE]!!.filterField)
        assertTrue(store.samplesOf(HealthType.HEART_RATE).size > 1000)
        assertTrue(store.sessionsOf(HealthType.EXERCISE).any { it.subtype == "MOTORCYCLE" })
        assertTrue(store.samplesOf(HealthType.TOTAL_CALORIES).isNotEmpty())
        assertEquals(now, store.states[HealthType.HEART_RATE]!!.syncedUntilMs)
    }

    @Test fun livePassCatchesALateWatchUpload() = runTest {
        val store = InMemoryStore()
        val h = 3_600_000L
        // The watch had uploaded only up to 3 h ago when the last sync ran.
        engine(FakeHealthSource(zone, clock = { now - 3 * h }), store).run(listOf(HealthType.HEART_RATE), backfillChunks = 0)
        assertTrue(store.samplesOf(HealthType.HEART_RATE).none { it.startMs > now - 3 * h })
        // Then the backlog arrives. A live pass (90-min overlap) must still fetch the hours between.
        engine(FakeHealthSource(zone, clock = { now }), store) { now + 60_000 }
            .run(listOf(HealthType.HEART_RATE), backfillChunks = 0, sampleOverlapMs = 90 * 60_000L)
        val gap = store.samplesOf(HealthType.HEART_RATE).filter { it.startMs in (now - 3 * h) until (now - 2 * h) }
        assertTrue("late readings fetched", gap.isNotEmpty())
    }

    @Test fun rerunIsIdempotent() = runTest {
        val store = InMemoryStore()
        val fake = FakeHealthSource(zone, clock = { now })
        val types = listOf(HealthType.STEPS, HealthType.SLEEP, HealthType.EXERCISE)
        engine(fake, store).run(types, backfillChunks = 0)
        val counts = Triple(store.samples.size, store.sessions.size, store.deleted.size)
        // Second run 1 h later re-fetches the overlap window; nothing may duplicate or be deleted.
        engine(fake, store) { now + 3_600_000L }.run(types, backfillChunks = 0)
        assertEquals(counts, Triple(store.samples.size, store.sessions.size, store.deleted.size))
    }

    @Test fun backfillIsResumableAndEventuallyStops() = runTest {
        val store = InMemoryStore()
        val fake = FakeHealthSource(zone, clock = { now }, historyStart = java.time.LocalDate.of(2026, 9, 1))
        val e = engine(fake, store)
        e.run(listOf(HealthType.SLEEP), backfillChunks = 0)
        val start = store.states[HealthType.SLEEP]!!.backfilledToMs!!
        e.run(listOf(HealthType.SLEEP), backfillChunks = 1)
        val afterOne = store.states[HealthType.SLEEP]!!
        assertEquals(start - 30 * day, afterOne.backfilledToMs)
        assertFalse(afterOne.backfillDone)
        // A new engine instance (process restart) continues from the saved cursor.
        repeat(20) { engine(fake, store).run(listOf(HealthType.SLEEP), backfillChunks = 1) }
        val done = store.states[HealthType.SLEEP]!!
        assertTrue(done.backfillDone)
        val oldest = store.sessionsOf(HealthType.SLEEP).minOf { it.endMs }
        assertTrue(oldest < Instant.parse("2026-09-05T00:00:00Z").toEpochMilli())
    }

    @Test fun sessionDeletedRemotelyIsMarkedDeleted() = runTest {
        val store = InMemoryStore()
        val src = ScriptedSource()
        src.sessions += session("a", now - 2 * day)
        src.sessions += session("b", now - 2 * day + 3_600_000)
        engine(src, store).run(listOf(HealthType.EXERCISE), backfillChunks = 0)
        assertEquals(2, store.sessionsOf(HealthType.EXERCISE).size)
        src.sessions.removeAt(1)
        engine(src, store) { now + 60_000 }.run(listOf(HealthType.EXERCISE), backfillChunks = 0)
        assertEquals(setOf("users/x/dataTypes/exercise/dataPoints/a"), store.sessionsOf(HealthType.EXERCISE).map { it.remoteName }.toSet())
    }

    @Test fun failedPageDoesNotAdvanceCursor() = runTest {
        val store = InMemoryStore()
        val src = ScriptedSource().apply { failWith = ApiResult.Err(503, null, "unavailable") }
        val rep = engine(src, store).run(listOf(HealthType.EXERCISE), backfillChunks = 0)
        assertEquals(1, rep.errors.size)
        assertNull(store.states[HealthType.EXERCISE]!!.syncedUntilMs)
        assertNotNull(store.states[HealthType.EXERCISE]!!.lastError)
    }

    @Test fun authErrorStopsSyncAndFlagsSignIn() = runTest {
        val src = ScriptedSource().apply { failWith = ApiResult.Err(401, null, "unauthenticated") }
        val rep = engine(src, InMemoryStore()).run(listOf(HealthType.EXERCISE, HealthType.SLEEP), backfillChunks = 0)
        assertTrue(rep.authRequired)
    }

    @Test fun typeWithNoAcceptedFilterIsMarkedUnsupportedAndSkippedForADay() = runTest {
        val store = InMemoryStore()
        val src = ScriptedSource().apply { rejectAllFilters = true }
        engine(src, store).run(listOf(HealthType.SPO2), backfillChunks = 0)
        val st = store.states[HealthType.SPO2]!!
        assertTrue(st.unsupported)
        val calls = src.calls
        engine(src, store) { now + 3_600_000 }.run(listOf(HealthType.SPO2), backfillChunks = 0)
        assertEquals(calls, src.calls)
    }

    // ---- helpers ----

    private fun session(id: String, startMs: Long) = buildJsonObject {
        put("name", "users/x/dataTypes/exercise/dataPoints/$id")
        put("exercise", buildJsonObject {
            put("interval", buildJsonObject {
                put("startTime", Instant.ofEpochMilli(startMs).toString()); put("startUtcOffset", "19800s")
                put("endTime", Instant.ofEpochMilli(startMs + 1_800_000).toString()); put("endUtcOffset", "19800s")
            })
            put("exerciseType", "WALKING")
        })
    }

    private class ScriptedSource : HealthSource {
        val sessions = mutableListOf<JsonObject>()
        var failWith: ApiResult.Err? = null
        var rejectAllFilters = false
        var calls = 0
        override suspend fun list(type: HealthType, filter: String?, pageSize: Int, pageToken: String?): ApiResult {
            calls++
            failWith?.let { return it }
            if (rejectAllFilters) return ApiResult.Err(400, "INVALID_DATA_POINT_FILTER_DATA_TYPE_RESTRICTION", "Invalid data point filter")
            return ApiResult.Ok(buildJsonObject { put("dataPoints", JsonArray(if (type == HealthType.EXERCISE) sessions.toList() else emptyList())) })
        }
        override suspend fun rollUp(type: HealthType, startMs: Long, endMs: Long, windowSec: Long, pageToken: String?) =
            ApiResult.Ok(buildJsonObject { put("rollupDataPoints", JsonArray(emptyList())) })
    }
}
