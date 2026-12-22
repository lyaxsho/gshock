package dev.lyaxsh.shockping

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.lyaxsh.shockping.ble.WatchLink
import dev.lyaxsh.shockping.logic.BeepPolicy
import dev.lyaxsh.shockping.logic.NightWindow
import java.time.LocalTime

/** Turns a notification from a chosen app into one watch beep. Reads only the app name, never the message. */
class BeepListenerService : NotificationListenerService() {
    private val policy = BeepPolicy(minGapMillis = 10_000)

    override fun onListenerConnected() {
        LogBook.init(this)
        LogBook.add("Notification access on")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val prefs = Prefs(this)
        val n = sbn.notification
        val ongoingOrSummary = sbn.isOngoing ||
            (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0 ||
            (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        val night = prefs.nightMode && NightWindow.DEFAULT.contains(LocalTime.now())
        val verdict = policy.decide(
            sbn.packageName, prefs.selectedApps, ongoingOrSummary, System.currentTimeMillis(), night,
        )
        if (verdict == BeepPolicy.Verdict.BEEP) {
            if (WatchLink.state.value == WatchLink.State.OFF && prefs.linkWanted) {
                runCatching { WatchLinkService.start(this, fast = false) }
            }
            WatchLink.beep(appLabel(sbn.packageName))
        }
    }

    private fun appLabel(pkg: String): String = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)
}
