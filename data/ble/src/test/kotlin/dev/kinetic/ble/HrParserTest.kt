package dev.kinetic.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HrParserTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test fun uint8NoExtras() {
        val m = HrParser.parse(bytes(0x00, 72), 1)!!
        assertEquals(72, m.bpm); assertNull(m.contact); assertTrue(m.rrMs.isEmpty())
    }

    @Test fun uint16ContactEnergyAndRr() {
        // flags: 16-bit HR (0x01) | contact supported+detected (0x06) | energy (0x08) | RR (0x10) = 0x1F
        // HR 0x00A0 = 160; energy 0x0102 = 258 kJ; RR 1024 (= 1000 ms), 512 (= 500 ms)
        val m = HrParser.parse(bytes(0x1F, 0xA0, 0x00, 0x02, 0x01, 0x00, 0x04, 0x00, 0x02), 1)!!
        assertEquals(160, m.bpm); assertEquals(true, m.contact); assertEquals(258, m.energyKj)
        assertEquals(listOf(1000.0, 500.0), m.rrMs)
    }

    @Test fun contactSupportedButNotDetectedAndGarbage() {
        assertEquals(false, HrParser.parse(bytes(0x04, 60), 1)!!.contact)
        assertNull(HrParser.parse(bytes(), 1))
        assertNull(HrParser.parse(bytes(0x01, 0x05), 1)) // truncated 16-bit value
        assertNull(HrParser.parse(bytes(0x00, 0), 1)) // 0 bpm is not a reading
    }

    @Test fun rmssd() {
        val rr = List(30) { if (it % 2 == 0) 800.0 else 840.0 } // successive diffs ±40
        assertEquals(40.0, HrParser.rmssd(rr)!!, 1e-9)
        assertNull(HrParser.rmssd(List(10) { 800.0 })) // too few
        val withArtefact = rr.toMutableList().also { it[10] = 2500.0 }
        assertEquals(40.0, HrParser.rmssd(withArtefact)!!, 1e-9)
    }
}
