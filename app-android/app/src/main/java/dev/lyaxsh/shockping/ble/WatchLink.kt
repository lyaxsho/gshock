package dev.lyaxsh.shockping.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import dev.lyaxsh.shockping.LogBook
import dev.lyaxsh.shockping.Prefs
import dev.lyaxsh.shockping.logic.WatchProtocol
import dev.lyaxsh.shockping.logic.WatchProtocol.hex
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime
import java.util.UUID

/**
 * The one Bluetooth link to the watch.
 *
 * - Connects with autoConnect, so Android reconnects by itself whenever the watch shows up
 *   (a button hold or one of its 4 auto-syncs a day).
 * - Once connected: notifications on for 26eb002d, then a keep-alive read (`28`) once a minute.
 * - beep(): `01 02` to 26eb002d, then `01 00` a moment later.
 * - Every write goes through [write], which refuses anything [WatchProtocol.isAllowed] doesn't list.
 */
@SuppressLint("MissingPermission") // the UI asks for BLUETOOTH_CONNECT before the link starts
object WatchLink {
    enum class State { OFF, WAITING_FOR_WATCH, SETTING_UP, READY, SLEEPING }

    private const val KEEP_ALIVE_MS = 60_000L
    private const val OP_TIMEOUT_MS = 5_000L
    private const val CHIRP_ON_MS = 300L      // 01 02 starts the chirp, 01 00 a moment later resets it
    private const val CHIRP_GAP_MS = 700L     // pause between chirps of one pattern
    private const val RING_GAP_MS = 2_000L    // calls: one chirp every 2 s
    private const val RING_MAX = 15           // hard cap: about 30 s of ringing

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val ops = Mutex()
    private var pending: CompletableDeferred<Int>? = null
    private var gatt: BluetoothGatt? = null
    private var keepAlive: Job? = null
    private var connectedAt: Long = 0

    private val _state = MutableStateFlow(State.OFF)
    val state: StateFlow<State> = _state

    private val _connectedSince = MutableStateFlow<Long?>(null)
    /** When the current link came up (for the live timer on Home), null when not linked. */
    val connectedSince: StateFlow<Long?> = _connectedSince

    private val _lastBeep = MutableStateFlow<Pair<String, Long>?>(null)
    /** The last beep sent: what it was for, and when. */
    val lastBeep: StateFlow<Pair<String, Long>?> = _lastBeep

    private val ringJobs = mutableMapOf<String, Job>()

    private val _lastCharge = MutableStateFlow<Int?>(null)
    /** Raw charge value from the watch-condition reply (byte 1 of `28 …`), not the 1–5 bars. */
    val lastCharge: StateFlow<Int?> = _lastCharge

    /** Whether to write the time once per connection. Set by WatchLinkService from the settings. */
    @Volatile var timeSyncEnabled: () -> Boolean = { false }

    /** Write the phone's time to the watch now (only if connected). */
    fun syncTime(reason: String) {
        if (_state.value != State.READY) return
        scope.launch {
            val frame = WatchProtocol.timeFrame(LocalDateTime.now())
            val ok = write(WatchProtocol.SETTINGS, frame, withResponse = true)
            LogBook.add("Time sync ($reason): ${hex(frame)} ${if (ok) "sent" else "FAILED"}")
        }
    }

    private var settingsReply: CompletableDeferred<ByteArray>? = null

    /** Ask the watch for its connection settings and wait for the reply (null after 5 s). */
    private suspend fun freshSettings(): ByteArray? {
        val wait = CompletableDeferred<ByteArray>().also { settingsReply = it }
        if (!write(WatchProtocol.READ_REQUEST, WatchProtocol.READ_CONNECTION_SETTINGS, withResponse = false)) {
            settingsReply = null
            return null
        }
        val r = withTimeoutOrNull(OP_TIMEOUT_MS) { wait.await() }
        settingsReply = null
        return r
    }

    private fun hexOf(b: ByteArray) = b.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    private fun hexToBytes(s: String?): ByteArray? = s?.let {
        runCatching { it.trim().split(" ").map { h -> h.toInt(16).toByte() }.toByteArray() }.getOrNull()
    }

    /**
     * Plan B for CNCT. [alwaysConnected] true: read the settings fresh, save them, then write them back with only
     * byte 4 06 -> 02. False: read fresh and write byte 4 02 -> 06 (the saved original when nothing else changed).
     * Anything unexpected in the fresh read stops it before any write. Reads back after. True if the watch ends up
     * in the wanted state.
     */
    private suspend fun linkEnd(alwaysConnected: Boolean, quietIfAlready: Boolean = false): Boolean {
        val what = if (alwaysConnected) "Steady screen (02)" else "Restore original (06)"
        val prefs = appContext?.let { Prefs(it) }
        val fresh = freshSettings()
        if (fresh == null) {
            LogBook.add("$what: no settings reply from the watch; nothing written")
            return false
        }
        val wanted = if (alwaysConnected) WatchProtocol.LINK_END_OFF_VALUE else WatchProtocol.LINK_END_ON_VALUE
        if (WatchProtocol.isSettingsFrame(fresh) && (fresh[4].toInt() and 0xFF) == wanted) {
            if (!quietIfAlready) LogBook.add("$what: watch already has byte 4 = %02X; nothing to write".format(wanted))
            return true
        }
        val next = if (alwaysConnected) WatchProtocol.alwaysConnectedFrame(fresh) else WatchProtocol.restoreFrame(fresh)
        if (next == null) {
            LogBook.add("$what: watch reports ${hex(fresh)}, not what this step expects; nothing written")
            return false
        }
        if (alwaysConnected) prefs?.settingsOriginal = hexOf(fresh)
        else hexToBytes(prefs?.settingsOriginal)?.let { saved ->
            if (!next.contentEquals(saved)) LogBook.add("$what: other settings changed since the try (saved ${hex(saved)}); restoring only byte 4")
        }
        val ok = write(WatchProtocol.SETTINGS, next, withResponse = true)
        LogBook.add("$what: ${hex(next)} ${if (ok) "written" else "FAILED"}")
        if (!ok) return false
        delay(500)
        val after = freshSettings() ?: return false
        val stuck = after.contentEquals(next)
        LogBook.add("$what: watch now reports byte 4 = %02X (%s)".format(
            after[4].toInt() and 0xFF, if (stuck) "change stuck" else "NOT what was written"))
        return stuck
    }

    /** Button version of [linkEnd]. [then] runs afterwards (true = done), on the link's own thread. */
    fun setLinkEnd(alwaysConnected: Boolean, then: (Boolean) -> Unit = {}) {
        if (_state.value != State.READY) {
            LogBook.add("${if (alwaysConnected) "Steady screen" else "Restore original"}: watch not connected")
            then(false)
            return
        }
        scope.launch { then(linkEnd(alwaysConnected)) }
    }

    /**
     * "Finish handshake (no change)": read the connection settings and write them back exactly as they are, the
     * write Casio's app makes on every connect. Changes no setting. Tested 2026-12-22 on the GA-B2100: the watch
     * shows OK, then a steady CNCT with a seconds counter instead of a blinking CNCT.
     */
    fun finishHandshake() {
        if (_state.value != State.READY) {
            LogBook.add("Finish handshake: watch not connected")
            return
        }
        scope.launch { handshake("button") }
    }

    private suspend fun handshake(reason: String): Boolean {
        val fresh = freshSettings()
        if (fresh == null || !WatchProtocol.isSettingsFrame(fresh)) {
            LogBook.add("Finish handshake ($reason): no settings reply from the watch; nothing written")
            return false
        }
        val ok = write(WatchProtocol.SETTINGS, fresh.copyOf(), withResponse = true)
        LogBook.add("Finish handshake ($reason, no change): ${hex(fresh)} ${if (ok) "written back" else "FAILED"}")
        return ok
    }

    private var appContext: Context? = null
    private var address: String? = null

    /** Read-only: asks the watch for its connection settings (`11`); the reply shows in the log. */
    fun readConnectionSettings() {
        if (_state.value != State.READY) {
            LogBook.add("Read settings: watch not connected")
            return
        }
        scope.launch {
            val ok = write(WatchProtocol.READ_REQUEST, WatchProtocol.READ_CONNECTION_SETTINGS, withResponse = false)
            LogBook.add("Read connection settings request ${if (ok) "sent" else "FAILED"}")
        }
    }

    /**
     * Start the link to [address]. [fast] tries a direct connection first, which catches the watch's
     * short CNCT window quickly; if that fails, the link falls back to Android's background reconnect.
     */
    fun start(context: Context, address: String, fast: Boolean = true) {
        appContext = context.applicationContext
        this.address = address.uppercase()
        val s = _state.value
        if (gatt != null && (s == State.READY || s == State.SETTING_UP)) return
        if (gatt != null && s == State.WAITING_FOR_WATCH && !fast) return
        open(autoConnect = !fast)
    }

    /** A fresh GATT client every time: a reused one can be stale after a drop or a force-stop. */
    private fun open(autoConnect: Boolean) {
        val ctx = appContext ?: return
        val addr = address ?: return
        gatt?.close()
        gatt = null
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null || !adapter.isEnabled) {
            _state.value = State.OFF
            LogBook.add("Bluetooth is off; link not started")
            return
        }
        val device = adapter.getRemoteDevice(addr)
        _state.value = State.WAITING_FOR_WATCH
        gatt = device.connectGatt(ctx, autoConnect, callback, BluetoothDevice.TRANSPORT_LE)
        LogBook.add(
            if (autoConnect) "Waiting for the watch in the background (button hold or auto-sync)"
            else "Connecting now (hold the watch button until CNCT if it isn't already)"
        )
    }

    /** Drop the link but keep it ready to re-arm (night mode). */
    fun sleep() {
        if (_state.value == State.SLEEPING || gatt == null) return
        _state.value = State.SLEEPING
        keepAlive?.cancel()
        gatt?.disconnect()
        LogBook.add("Night mode: link dropped until morning")
    }

    /** Clean disconnect: the watch gets a proper "goodbye" before the client is closed. */
    fun stop() {
        keepAlive?.cancel()
        val g = gatt ?: run { _state.value = State.OFF; return }
        val wasLinked = _state.value == State.READY || _state.value == State.SETTING_UP
        _state.value = State.OFF
        g.disconnect()
        scope.launch {
            delay(if (wasLinked) 1_000 else 0)
            if (gatt === g) {
                g.close()
                gatt = null
            }
        }
        LogBook.add("Disconnected by you")
    }

    /** One chirp: `01 02`, then `01 00`. The off write always goes out, even if the pattern is cancelled. */
    private suspend fun chirp(): Boolean {
        val on = write(WatchProtocol.SETTINGS, WatchProtocol.FIND_ME_ON, withResponse = true)
        try {
            delay(CHIRP_ON_MS)
        } finally {
            if (on) withContext(NonCancellable) { write(WatchProtocol.SETTINGS, WatchProtocol.FIND_ME_OFF, withResponse = true) }
        }
        return on
    }

    /** Beep the watch [chirps] times (1-3). Returns false if it isn't connected right now. */
    fun beep(reason: String, chirps: Int = 1): Boolean {
        if (_state.value != State.READY) {
            LogBook.add("Missed beep ($reason): watch not connected")
            return false
        }
        val n = chirps.coerceIn(1, 3)
        scope.launch {
            var sent = 0
            for (i in 0 until n) {
                if (!chirp()) break
                sent++
                if (i < n - 1) delay(CHIRP_GAP_MS)
            }
            LogBook.add("Beep ($reason): $sent of $n chirp${if (n > 1) "s" else ""} sent")
            if (sent > 0) _lastBeep.value = reason to System.currentTimeMillis()
        }
        return true
    }

    /** Calls: a chirp every 2 s until [stopRing] with the same [key], at most 15 chirps. */
    fun ring(key: String, reason: String): Boolean {
        if (_state.value != State.READY) {
            LogBook.add("Missed ring ($reason): watch not connected")
            return false
        }
        synchronized(ringJobs) {
            if (ringJobs[key]?.isActive == true) return true
            val job = scope.launch {
                LogBook.add("Ring ($reason): started")
                _lastBeep.value = "$reason (call)" to System.currentTimeMillis()
                var n = 0
                while (n < RING_MAX) {
                    if (!chirp()) break
                    n++
                    delay(RING_GAP_MS)
                }
                LogBook.add("Ring ($reason): stopped after $n chirps${if (n >= RING_MAX) " (30 s cap)" else ""}")
            }
            ringJobs[key] = job
            job.invokeOnCompletion { synchronized(ringJobs) { if (ringJobs[key] === job) ringJobs.remove(key) } }
        }
        return true
    }

    fun stopRing(key: String) {
        val job = synchronized(ringJobs) { ringJobs.remove(key) } ?: return
        if (job.isActive) {
            job.cancel()
            LogBook.add("Ring stopped: the call was answered or ended")
        }
    }

    // ---- GATT plumbing: one operation at a time, each waits for its callback ----

    private suspend fun write(uuid: UUID, value: ByteArray, withResponse: Boolean): Boolean {
        if (!WatchProtocol.isAllowed(uuid, value)) {
            LogBook.add("REFUSED write ${hex(value)} to $uuid")
            return false
        }
        return ops.withLock {
            if (_state.value != State.READY) return@withLock false // only on a confirmed, set-up link
            val g = gatt ?: return@withLock false
            val ch = g.getService(WatchProtocol.SERVICE)?.getCharacteristic(uuid) ?: return@withLock false
            val type = if (withResponse) BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            val done = CompletableDeferred<Int>().also { pending = it }
            val rc = g.writeCharacteristic(ch, value, type)
            if (rc != BluetoothStatusCodes.SUCCESS) {
                pending = null
                LogBook.add("Write ${hex(value)} not queued (code $rc)")
                return@withLock false
            }
            val status = withTimeoutOrNull(OP_TIMEOUT_MS) { done.await() }
            pending = null
            status == BluetoothGatt.GATT_SUCCESS
        }
    }

    private suspend fun enableNotifications(): Boolean = ops.withLock {
        val g = gatt ?: return@withLock false
        val ch = g.getService(WatchProtocol.SERVICE)?.getCharacteristic(WatchProtocol.SETTINGS)
            ?: return@withLock false
        g.setCharacteristicNotification(ch, true)
        val cccd = ch.getDescriptor(WatchProtocol.CCCD) ?: return@withLock false
        val done = CompletableDeferred<Int>().also { pending = it }
        val rc = g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
        if (rc != BluetoothStatusCodes.SUCCESS) {
            pending = null
            return@withLock false
        }
        val status = withTimeoutOrNull(OP_TIMEOUT_MS) { done.await() }
        pending = null
        status == BluetoothGatt.GATT_SUCCESS
    }

    private fun setUp() = scope.launch {
        val g = gatt ?: return@launch
        if (g.getService(WatchProtocol.SERVICE)?.getCharacteristic(WatchProtocol.SETTINGS) == null) {
            LogBook.add("Casio service not found on this device; doing nothing")
            return@launch
        }
        if (!enableNotifications()) LogBook.add("Could not switch on watch answers (beeps may still work)")
        _state.value = State.READY
        LogBook.add("READY: beeps go through now")
        if (timeSyncEnabled()) syncTime("on connect")
        appContext?.let { Prefs(it) }?.let { prefs ->
            // The byte 4 = 02 switch is gone: the no-change handshake gives the same screen. Put 06 back if it was on.
            if (prefs.steadyScreen) {
                prefs.steadyScreen = false
                prefs.restorePending = true
            }
            if (prefs.restorePending) {
                if (linkEnd(alwaysConnected = false, quietIfAlready = true)) prefs.restorePending = false
            }
            if (prefs.autoHandshake) handshake("on connect")
        }
        keepAlive?.cancel()
        keepAlive = scope.launch {
            while (isActive && _state.value == State.READY) {
                write(WatchProtocol.READ_REQUEST, WatchProtocol.KEEP_ALIVE, withResponse = false)
                delay(KEEP_ALIVE_MS)
            }
        }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (g !== gatt) { g.close(); return } // a late callback from an old, replaced client
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    connectedAt = System.currentTimeMillis()
                    _connectedSince.value = connectedAt
                    LogBook.add("Connected (status $status)")
                    if (_state.value == State.SLEEPING) {
                        g.disconnect()
                        return
                    }
                    _state.value = State.SETTING_UP
                    scope.launch {
                        delay(600) // bonded devices often need a moment before discovery works
                        if (gatt === g) g.discoverServices()
                    }
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    keepAlive?.cancel()
                    _connectedSince.value = null
                    WatchProtocol.lastSettingsRead = null
                    pending?.complete(-1)
                    if (connectedAt > 0) {
                        val mins = (System.currentTimeMillis() - connectedAt) / 60_000
                        LogBook.add("Dropped after $mins min (status $status), last charge value ${_lastCharge.value ?: "?"}")
                    } else if (_state.value == State.WAITING_FOR_WATCH) {
                        LogBook.add("Watch not found yet (status $status); waiting in the background")
                    }
                    connectedAt = 0
                    if (_state.value == State.SLEEPING || _state.value == State.OFF) {
                        if (_state.value == State.OFF && gatt === g) { g.close(); gatt = null }
                        return
                    }
                    // Fresh client in background mode: Android reconnects when the watch shows up again.
                    scope.launch { open(autoConnect = true) }
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) setUp() else LogBook.add("Service discovery failed ($status)")
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            pending?.complete(status)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            pending?.complete(status)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            if (value.isNotEmpty() && (value[0].toInt() and 0xFF) == WatchProtocol.CONDITION_CODE && value.size > 1) {
                _lastCharge.value = value[1].toInt() and 0xFF
                return // once a minute; only the drop line logs it, to keep the log readable
            }
            if (WatchProtocol.isSettingsFrame(value)) {
                WatchProtocol.lastSettingsRead = value.copyOf()
                settingsReply?.complete(value.copyOf())
            }
            LogBook.add("Watch: ${hex(value)} (${WatchProtocol.describe(value)})")
        }
    }
}
