package dev.kinetic.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivitiesTest {
    private val m = 60_000L

    @Test fun loggedBadmintonClaimsGenericBandDetection() {
        val r = RemoteActivity("ex1", "SPORT", null, 0, 60 * m, manual = false, avgHr = 140.0, kcal = 400.0)
        val l = LocalActivity("a", "BADMINTON", 5 * m, 70 * m, rpe = 7, notes = "doubles")
        val out = ActivityMerge.merge(listOf(r), listOf(l))
        assertEquals(1, out.size)
        val a = out.single()
        assertEquals(Origin.MERGED, a.origin); assertEquals("BADMINTON", a.type); assertEquals("Badminton", a.label)
        assertEquals(140.0, a.avgHr!!, 0.0); assertEquals(7, a.rpe); assertEquals(0L, a.startMs) // band times win
    }

    @Test fun smallOverlapDoesNotMerge() {
        val r = RemoteActivity("ex1", "SPORT", null, 0, 60 * m, manual = false)
        val l = LocalActivity("a", "BADMINTON", 50 * m, 120 * m) // 10 of 60 min shorter
        assertEquals(2, ActivityMerge.merge(listOf(r), listOf(l)).size)
    }

    @Test fun incompatibleTypesDoNotMerge() {
        val r = RemoteActivity("ex1", "RUNNING", null, 0, 60 * m, manual = false)
        val l = LocalActivity("a", "BADMINTON", 0, 60 * m)
        assertEquals(2, ActivityMerge.merge(listOf(r), listOf(l)).size)
    }

    @Test fun selfWrittenIsOneLoggedEntry() {
        val r = RemoteActivity("users/me/dataTypes/exercise/dataPoints/k1", "BADMINTON", null, 0, 60 * m, manual = true)
        val l = LocalActivity("a", "BADMINTON", 0, 60 * m, remoteName = r.id)
        val a = ActivityMerge.merge(listOf(r), listOf(l)).single()
        assertEquals(Origin.LOGGED, a.origin); assertEquals("a", a.localId)
    }

    @Test fun eachRemoteMergesOnceBestOverlapWins() {
        val r = RemoteActivity("ex1", "SPORT", null, 0, 60 * m, manual = false)
        val weak = LocalActivity("weak", "BADMINTON", 20 * m, 70 * m)
        val strong = LocalActivity("strong", "BADMINTON", 0, 60 * m)
        val out = ActivityMerge.merge(listOf(r), listOf(weak, strong))
        assertEquals(2, out.size)
        assertEquals("strong", out.first { it.remoteId == "ex1" }.localId)
        assertTrue(out.any { it.key == "l:weak" })
    }

    @Test fun autoRideNeedsConfirmUntilVerdict() {
        val r = RemoteActivity("ride", "MOTORCYCLE", null, 0, 30 * m, manual = false)
        assertTrue(ActivityMerge.merge(listOf(r), emptyList()).single().needsConfirm)
        val ok = ActivityMerge.merge(listOf(r), emptyList(), listOf(SessionNote("ride", Verdict.CONFIRMED))).single()
        assertFalse(ok.needsConfirm); assertFalse(ok.rejected)
        val no = ActivityMerge.merge(listOf(r), emptyList(), listOf(SessionNote("ride", Verdict.REJECTED))).single()
        assertTrue(no.rejected)
    }

    @Test fun noteOverridesType() {
        val r = RemoteActivity("ex", "WALKING", null, 0, 30 * m, manual = false)
        val a = ActivityMerge.merge(listOf(r), emptyList(), listOf(SessionNote("ex", typeOverride = "BADMINTON", rpe = 6))).single()
        assertEquals("Badminton", a.label); assertEquals(6, a.rpe)
    }

    @Test fun loadWeightsZonesAndCapsGaps() {
        // rest 60, max 200 → HRR 140. 130 bpm = 50% (zone 1), 172 = 80% (zone 4).
        val hr = (0 until 10).map { it * m to 130.0 } + (10 until 20).map { it * m to 172.0 }
        val r = ActivityLoad.compute(hr, 0, 20 * m, 60.0, 200.0)!!
        assertEquals(10.0, r.zoneMinutes[0], 1e-9); assertEquals(10.0, r.zoneMinutes[3], 1e-9)
        assertEquals(10 * 1 + 10 * 4, r.score)
        assertEquals(1.0, r.coverage, 1e-9)
        // A 30-minute gap counts only 2 minutes.
        val gappy = listOf(0L to 130.0, 30 * m to 130.0)
        val g = ActivityLoad.compute(gappy, 0, 31 * m, 60.0, 200.0)!!
        assertEquals(3.0, g.zoneMinutes[0], 1e-9)
    }

    @Test fun loadNeedsBaselines() {
        assertNull(ActivityLoad.compute(listOf(0L to 120.0, m to 125.0), 0, 2 * m, null, 190.0))
        assertNull(ActivityLoad.compute(listOf(0L to 120.0, m to 125.0), 0, 2 * m, 60.0, 70.0))
    }

    @Test fun duplicateRecordingsCollapseAndRejectionSticks() {
        val t = 1_700_000_000_000L
        val band = RemoteActivity("band", "MOTORCYCLE", null, t, t + 30 * 60_000L, false, 88.0, null)
        val phone = RemoteActivity("phone", "MOTORCYCLE", null, t + 2 * 60_000L, t + 28 * 60_000L, false, null, null)
        val m = ActivityMerge.merge(listOf(band, phone), emptyList())
        assertEquals(1, m.size); assertEquals("r:band", m[0].key)
        // Rejecting either copy hides the ride.
        val rej = ActivityMerge.merge(listOf(band, phone), emptyList(), listOf(SessionNote("phone", Verdict.REJECTED, null, null, null)))
        assertEquals(1, rej.size); assertTrue(rej[0].rejected)
    }
}
