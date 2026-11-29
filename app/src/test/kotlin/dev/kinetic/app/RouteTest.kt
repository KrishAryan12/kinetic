package dev.kinetic.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RouteTest {
    @Test fun onlyKnownRoutesFromIntents() {
        assertEquals("live", MainActivity.safeRoute("live"))
        assertEquals("editor?kind=ACTIVITY&type=BADMINTON", MainActivity.safeRoute("editor?kind=ACTIVITY&type=BADMINTON"))
        assertNull(MainActivity.safeRoute("relation/x/y/0"))
        assertNull(MainActivity.safeRoute("live/../data"))
        assertNull(MainActivity.safeRoute("editor?id=abc&kind=ANY"))
        assertNull(MainActivity.safeRoute(null))
    }
}
