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
