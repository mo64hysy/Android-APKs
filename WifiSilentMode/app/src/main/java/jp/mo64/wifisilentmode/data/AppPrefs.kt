package jp.mo64.wifisilentmode.data

import android.content.Context

enum class ModeAction(val label: String) {
    NORMAL("通知オン（通常モード）"),
    VIBRATE("バイブ"),
    SILENT("ミュート"),
    NONE("切り替え無し")
}

object AppPrefs {
    const val WIFI_CONNECTED = "wifi_connected"
    const val WIFI_DISCONNECTED = "wifi_disconnected"
    const val WIFI_HEADPHONE_CONNECTED = "wifi_headphone_connected"
    const val WIFI_HEADPHONE_DISCONNECTED = "wifi_headphone_disconnected"
    const val NO_WIFI_HEADPHONE_CONNECTED = "no_wifi_headphone_connected"
    const val NO_WIFI_HEADPHONE_DISCONNECTED = "no_wifi_headphone_disconnected"

    val actionKeys = listOf(
        WIFI_CONNECTED,
        WIFI_DISCONNECTED,
        WIFI_HEADPHONE_CONNECTED,
        WIFI_HEADPHONE_DISCONNECTED,
        NO_WIFI_HEADPHONE_CONNECTED,
        NO_WIFI_HEADPHONE_DISCONNECTED
    )

    private const val FILE = "wifi_silent_prefs"
    private fun prefs(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private val defaults = mapOf(
        WIFI_CONNECTED to ModeAction.NORMAL,
        WIFI_DISCONNECTED to ModeAction.VIBRATE,
        WIFI_HEADPHONE_CONNECTED to ModeAction.NONE,
        WIFI_HEADPHONE_DISCONNECTED to ModeAction.NONE,
        NO_WIFI_HEADPHONE_CONNECTED to ModeAction.NORMAL,
        NO_WIFI_HEADPHONE_DISCONNECTED to ModeAction.VIBRATE
    )

    fun ssids(c: Context): Set<String> =
        prefs(c).getStringSet("home_ssids", emptySet())?.toSet() ?: emptySet()

    fun add(c: Context, s: String) {
        prefs(c).edit().putStringSet("home_ssids", ssids(c) + s).apply()
    }

    fun remove(c: Context, s: String) {
        prefs(c).edit().putStringSet("home_ssids", ssids(c) - s).apply()
    }

    fun enabled(c: Context) = prefs(c).getBoolean("enabled", false)
    fun setEnabled(c: Context, v: Boolean) {
        prefs(c).edit().putBoolean("enabled", v).apply()
    }

    fun action(c: Context, key: String): ModeAction {
        val stored = prefs(c).getString("action_$key", null)
        return stored?.let { runCatching { ModeAction.valueOf(it) }.getOrNull() }
            ?: defaults[key] ?: ModeAction.NONE
    }

    fun setAction(c: Context, key: String, action: ModeAction) {
        prefs(c).edit().putString("action_$key", action.name).apply()
    }

    fun allActions(c: Context): Map<String, ModeAction> =
        actionKeys.associateWith { action(c, it) }
}
