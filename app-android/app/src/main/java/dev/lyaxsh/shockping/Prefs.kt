package dev.lyaxsh.shockping

import android.content.Context
import android.content.SharedPreferences
import dev.lyaxsh.shockping.logic.AppRule

/** Small settings store: the paired watch, the chosen apps and night mode. */
class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("shockping", Context.MODE_PRIVATE)

    var watchAddress: String?
        get() = sp.getString("watch_address", null)
        set(v) = sp.edit().putString("watch_address", v).apply()

    var selectedApps: Set<String>
        get() = sp.getStringSet("selected_apps", emptySet())!!.toSet()
        set(v) = sp.edit().putStringSet("selected_apps", v.toSet()).apply()

    var nightMode: Boolean
        get() = sp.getBoolean("night_mode", true)
        set(v) = sp.edit().putBoolean("night_mode", v).apply()

    /** Off by default: when on, ShockPing writes the time once per connection, as Casio's app does. */
    var timeSync: Boolean
        get() = sp.getBoolean("time_sync", false)
        set(v) = sp.edit().putBoolean("time_sync", v).apply()

    var linkWanted: Boolean
        get() = sp.getBoolean("link_wanted", false)
        set(v) = sp.edit().putBoolean("link_wanted", v).apply()

    /** The connection settings block as the watch reported it before "Try always-connected", as hex. */
    var settingsOriginal: String?
        get() = sp.getString("settings_original", null)
        set(v) = sp.edit().putString("settings_original", v).apply()

    /** Steady screen on connect: write byte 4 = 02 on every connect. Off by default. */
    var steadyScreen: Boolean
        get() = sp.getBoolean("steady_screen", false)
        set(v) = sp.edit().putBoolean("steady_screen", v).apply()

    /** Set when the steady screen was switched off while the watch was away: put 06 back on the next connect. */
    var restorePending: Boolean
        get() = sp.getBoolean("restore_pending", false)
        set(v) = sp.edit().putBoolean("restore_pending", v).apply()

    /** Finish the handshake on every connect (settings written back unchanged): steady CNCT with seconds. On by default. */
    var autoHandshake: Boolean
        get() = sp.getBoolean("auto_handshake", true)
        set(v) = sp.edit().putBoolean("auto_handshake", v).apply()

    /** One app's beep pattern and VIP filter. */
    fun rule(pkg: String): AppRule = AppRule.decode(sp.getString("rule_$pkg", null))

    fun setRule(pkg: String, rule: AppRule) = sp.edit().putString("rule_$pkg", rule.encode()).apply()

    /** How many notifications an app has posted since ShockPing got access (app name only), to sort the Apps list. */
    fun seen(pkg: String): Int = sp.getInt("seen_$pkg", 0)

    fun bumpSeen(pkg: String) = sp.edit().putInt("seen_$pkg", seen(pkg) + 1).apply()
}
