package dev.lyaxsh.shockping

import android.content.Context
import android.content.SharedPreferences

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
}
