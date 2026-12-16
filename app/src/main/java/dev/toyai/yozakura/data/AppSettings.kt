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