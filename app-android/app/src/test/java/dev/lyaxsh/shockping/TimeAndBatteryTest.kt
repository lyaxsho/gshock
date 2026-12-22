package dev.lyaxsh.shockping

import dev.lyaxsh.shockping.logic.BatteryBars
import dev.lyaxsh.shockping.logic.WatchProtocol
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class TimeAndBatteryTest {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test fun timeFrameMatchesCasioLayout() {
        // Tuesday 2026-12-22 11:41:05.500
        val f = WatchProtocol.timeFrame(LocalDateTime.of(2026, 12, 22, 11, 41, 5, 500_000_000))
        assertArrayEquals(b(0x09, 0xEA, 0x07, 12, 22, 11, 41, 5, 2, 127, 0x01), f)
        assertTrue(WatchProtocol.isAllowed(WatchProtocol.SETTINGS, f))
    }

    @Test fun malformedTimeFramesAreRefused() {
        assertFalse(WatchProtocol.isTimeFrame(b(0x09, 0xEA, 0x07, 13, 22, 11, 41, 5, 2, 0, 1))) // month 13
        assertFalse(WatchProtocol.isTimeFrame(b(0x09, 0xEA, 0x07, 12, 22, 11, 41, 5, 2, 0)))    // short
        assertFalse(WatchProtocol.isTimeFrame(b(0x13, 0xEA, 0x07, 12, 22, 11, 41, 5, 2, 0, 1))) // other code
        assertFalse(WatchProtocol.isAllowed(WatchProtocol.READ_REQUEST,
            WatchProtocol.timeFrame(LocalDateTime.of(2026, 12, 22, 11, 41))))                    // wrong characteristic
    }

    @Test fun batteryBarsFollowSkuareMapping() {
        assertEquals(BatteryBars.Estimate(1, false), BatteryBars.fromCondition(0x0F))
        assertEquals(BatteryBars.Estimate(2, true), BatteryBars.fromCondition(0x11))
        assertEquals(BatteryBars.Estimate(4, true), BatteryBars.fromCondition(0x13))
        assertEquals(BatteryBars.Estimate(5, true), BatteryBars.fromCondition(0x18))
    }
}
