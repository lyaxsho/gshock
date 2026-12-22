package dev.lyaxsh.shockping

import dev.lyaxsh.shockping.logic.AppRule
import dev.lyaxsh.shockping.logic.BeepPattern
import dev.lyaxsh.shockping.logic.BeepPolicy
import dev.lyaxsh.shockping.logic.BeepPolicy.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppRuleTest {
    @Test fun roundTrip() {
        val r = AppRule(BeepPattern.TWO, true, listOf("Mom", "urgent"))
        assertEquals(r, AppRule.decode(r.encode()))
        assertEquals(AppRule(), AppRule.decode(null))
        assertEquals(AppRule(), AppRule.decode("garbage"))
        assertEquals(listOf("Mom", "urgent", "Riya"), AppRule.parseKeywords("Mom, urgent ,  Riya,,Mom"))
    }

    @Test fun vipFilter() {
        val off = AppRule()
        assertTrue(off.passes("Group chat", "lol"))
        val vip = AppRule(BeepPattern.ONE, true, listOf("mom", "urgent"))
        assertTrue(vip.passes("Mom", "dinner?"))
        assertTrue(vip.passes("Project group", "URGENT: submit by 5"))
        assertFalse(vip.passes("Project group", "lol"))
        assertFalse(vip.passes(null, null))
        // VIP only with no names: nothing gets through
        assertFalse(AppRule(BeepPattern.ONE, true, emptyList()).passes("Mom", "hi"))
    }

    @Test fun callsSkipTheSpamCapAndOngoingRule() {
        val p = BeepPolicy(minGapMillis = 10_000)
        val apps = setOf("com.whatsapp")
        assertEquals(Verdict.BEEP, p.decide("com.whatsapp", apps, false, 0, false))
        assertEquals(Verdict.BEEP, p.decide("com.whatsapp", apps, true, 1_000, false, isIncomingCall = true))
        assertEquals(Verdict.NIGHT, p.decide("com.whatsapp", apps, true, 2_000, true, isIncomingCall = true))
        assertEquals(Verdict.NOT_VIP, p.decide("com.whatsapp", apps, false, 20_000, false, vipPasses = false))
        // a filtered-out message doesn't use up the spam cap
        assertEquals(Verdict.BEEP, p.decide("com.whatsapp", apps, false, 20_001, false))
    }
}
