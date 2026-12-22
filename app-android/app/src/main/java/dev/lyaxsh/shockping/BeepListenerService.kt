package dev.lyaxsh.shockping

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.lyaxsh.shockping.ble.WatchLink
import dev.lyaxsh.shockping.logic.BeepPattern
import dev.lyaxsh.shockping.logic.BeepPolicy
import dev.lyaxsh.shockping.logic.NightWindow
import java.time.LocalTime

/**
 * Turns a notification from a chosen app into a watch beep, in that app's pattern.
 * With an app's VIP filter on, the title and text are checked against its names and words, here on the phone.
 * They are never saved, sent anywhere or written to the log.
 */
class BeepListenerService : NotificationListenerService() {
    private val policy = BeepPolicy(minGapMillis = 10_000)

    override fun onListenerConnected() {
        LogBook.init(this)
        LogBook.add("Notification access on")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val prefs = Prefs(this)
        if (!sbn.isOngoing) prefs.bumpSeen(sbn.packageName)
        if (sbn.packageName !in prefs.selectedApps) return
        val n = sbn.notification
        val incomingCall = isIncomingCall(n)
        // A ringing call that turns into an ongoing call (answered) stops the ring.
        if (!incomingCall && n.category == Notification.CATEGORY_CALL) WatchLink.stopRing(sbn.key)

        val ongoingOrSummary = sbn.isOngoing ||
            (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0 ||
            (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        val night = prefs.nightMode && NightWindow.DEFAULT.contains(LocalTime.now())
        val rule = prefs.rule(sbn.packageName)
        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)
            ?: extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT)
        val vipPasses = rule.passes(title, text)

        val verdict = policy.decide(
            sbn.packageName, prefs.selectedApps, ongoingOrSummary, System.currentTimeMillis(), night,
            isIncomingCall = incomingCall, vipPasses = vipPasses,
        )
        val label = appLabel(sbn.packageName)
        when (verdict) {
            BeepPolicy.Verdict.BEEP -> {
                if (WatchLink.state.value == WatchLink.State.OFF && prefs.linkWanted) {
                    runCatching { WatchLinkService.start(this, fast = false) }
                }
                if (incomingCall || rule.pattern == BeepPattern.RING && n.category == Notification.CATEGORY_CALL) {
                    WatchLink.ring(sbn.key, label)
                } else {
                    val chirps = if (rule.pattern == BeepPattern.RING) 1 else rule.pattern.chirps
                    WatchLink.beep(label, chirps)
                }
            }
            BeepPolicy.Verdict.NOT_VIP -> LogBook.add("Skipped ($label): not from a VIP name or word")
            else -> Unit
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        WatchLink.stopRing(sbn.key)
    }

    /** A ringing call: call category with a full-screen ring screen (an answered call has none). */
    private fun isIncomingCall(n: Notification): Boolean =
        n.category == Notification.CATEGORY_CALL && n.fullScreenIntent != null

    private fun appLabel(pkg: String): String = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)
}
