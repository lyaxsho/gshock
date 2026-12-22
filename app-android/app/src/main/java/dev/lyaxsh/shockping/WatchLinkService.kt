package dev.lyaxsh.shockping

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import dev.lyaxsh.shockping.ble.WatchLink
import dev.lyaxsh.shockping.logic.NightWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalTime

/**
 * Foreground service that keeps the watch link alive in the background and runs night mode.
 * The companion-device pairing lets Android start it from the background.
 */
class WatchLinkService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        LogBook.init(this)
        WatchLink.timeSyncEnabled = { Prefs(this).timeSync }
        createChannel()
        ServiceCompat.startForeground(
            this, NOTIF_ID, buildNotification(WatchLink.State.WAITING_FOR_WATCH),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        scope.launch {
            WatchLink.state.collectLatest { s ->
                getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(s))
            }
        }
        scope.launch { nightLoop() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = Prefs(this)
        val address = prefs.watchAddress
        if (address == null) {
            LogBook.add("No watch paired yet; pair it on the Home screen")
            stopSelf()
            return START_NOT_STICKY
        }
        if (!(prefs.nightMode && NightWindow.DEFAULT.contains(LocalTime.now()))) {
            WatchLink.start(this, address, fast = intent?.getBooleanExtra(EXTRA_FAST, true) ?: true)
        }
        return START_STICKY
    }

    private suspend fun nightLoop() {
        val prefs = Prefs(this)
        while (scope.isActive) {
            val address = prefs.watchAddress
            val night = prefs.nightMode && NightWindow.DEFAULT.contains(LocalTime.now())
            if (address != null) {
                if (night && WatchLink.state.value != WatchLink.State.SLEEPING) WatchLink.sleep()
                if (!night && (WatchLink.state.value == WatchLink.State.SLEEPING || WatchLink.state.value == WatchLink.State.OFF)) {
                    WatchLink.start(this, address, fast = false)
                }
            }
            delay(60_000)
        }
    }

    override fun onDestroy() {
        WatchLink.stop()
        scope.cancel()
        LogBook.add("Link service stopped")
        super.onDestroy()
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Watch link", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotification(s: WatchLink.State): Notification {
        val text = when (s) {
            WatchLink.State.READY -> "Connected. Beeps go to your watch."
            WatchLink.State.SETTING_UP -> "Connecting…"
            WatchLink.State.WAITING_FOR_WATCH -> "Waiting for the watch (button hold or auto-sync)"
            WatchLink.State.SLEEPING -> "Night mode. Back at 6:25 AM."
            WatchLink.State.OFF -> "Off"
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("ShockPing")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(open)
            .build()
    }

    companion object {
        private const val CHANNEL = "link"
        private const val NOTIF_ID = 1
        private const val EXTRA_FAST = "fast"

        fun start(context: Context, fast: Boolean = true) {
            context.startForegroundService(
                Intent(context, WatchLinkService::class.java).putExtra(EXTRA_FAST, fast)
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WatchLinkService::class.java))
        }
    }
}
