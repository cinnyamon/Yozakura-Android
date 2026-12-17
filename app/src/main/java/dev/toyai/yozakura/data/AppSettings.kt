package dev.toyai.yozakura.data

import android.content.Context

/**
 * Local preferences: server URL, pinned chats, per-chat read state and the
 * Material You opt-in. Everything here survives app restarts; nothing is
 * server-side.
 */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("yozakura", Context.MODE_PRIVATE)

    var baseUrl: String
        get() = prefs.getString("base_url", "http://10.0.2.2:8000") ?: "http://10.0.2.2:8000"
        set(value) = prefs.edit().putString("base_url", value).apply()

    var dynamicColors: Boolean
        get() = prefs.getBoolean("dynamic_colors", false)
        set(value) = prefs.edit().putBoolean("dynamic_colors", value).apply()

    /** Selected toy family: "classic" or "lovespouse". */
    var deviceId: String
        get() = prefs.getString("device_id", "classic") ?: "classic"
        set(value) = prefs.edit().putString("device_id", value).apply()

    /** LoveSpouse prefix targeting: -1 cycles all families, 0..4 pin one. */
    var lovespousePrefix: Int
        get() = prefs.getInt("lovespouse_prefix", -1)
        set(value) = prefs.edit().putInt("lovespouse_prefix", value).apply()

    /** Keep playback alive in the background (foreground service + wake lock). */
    var backgroundKeepAlive: Boolean
        get() = prefs.getBoolean("bg_keep_alive", false)
        set(value) = prefs.edit().putBoolean("bg_keep_alive", value).apply()

    /** First-launch onboarding walkthrough seen? */
    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(value) = prefs.edit().putBoolean("onboarded", value).apply()

    // ------------------------------------------------------------ pins
    fun pinnedIds(): Set<String> = prefs.getStringSet("pinned_chats", emptySet()) ?: emptySet()

    fun togglePin(chatId: String) {
        val set = pinnedIds().toMutableSet()
        if (!set.remove(chatId)) set.add(chatId)
        prefs.edit().putStringSet("pinned_chats", set).apply()
    }

    // ------------------------------------------------------ read state
    /** Millis of the last time the user opened [chatId]; 0 if never. */
    fun lastOpened(chatId: String): Long = prefs.getLong("opened_$chatId", 0L)

    fun markOpened(chatId: String) {
        prefs.edit().putLong("opened_$chatId", System.currentTimeMillis()).apply()
    }
}