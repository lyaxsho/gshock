package dev.lyaxsh.shockping

import dev.lyaxsh.shockping.logic.WatchProtocol
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class WatchProtocolTest {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test fun onlyTheThreeKnownFramesPass() {
        assertTrue(WatchProtocol.isAllowed(WatchProtocol.SETTINGS, b(0x01, 0x02)))
        assertTrue(WatchProtocol.isAllowed(WatchProtocol.SETTINGS, b(0x01, 0x00)))
        assertTrue(WatchProtocol.isAllowed(WatchProtocol.READ_REQUEST, b(0x28)))
        assertTrue(WatchProtocol.isAllowed(WatchProtocol.READ_REQUEST, b(0x11)))
    }

    @Test fun settingsReadIsReadOnly() {
        // 11 may only be requested on 002c, never written to 002d
        assertFalse(WatchProtocol.isAllowed(WatchProtocol.SETTINGS, b(0x11, 0x0f, 0x0f, 0x0f, 0x06)))
        val d = WatchProtocol.describeConnectionSettings(
            // Laksh's GA-B2100, 2026-12-22
            b(0x11, 0x0f, 0x0f, 0x0f, 0x06, 0, 0, 0, 0, 0, 0x01, 0, 0x00, 0x1e, 0x03)
        )
        assertTrue(d.contains("link-end bit SET"))
        assertTrue(d.contains("auto time sync on"))
        assertTrue(d.contains("syncs at :30"))
        val off = WatchProtocol.describeConnectionSettings(
            b(0x11, 0x0f, 0x0f, 0x0f, 0x06, 0, 0, 0, 0, 0, 0x01, 0, 0x80, 0x1e, 0x03)
        )
        assertTrue(off.contains("auto time sync off"))
    }

    private val laksh = b(0x11, 0x0f, 0x0f, 0x0f, 0x06, 0, 0, 0, 0, 0, 0x01, 0, 0x00, 0x1e, 0x03)
    private val lakshCleared = b(0x11, 0x0f, 0x0f, 0x0f, 0x02, 0, 0, 0, 0, 0, 0x01, 0, 0x00, 0x1e, 0x03)

    @Test fun tryAlwaysConnectedChangesOnlyByte4() {
        assertTrue(WatchProtocol.alwaysConnectedFrame(laksh)!!.contentEquals(lakshCleared))
        // round trip gives back the exact original
        assertTrue(WatchProtocol.restoreFrame(lakshCleared)!!.contentEquals(laksh))
        // unexpected reads: nothing to write
        assertNull(WatchProtocol.alwaysConnectedFrame(lakshCleared))
        assertNull(WatchProtocol.restoreFrame(laksh))
        assertNull(WatchProtocol.alwaysConnectedFrame(laksh.copyOf(14)))
        assertNull(WatchProtocol.alwaysConnectedFrame(b(0x11, 0x0f, 0x0f, 0x0f, 0x07, 0, 0, 0, 0, 0, 0x01, 0, 0x00, 0x1e, 0x03)))
    }

    @Test fun settingsWriteNeedsAMatchingFreshRead() {
        WatchProtocol.lastSettingsRead = null
        assertFalse(WatchProtocol.isAllowed(WatchProtocol.SETTINGS, lakshCleared))
        WatchProtocol.lastSettingsRead = laksh
        assertTrue(WatchProtocol.isAllowed(WatchProtocol.SETTINGS, lakshCleared))
        assertTrue(WatchProtocol.isAllowed(WatchProtocol.SETTINGS, laksh)) // write back unchanged: Finish handshake
        val otherByte = lakshCleared.copyOf().also { it[12] = 0x80.toByte() }
        assertFalse(WatchProtocol.isAllowed(WatchProtocol.SETTINGS, otherByte))
        val otherBit = laksh.copyOf().also { it[4] = 0x07 }
        assertFalse(WatchProtocol.isAllowed(WatchProtocol.SETTINGS, otherBit))
        assertFalse(WatchProtocol.isAllowed(WatchProtocol.READ_REQUEST, lakshCleared))
        assertFalse(WatchProtocol.isAllowed(WatchProtocol.SETTINGS, laksh.copyOf(14))) // short block refused
        WatchProtocol.lastSettingsRead = lakshCleared
        assertTrue(WatchProtocol.isAllowed(WatchProtocol.SETTINGS, laksh))
        WatchProtocol.lastSettingsRead = null
    }

    @Test fun everythingElseIsRefused() {
        assertFalse(WatchProtocol.isAllowed(WatchProtocol.SETTINGS, b(0x01, 0x01)))
        assertFalse(WatchProtocol.isAllowed(WatchProtocol.SETTINGS, b(0x1A, 0x00)))
        assertFalse(WatchProtocol.isAllowed(WatchProtocol.SETTINGS, b(0x28)))
        assertFalse(WatchProtocol.isAllowed(WatchProtocol.READ_REQUEST, b(0x01, 0x02)))
        assertFalse(WatchProtocol.isAllowed(WatchProtocol.READ_REQUEST, b(0x20)))
        val update = UUID.fromString("26eb0023-b012-49a8-b1f8-394fb2032b0f")
        val convoy = UUID.fromString("26eb0024-b012-49a8-b1f8-394fb2032b0f")
        assertFalse(WatchProtocol.isAllowed(update, b(0x01, 0x02)))
        assertFalse(WatchProtocol.isAllowed(convoy, b(0x28)))
    }
}
