package dev.lyaxsh.shockping

import dev.lyaxsh.shockping.logic.WatchProtocol
import org.junit.Assert.assertFalse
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
            b(0x11, 0x0f, 0x0f, 0x0f, 0x06, 0, 0, 0, 0, 0, 0x01, 0, 0x80, 0x26, 0x0a)
        )
        assertTrue(d.contains("link-end bit SET"))
        assertTrue(d.contains("auto time sync on"))
        assertTrue(d.contains("connection time 10 min"))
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
