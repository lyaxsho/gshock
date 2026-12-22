package dev.lyaxsh.shockping

import android.Manifest
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import dev.lyaxsh.shockping.ble.WatchLink
import dev.lyaxsh.shockping.logic.WatchProtocol
import dev.lyaxsh.shockping.ui.ShockPingApp
import java.util.regex.Pattern

class MainActivity : ComponentActivity() {
    private lateinit var prefs: Prefs
    val listenerOn = mutableStateOf(false)
    val watchAddress = mutableStateOf<String?>(null)

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    private val pairing = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        LogBook.init(this)
        prefs = Prefs(this)
        restoreAssociation()
        askPermissions()
        // After a force-stop or a reboot nothing is running: bring the link back if it was meant to be on.
        if (prefs.linkWanted && prefs.watchAddress != null) WatchLinkService.start(this, fast = true)
        setContent { ShockPingApp(this, prefs) }
    }

    override fun onResume() {
        super.onResume()
        listenerOn.value = isListenerEnabled()
        watchAddress.value = prefs.watchAddress
    }

    private fun askPermissions() {
        val needed = listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.POST_NOTIFICATIONS)
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isNotEmpty()) permissions.launch(needed.toTypedArray())
    }

    private fun restoreAssociation() {
        if (prefs.watchAddress != null) return
        val cdm = getSystemService(CompanionDeviceManager::class.java)
        cdm.myAssociations.firstOrNull()?.deviceMacAddress?.toString()?.uppercase()?.let {
            prefs.watchAddress = it
        }
    }

    /**
     * Companion pairing: Android shows its own "pick your watch" sheet. Hold the watch button until CNCT first.
     * Only for a first pairing or a change of watch: old pairings are removed first, so prompts don't pile up.
     * This is phone-side only; nothing is written to the watch.
     */
    fun pairWatch() {
        // Put the old watch's setting back (byte 4 = 06) before letting go of it.
        if (prefs.steadyScreen) {
            prefs.steadyScreen = false
            if (WatchLink.state.value == WatchLink.State.READY) {
                WatchLink.setLinkEnd(false) { ok ->
                    if (!ok) prefs.restorePending = true
                    runOnUiThread { startPairing() }
                }
                return
            }
            prefs.restorePending = true
        }
        startPairing()
    }

    private fun startPairing() {
        val cdm = getSystemService(CompanionDeviceManager::class.java)
        setLink(false)
        cdm.myAssociations.forEach { runCatching { cdm.disassociate(it.id) } }
        prefs.watchAddress = null
        watchAddress.value = null
        val filter = BluetoothLeDeviceFilter.Builder()
            .setNamePattern(Pattern.compile(Pattern.quote(WatchProtocol.WATCH_NAME_PREFIX) + ".*"))
            .build()
        val request = AssociationRequest.Builder()
            .addDeviceFilter(filter)
            .setSingleDevice(false)
            .build()
        cdm.associate(request, mainExecutor, object : CompanionDeviceManager.Callback() {
            override fun onAssociationPending(intentSender: IntentSender) {
                pairing.launch(IntentSenderRequest.Builder(intentSender).build())
            }

            override fun onAssociationCreated(associationInfo: AssociationInfo) {
                val mac = associationInfo.deviceMacAddress?.toString()?.uppercase()
                prefs.watchAddress = mac
                watchAddress.value = mac
                LogBook.add("Paired with watch $mac")
            }

            override fun onFailure(error: CharSequence?) {
                LogBook.add("Pairing failed: ${error ?: "no watch picked"}")
            }
        })
    }

    fun openNotificationAccess() {
        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    fun setLink(on: Boolean) {
        prefs.linkWanted = on
        if (on) WatchLinkService.start(this) else WatchLinkService.stop(this)
    }

    /** Connect right away (hold the watch button until CNCT first). */
    fun connectNow() {
        prefs.linkWanted = true
        WatchLinkService.start(this, fast = true)
    }

    fun testBeep() {
        WatchLink.beep("test button")
    }

    private fun isListenerEnabled(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(this, BeepListenerService::class.java).flattenToString()
        return enabled.split(":").any { it == me }
    }
}
