package dev.kinetic.analytics

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveTest {
    @Test fun zonesByReserve() {
        // rest 60, max 190 → reserve 130. 60 % = 138, 70 % = 151, 80 % = 164, 90 % = 177.
        assertEquals(0, Live.zone(137, 60.0, 190.0)); assertEquals(1, Live.zone(138, 60.0, 190.0))
        assertEquals(3, Live.zone(170, 60.0, 190.0)); assertEquals(4, Live.zone(185, 60.0, 190.0))
        assertNull(Live.zone(150, null, 190.0)); assertNull(Live.zone(150, 60.0, 75.0))
    }

    @Test fun timeInZoneCapsGaps() {
        var s = Live.start(0)
        s = Live.add(s, 140, 0, emptyList(), 60.0, 190.0)      // Z2
        s = Live.add(s, 140, 1_000, emptyList(), 60.0, 190.0)  // +1 s Z2
        s = Live.add(s, 180, 2_000, emptyList(), 60.0, 190.0)  // +1 s Z2 (previous reading's zone)
        s = Live.add(s, 180, 62_000, emptyList(), 60.0, 190.0) // 60 s gap → capped at 5 s, Z5
        assertArrayEquals(longArrayOf(0, 2_000, 0, 0, 5_000), s.zoneMs)
        assertEquals(180, s.peak); assertEquals(160.0, s.avg!!, 1e-9); assertEquals(4, s.n)
    }
}
