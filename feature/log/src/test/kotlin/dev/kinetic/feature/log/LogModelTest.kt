package dev.kinetic.feature.log

import dev.kinetic.local.LogEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LogModelTest {
    private val base = LogEntity("a", "ACTIVITY", "BADMINTON", null, 0, 1, 0, 0, createdMs = 10, updatedMs = 10)

    @Test fun statusFollowsWriteState() {
        assertEquals(WriteStatus.LOCAL, LogModel.status(base, writeBack = false))
        assertEquals(WriteStatus.PENDING, LogModel.status(base, writeBack = true))
        assertEquals(WriteStatus.FAILED, LogModel.status(base.copy(writeError = "HTTP 403"), writeBack = true))
        assertEquals(WriteStatus.SAVED, LogModel.status(base.copy(remoteName = "n", writtenMs = 10), writeBack = true))
        // Edited after it was written → pending again
        assertEquals(WriteStatus.PENDING, LogModel.status(base.copy(remoteName = "n", writtenMs = 10, updatedMs = 20), writeBack = true))
        // Written earlier, write-back now off: still saved
        assertEquals(WriteStatus.SAVED, LogModel.status(base.copy(remoteName = "n", writtenMs = 10), writeBack = false))
        assertEquals(WriteStatus.REMOVING, LogModel.status(base.copy(deleted = true, remoteName = "n"), writeBack = true))
        assertEquals(WriteStatus.BAND, LogModel.status(null, writeBack = true))
    }

    @Test fun defaultStartRoundsToFiveMinutes() {
        val now = 1_000_000_000_000L + 7 * 60_000 + 30_000
        val s = LogModel.defaultStart(now, 60)
        assertEquals(0L, s % (5 * 60_000)); assertEquals(true, now - s in 60 * 60_000L..65 * 60_000L)
    }

    @Test fun numbersNeverDefaultToZero() {
        assertNull(LogModel.number("")); assertNull(LogModel.number("abc")); assertNull(LogModel.number("-3"))
        assertEquals(2.5, LogModel.number("2,5")!!, 0.0)
    }
}
