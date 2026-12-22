package dev.lyaxsh.shockping

import dev.lyaxsh.shockping.logic.BeepPolicy
import dev.lyaxsh.shockping.logic.BeepPolicy.Verdict
import dev.lyaxsh.shockping.logic.NightWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class BeepPolicyTest {
    private val apps = setOf("com.whatsapp")

    @Test fun selectedAppBeepsThenTheSpamCapHolds() {
        val p = BeepPolicy(minGapMillis = 10_000)
        assertEquals(Verdict.BEEP, p.decide("com.whatsapp", apps, false, 0, false))
        assertEquals(Verdict.TOO_SOON, p.decide("com.whatsapp", apps, false, 9_999, false))
        assertEquals(Verdict.BEEP, p.decide("com.whatsapp", apps, false, 10_000, false))
    }

    @Test fun otherAppsOngoingAndNightDoNotBeep() {
        val p = BeepPolicy()
        assertEquals(Verdict.NOT_SELECTED, p.decide("com.spam", apps, false, 0, false))
        assertEquals(Verdict.ONGOING, p.decide("com.whatsapp", apps, true, 0, false))
        assertEquals(Verdict.NIGHT, p.decide("com.whatsapp", apps, false, 0, true))
        // none of those used up the spam cap
        assertEquals(Verdict.BEEP, p.decide("com.whatsapp", apps, false, 1, false))
    }

    @Test fun nightWindowCrossesMidnight() {
        val n = NightWindow.DEFAULT
        assertTrue(n.contains(LocalTime.of(23, 0)))
        assertTrue(n.contains(LocalTime.of(2, 0)))
        assertTrue(n.contains(LocalTime.of(6, 24)))
        assertFalse(n.contains(LocalTime.of(6, 25)))
        assertFalse(n.contains(LocalTime.of(12, 0)))
        assertFalse(n.contains(LocalTime.of(22, 59)))
    }

    @Test fun dayWindowWorksToo() {
        val n = NightWindow(LocalTime.of(1, 0), LocalTime.of(5, 0))
        assertTrue(n.contains(LocalTime.of(3, 0)))
        assertFalse(n.contains(LocalTime.of(5, 0)))
    }
}
