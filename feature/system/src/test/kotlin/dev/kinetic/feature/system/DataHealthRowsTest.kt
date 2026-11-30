package dev.kinetic.feature.system

import dev.kinetic.health.TypeSyncState
import dev.kinetic.model.HealthType
import org.junit.Assert.assertEquals
import org.junit.Test

class DataHealthRowsTest {
    private val now = 1_800_000_000_000L
    private val h = 3_600_000L
    private fun st(success: Long? = now, errAt: Long? = null, err: String? = null, unsupported: Boolean = false) =
        TypeSyncState(HealthType.HEART_RATE, null, null, false, 0, null, success, errAt, err, 0, unsupported)

    @Test fun neverSyncedIsPending() = assertEquals(Status.PENDING, DataHealthRows.status(HealthType.HEART_RATE, null, 0, null, now))
    @Test fun syncedButEmptyIsNoDataNotZero() = assertEquals(Status.NO_DATA, DataHealthRows.status(HealthType.HEART_RATE, st(), 0, null, now))
    @Test fun freshIsOk() = assertEquals(Status.OK, DataHealthRows.status(HealthType.HEART_RATE, st(), 10, now - h, now))
    @Test fun oldHeartRateIsStale() = assertEquals(Status.STALE, DataHealthRows.status(HealthType.HEART_RATE, st(), 10, now - 7 * h, now))
    @Test fun sparseExerciseIsNotStaleAfterAWeek() = assertEquals(Status.OK, DataHealthRows.status(HealthType.EXERCISE, st(), 3, now - 7 * 24 * h, now))
    @Test fun newerErrorWins() = assertEquals(Status.ERROR, DataHealthRows.status(HealthType.HEART_RATE, st(now - h, now, "503"), 10, now - h, now))
    @Test fun backfillErrorDoesNotHideFreshData() = assertEquals(Status.OK, DataHealthRows.status(HealthType.HEART_RATE, st(now - h, now, "backfill: 503"), 10, now - h, now))
    @Test fun unsupported() = assertEquals(Status.UNSUPPORTED, DataHealthRows.status(HealthType.HEART_RATE, st(unsupported = true), 0, null, now))
    @Test fun filterLabel() = assertEquals("sample_time.physical_time", DataHealthRows.filterLabel("heart_rate.sample_time.physical_time|RFC3339"))
}
