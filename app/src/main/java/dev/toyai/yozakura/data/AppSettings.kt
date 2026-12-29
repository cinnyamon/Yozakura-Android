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

    /** Shared secret for the Yozakura backend (TOY_API_TOKEN); "" = none.
     *  Stored Keystore-encrypted; see [Secrets]. */
    var apiToken: String
        get() = readSecret("api_token") ?: ""
        set(value) = writeSecret("api_token", value.trim())

    /**
     * "server" = talk to a Yozakura backend (chats live there), "direct" =
     * talk to an OpenAI-compatible model server (LM Studio, llama-server)
     * and keep chats on this phone. Default keeps existing installs working.
     */
    var connectionMode: String
        get() = prefs.getString("connection_mode", "server") ?: "server"
        set(value) = prefs.edit().putString("connection_mode", value).apply()

    /** Model server URL used in direct mode (no /v1 suffix needed). Doubles as the custom URL. */
    var modelServerUrl: String
        get() = prefs.getString("model_server_url", "http://10.0.2.2:1234/v1")
            ?: "http://10.0.2.2:1234/v1"
        set(value) = prefs.edit().putString("model_server_url", value).apply()

    /**
     * Which direct-mode backend the app talks to: "lmstudio", "llamacpp" or
     * "custom". Each preset remembers its own address so switching never
     * requires retyping an IP.
     */
    var modelBackend: String
        get() = prefs.getString("model_backend", null)?.takeIf { it.isNotBlank() }
            ?: "lmstudio"
        set(value) = prefs.edit().putString("model_backend", value).apply()

    /** Saved LM Studio address (OpenAI-compatible, port 1234 by default). */
    var lmStudioUrl: String
        get() = prefs.getString("lm_studio_url", "http://10.0.2.2:1234/v1")
            ?: "http://10.0.2.2:1234/v1"
        set(value) = prefs.edit().putString("lm_studio_url", value).apply()

    /** Saved llama.cpp server address (port 8080 by default). */
    var llamaCppUrl: String
        get() = prefs.getString("llama_cpp_url", "http://10.0.2.2:8080/v1")
            ?: "http://10.0.2.2:8080/v1"
        set(value) = prefs.edit().putString("llama_cpp_url", value).apply()

    /** The address the direct engine should use for the selected backend. */
    val activeModelUrl: String
        get() = when (modelBackend) {
            "llamacpp" -> llamaCppUrl
            "custom" -> modelServerUrl
            else -> lmStudioUrl
        }

    /** Show the floating pause/pattern control over other apps when backgrounded. */
    var overlayEnabled: Boolean
        get() = prefs.getBoolean("overlay_enabled", false)
        set(value) = prefs.edit().putBoolean("overlay_enabled", value).apply()

    // ------------------------------------------------------ floating window
    /** Accent for the floating card: "theme", "blossom", "jade", "moon" or "lantern". */
    var floatingAccent: String
        get() = prefs.getString("floating_accent", "theme") ?: "theme"
        set(value) = prefs.edit().putString("floating_accent", value).apply()

    /** Card width: "small" (1/4), "medium" (1/3) or "large" (2/5). */
    var floatingSize: String
        get() = prefs.getString("floating_size", "medium") ?: "medium"
        set(value) = prefs.edit().putString("floating_size", value).apply()

    /** Pause button position: "top_start", "top_end", "bottom_start" or "bottom_end". */
    var floatingPausePos: String
        get() = prefs.getString("floating_pause_pos", "top_end") ?: "top_end"
        set(value) = prefs.edit().putString("floating_pause_pos", value).apply()

    /** Draw the live waveform/playhead inside the floating card. */
    var floatingShowWave: Boolean
        get() = prefs.getBoolean("floating_show_wave", true)
        set(value) = prefs.edit().putBoolean("floating_show_wave", value).apply()

    /** Quick action keys shown in the floating card (built-ins and "p:<id>"). */
    var floatingButtons: Set<String>
        get() = prefs.getStringSet("floating_buttons", emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet("floating_buttons", value).apply()

    var dynamicColors: Boolean
        get() = prefs.getBoolean("dynamic_colors", false)
        set(value) = prefs.edit().putBoolean("dynamic_colors", value).apply()

    /**
     * Selected toy: "lovespouse" or "muse:<barcode>". The retired "classic"
     * value migrates to LoveSpouse; the profile itself stays resolvable for
     * old saves and friend-shared devices.
     */
    var deviceId: String
        get() = prefs.getString("device_id", "lovespouse")
            ?.takeIf { it != "classic" } ?: "lovespouse"
        set(value) = prefs.edit().putString("device_id", value).apply()

    /** Jump chats to the newest message when the keyboard opens. */
    var chatScrollOnKeyboard: Boolean
        get() = prefs.getBoolean("chat_scroll_on_keyboard", true)
        set(value) = prefs.edit().putBoolean("chat_scroll_on_keyboard", value).apply()

    /** LoveSpouse prefix targeting: -1 cycles all families, 0..6 pin one. */
    var lovespousePrefix: Int
        get() = prefs.getInt("lovespouse_prefix", -1)
        set(value) = prefs.edit().putInt("lovespouse_prefix", value).apply()

    /** Radio transport for toy commands: "rf" (default) or "gatt". */
    var toyTransport: String
        get() = prefs.getString("toy_transport", "rf") ?: "rf"
        set(value) = prefs.edit().putString("toy_transport", value).apply()

    /** Catalog devices the user hearted; they float to the top of the Device page. */
    var favoriteDevices: Set<String>
        get() = prefs.getStringSet("favorite_devices", emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet("favorite_devices", value).apply()

    /** Recently used device ids, newest first (comma-joined, capped at 8). */
    var recentDevices: List<String>
        get() = (prefs.getString("recent_devices", "") ?: "")
            .split(',').filter { it.isNotBlank() }
        set(value) = prefs.edit()
            .putString("recent_devices", value.take(8).joinToString(","))
            .apply()

    /** Keep playback alive in the background (foreground service + wake lock). */
    var backgroundKeepAlive: Boolean
        get() = prefs.getBoolean("bg_keep_alive", false)
        set(value) = prefs.edit().putBoolean("bg_keep_alive", value).apply()

    /** First-launch onboarding walkthrough seen? */
    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(value) = prefs.edit().putBoolean("onboarded", value).apply()

    // ------------------------------------------------------ friends relay
    /** Relay service for the friends experiment (private fork only). */
    var relayUrl: String
        get() = prefs.getString("relay_url", "https://yozakura.beamwatch.party")
            ?: "https://yozakura.beamwatch.party"
        set(value) = prefs.edit().putString("relay_url", value).apply()

    var relayToken: String?
        get() = readSecret("relay_token")
        set(value) = writeSecret("relay_token", value ?: "")

    // ------------------------------------------------------ secret storage
    // Secrets live under a "<name>_enc" key as a Keystore-encrypted blob.
    // An older plaintext "<name>" key is still readable (one-time migration
    // happens on the next write) and an undecryptable blob falls back to it.

    private fun readSecret(name: String): String? {
        prefs.getString("${name}_enc", null)?.let { enc ->
            Secrets.decrypt(enc)?.let { return it }
        }
        return prefs.getString(name, null)
    }

    private fun writeSecret(name: String, value: String) {
        val editor = prefs.edit()
        if (value.isEmpty()) {
            editor.remove("${name}_enc").remove(name)
        } else {
            val enc = Secrets.encrypt(value)
            if (enc != null) editor.putString("${name}_enc", enc).remove(name)
            else editor.putString(name, value) // Keystore unavailable: keep working
        }
        editor.apply()
    }

    var relayUsername: String?
        get() = prefs.getString("relay_username", null)
        set(value) = prefs.edit().apply {
            if (value == null) remove("relay_username") else putString("relay_username", value)
        }.apply()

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