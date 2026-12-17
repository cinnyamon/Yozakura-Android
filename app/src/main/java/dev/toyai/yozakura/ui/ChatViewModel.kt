package dev.toyai.yozakura.ui

import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.toyai.yozakura.data.ApiClient
import dev.toyai.yozakura.data.AppSettings
import dev.toyai.yozakura.data.CharacterInfo
import dev.toyai.yozakura.data.ChatInfo
import dev.toyai.yozakura.data.Message
import dev.toyai.yozakura.data.PatternLibrary
import dev.toyai.yozakura.data.SavedPattern
import dev.toyai.yozakura.data.ToyBle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One ApiClient for the whole app; baseUrl is re-applied from settings at startup. */
object ServiceLocator {
    val api = ApiClient()
}

class ChatViewModel(app: android.app.Application) : AndroidViewModel(app) {

    val settings = AppSettings(app)
    private val api get() = ServiceLocator.api
    val patterns = PatternLibrary(app)

    // ------------------------------------------------------------- chat state
    val chats = MutableStateFlow<List<ChatInfo>>(emptyList())
    private val messagesByChat = mutableMapOf<String, MutableList<Message>>()
    val messagesVersion = MutableStateFlow(0)          // bump to notify screens
    val streamingChat = MutableStateFlow<String?>(null)
    val error = MutableStateFlow<String?>(null)
    val characters = MutableStateFlow<List<CharacterInfo>>(emptyList())
    val health = MutableStateFlow<String?>(null)       // model info or null

    /** Material You toggle; observable so the theme reacts live. */
    val dynamicColors = MutableStateFlow(false)

    /** Selected toy family; observable so the Room re-renders its controls. */
    val deviceId = MutableStateFlow("classic")

    /** LoveSpouse prefix targeting: -1 cycles all families, 0..4 pin one. */
    val lovespousePrefix = MutableStateFlow(-1)

    /**
     * The last fired motor action, kept until something stops it. Lives here,
     * not on the Room screen, so navigating away and back never loses the
     * running status.
     */
    val runningAction = MutableStateFlow<String?>(null)

    /** Pinned chat ids; observable so the list re-sorts instantly. */
    val pinned = MutableStateFlow<Set<String>>(emptySet())

    /** Bumped whenever a chat is opened, so unread dots clear. */
    val readVersion = MutableStateFlow(0)

    /**
     * Background playback opt-in. When on, a foreground service holds a wake
     * lock so pattern playback and BLE pulses survive leaving the app.
     */
    fun setBackgroundKeepAlive(on: Boolean) {
        settings.backgroundKeepAlive = on
        val app = getApplication<android.app.Application>()
        val intent = android.content.Intent(app, dev.toyai.yozakura.data.KeepAliveService::class.java)
        if (on) app.startForegroundService(intent) else app.stopService(intent)
    }

    fun setDynamicColors(on: Boolean) {
        settings.dynamicColors = on
        dynamicColors.value = on
    }

    fun setDevice(id: String) {
        settings.deviceId = id
        deviceId.value = id
    }

    fun setLovespousePrefix(index: Int) {
        settings.lovespousePrefix = index
        lovespousePrefix.value = index
        dev.toyai.yozakura.data.ToyBle.lovespousePrefix = index
    }

    fun togglePin(chatId: String) {
        settings.togglePin(chatId)
        pinned.value = settings.pinnedIds()
    }

    fun markChatOpened(chatId: String) {
        settings.markOpened(chatId)
        readVersion.value++
    }

    /** True when the chat got new content after the user last opened it. */
    fun isUnread(chatId: String, updatedAt: Double): Boolean {
        val opened = settings.lastOpened(chatId)
        return opened > 0 && updatedAt * 1000.0 > opened.toDouble()
    }

    private val bumped: Unit get() { messagesVersion.value++ }

    fun messagesOf(chatId: String): List<Message> = messagesByChat[chatId] ?: emptyList()

    // ------------------------------------------------------------ boot & load
    fun init() {
        api.baseUrl = settings.baseUrl
        dynamicColors.value = settings.dynamicColors
        pinned.value = settings.pinnedIds()
        deviceId.value = settings.deviceId
        lovespousePrefix.value = settings.lovespousePrefix
        dev.toyai.yozakura.data.ToyBle.lovespousePrefix = settings.lovespousePrefix
        error.value = null
        viewModelScope.launch {
            // The very first request after a cold start can race a not-yet-warm
            // network stack; retry once before giving up.
            repeat(2) { attempt ->
                val ok = runCatching { loadEverything() }.isSuccess
                if (ok) return@launch
                if (attempt == 0) kotlinx.coroutines.delay(2000)
                else error.value = "Could not reach the server. Check Setup."
            }
        }
    }

    private suspend fun loadEverything() {
        val h = api.get("/api/health")
        health.value = if (h.jsonObject["ok"]?.jsonPrimitive?.content == "true") {
            h.jsonObject["model"]?.jsonPrimitive?.content ?: "model loaded"
        } else null
        characters.value = api.get("/api/characters").jsonObject["characters"]!!
            .jsonArray.map { api.json.decodeFromJsonElement<CharacterInfo>(it) }
        primeMessageCaches(fetchChats())
    }

    private suspend fun fetchChats(): List<ChatInfo> {
        val body = api.get("/api/chats").jsonObject
        val list = body["chats"]!!.jsonArray.map {
            api.json.decodeFromJsonElement<ChatInfo>(it)
        }
        chats.value = list
        error.value = null   // successful fetch clears any stale error
        return list
    }

    private fun primeMessageCaches(list: List<ChatInfo>) {
        list.forEach { chat -> if (!messagesByChat.containsKey(chat.id)) loadChat(chat.id) }
    }

    fun refreshChats() {
        viewModelScope.launch {
            runCatching { fetchChats() }
                .onSuccess { primeMessageCaches(it) }
                .onFailure { error.value = it.message }
        }
    }

    fun clearError() {
        error.value = null
    }

    fun loadChat(chatId: String) {
        viewModelScope.launch {
            runCatching {
                val body = api.get("/api/chats/$chatId").jsonObject
                val msgs = body["messages"]!!.jsonArray.map { msg ->
                    val o = msg.jsonObject
                    Message(
                        role = o["role"]!!.jsonPrimitive.content,
                        content = o["content"]?.jsonPrimitive?.content ?: "",
                        name = o["name"]?.jsonPrimitive?.content,
                        args = o["args"]?.jsonPrimitive?.content,
                        commands = o["commands"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
                        result = o["result"]?.jsonPrimitive?.content,
                    )
                }
                messagesByChat[chatId] = msgs.toMutableList()
                bumped
            }.onFailure { error.value = it.message }
        }
    }

    // ------------------------------------------------------------------ send
    fun send(chatId: String, text: String) {
        if (text.isBlank() || streamingChat.value != null) return
        error.value = null
        val list = messagesByChat.getOrPut(chatId) { mutableListOf() }
        list.add(Message(role = "user", content = text))
        bumped

        streamingChat.value = chatId
        var openAssistant = false   // true while a text bubble is still being filled

        api.streamChat(
            scope = viewModelScope,
            chatId = chatId,
            message = text,
            model = null,
            phoneMotor = true,
            device = settings.deviceId.takeIf { it != "classic" },
            onEvent = { event: JsonObject ->
                when (event["type"]?.jsonPrimitive?.content) {
                    "text" -> {
                        val delta = event["content"]?.jsonPrimitive?.content ?: ""
                        val last = list.lastOrNull()
                        if (openAssistant && last?.role == "assistant") {
                            list[list.lastIndex] = last.copy(content = last.content + delta)
                        } else {
                            list.add(Message(role = "assistant", content = delta))
                            openAssistant = true
                        }
                        bumped
                    }
                    "tool" -> {
                        openAssistant = false
                        val commands = event["commands"]?.jsonArray?.map { it.jsonPrimitive.content }
                            ?: emptyList()
                        list.add(
                            Message(
                                role = "tool",
                                name = event["name"]?.jsonPrimitive?.content,
                                args = event["args"]?.jsonPrimitive?.content,
                                commands = commands,
                            )
                        )
                        bumped
                        // The phone owns motor execution: BLE pulses from this
                        // device, HTTP relay only as fallback. The backend was
                        // told (phone_motor) not to run them through the PC.
                        val toolName = event["name"]?.jsonPrimitive?.content
                        val toolArgs = event["args"]?.jsonPrimitive?.content
                        if (toolName == "motor_pattern") {
                            startAIPattern(toolArgs)
                        } else {
                            commands.forEach { cmd ->
                                motorAction(cmd.substringAfterLast(' '))
                            }
                        }
                    }
                    "tool_result" -> {
                        val result = event["result"]?.jsonPrimitive?.content
                        val idx = list.indexOfLast { it.role == "tool" && it.result == null }
                        if (idx >= 0) {
                            list[idx] = list[idx].copy(result = result)
                            bumped
                        }
                    }
                    else -> {}
                }
            },
            onDone = { failure ->
                streamingChat.value = null
                if (failure != null) error.value = failure
                refreshChats()   // titles change after a turn
            },
        )
    }

    // ------------------------------------------------------------- chat admin
    fun newChat(characterId: String?) {
        viewModelScope.launch {
            runCatching {
                val body = if (characterId != null)
                    """{"character":"$characterId"}"""
                else "{}"
                val chat = api.post("/api/chats", api.json.parseToJsonElement(body))
                    .jsonObject["chat"]!!
                val info = api.json.decodeFromJsonElement<ChatInfo>(chat)
                refreshChats()
            }.onFailure { error.value = it.message }
        }
    }

    fun deleteChat(chatId: String) {
        viewModelScope.launch {
            runCatching { api.delete("/api/chats/$chatId") }
            messagesByChat.remove(chatId)
            refreshChats()
        }
    }

    fun setCharacter(chatId: String, characterId: String) {
        viewModelScope.launch {
            runCatching {
                api.post("/api/chats/$chatId/character",
                    api.json.parseToJsonElement("""{"character":"$characterId"}"""))
            }.onFailure { error.value = it.message }
            refreshChats()
        }
    }

    fun resetChat(chatId: String) {
        viewModelScope.launch {
            runCatching {
                api.post("/api/chats/$chatId/reset")
                messagesByChat.remove(chatId)
                bumped
            }.onFailure { error.value = it.message }
        }
    }

    // ------------------------------------------------------------------ motor
    /** One entry per command we dispatched, newest last. */
    data class MotorLogEntry(val time: String, val action: String, val via: String, val ok: Boolean)
    val motorLog = MutableStateFlow<List<MotorLogEntry>>(emptyList())

    fun clearMotorLog() {
        motorLog.value = emptyList()
    }

    /**
     * Fire a motor action. Bluetooth from the phone first - the toy is a passive
     * BLE advertiser-receiver, so no server round-trip is needed. If BLE is
     * unavailable (no adapter / BT off / permission missing) fall back to the
     * server, which relays via its own Bluetooth.
     *
     * Rapid scrubs coalesce: the pending slot always holds the newest action,
     * so the toy reacts to where the finger ended up, not to every lane crossed.
     */
    private val pendingMotor = MutableStateFlow<String?>(null)
    private var motorDrainRunning = false

    fun motorAction(action: String) {
        runningAction.value = if (action == "off") null else action
        pendingMotor.value = action
        if (!motorDrainRunning) {
            motorDrainRunning = true
            viewModelScope.launch {
                pendingMotor.collect { action ->
                    if (action == null) return@collect
                    pendingMotor.value = null
                    dispatchMotor(action)
                }
            }
        }
    }

    private suspend fun dispatchMotor(action: String) {
        val ctx: android.app.Application = getApplication()
        val viaBle = ToyBle.send(ctx, action)
        if (viaBle) {
            appendLog(action, "ble", ok = true)
        } else {
            val ok = runCatching {
                api.post("/api/motor", api.json.parseToJsonElement("""{"action":"$action"}"""))
            }.isSuccess
            appendLog(action, "server", ok)
            if (!ok) error.value = "Motor command failed. Check Setup or Bluetooth."
        }
    }

    private fun appendLog(action: String, via: String, ok: Boolean) {
        val fmt = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)
        val entry = MotorLogEntry(fmt.format(java.util.Date()), action, via, ok)
        motorLog.value = (motorLog.value + entry).takeLast(50)
    }

    /** Bluetooth status label for the UI, recomputed when screens open. */
    fun bleReady(): Boolean = ToyBle.isReady(getApplication())

    fun stopAll() {
        motorAction("off")
    }

    // -------------------------------------------------------------- patterns
    /** Saved pattern library, observable so the Patterns screen re-renders. */
    val patternList = MutableStateFlow<List<SavedPattern>>(emptyList())

    /** Id of the pattern currently playing, null when idle. */
    val playingPatternId = MutableStateFlow<String?>(null)

    /** Playback position 0..1 of the running pattern, for the scrubber. */
    val patternHead = MutableStateFlow(0f)

    private var patternJob: Job? = null

    fun refreshPatterns() {
        patternList.value = patterns.all()
    }

    /**
     * Parse a motor_pattern tool call from the stream, save it to the library,
     * and start playing it on this phone. Duplicates collapse onto the
     * existing entry so a repeated request does not spam the library.
     */
    private fun startAIPattern(argsJson: String?) {
        val el = runCatching { api.json.parseToJsonElement(argsJson ?: "{}").jsonObject }
            .getOrNull() ?: return
        val steps = el["steps"]?.jsonArray?.map { it.jsonPrimitive.content }
        if (steps.isNullOrEmpty()) return
        val intervalMs = ((el["interval_seconds"]?.jsonPrimitive?.content?.toFloatOrNull()
            ?: 1f).coerceIn(0.25f, 120f) * 1000f).toLong()
        val durationMs = ((el["duration_seconds"]?.jsonPrimitive?.content?.toFloatOrNull()
            ?: 60f).coerceIn(1f, 600f) * 1000f).toLong()
        val randomOrder = el["random_order"]?.jsonPrimitive?.content == "true"
        val maxIntervalMs = ((el["max_interval_seconds"]?.jsonPrimitive?.content
            ?.toFloatOrNull() ?: 0f).coerceAtLeast(0f) * 1000f).toLong()
        val p = patterns.findOrCreate(
            steps = steps,
            intervalMs = intervalMs,
            durationMs = durationMs,
            randomOrder = randomOrder,
            maxIntervalMs = maxIntervalMs,
            name = autoName(steps),
        )
        refreshPatterns()
        playPattern(p)
    }

    /**
     * A short, readable title for a saved pattern: the first couple of steps
     * spelled compactly, plus a count of the rest for long sequences.
     */
    private fun autoName(steps: List<String>): String {
        fun label(s: String) = when {
            s.startsWith("speed") -> "S" + s.removePrefix("speed")
            s.startsWith("pattern") -> "P" + s.removePrefix("pattern")
            else -> s
        }
        val short = steps.map(::label)
        val head = short.take(2).joinToString(" → ")
        return if (short.size <= 2) head
        else if (short.size <= 4) head + " → " + short.drop(2).joinToString(" → ")
        else "$head … +${short.size - 2}"
    }

    /**
     * Play a saved pattern on the phone's own Bluetooth: cycle steps at the
     * saved interval scaled by the speed multiplier, then stop.
     * `fromFrac` seeks into the timeline, `loop` restarts at the end instead
     * of stopping, `speed` scales every interval (0.25 to 4).
     */
    fun playPattern(p: SavedPattern, fromFrac: Float = 0f, loop: Boolean = false,
                    speed: Float = 1f) {
        patternJob?.cancel()
        val sp = speed.coerceIn(0.25f, 4f)
        playingPatternId.value = p.id
        patternJob = viewModelScope.launch {
            val seq = if (p.randomOrder) p.steps.shuffled() else p.steps
            val effInterval = (p.intervalMs / sp).toLong().coerceAtLeast(50L)
            val totalMs = (p.durationMs / sp).toLong().coerceAtLeast(effInterval)
            var elapsed = (fromFrac.coerceIn(0f, 1f) * totalMs).toLong()
            while (isActive) {
                if (elapsed >= totalMs) {
                    if (loop) elapsed = 0 else break
                }
                val idx = (elapsed / effInterval).toInt() % seq.size
                runningAction.value = seq[idx]
                dispatchMotor(seq[idx])
                patternHead.value = elapsed.toFloat() / totalMs
                delay(effInterval)
                elapsed += effInterval
            }
            if (playingPatternId.value == p.id) {
                playingPatternId.value = null
                patternHead.value = 0f
                runningAction.value = null
                dispatchMotor("off")
            }
        }
    }

    fun stopPattern() {
        patternJob?.cancel()
        patternJob = null
        if (playingPatternId.value != null) {
            playingPatternId.value = null
            runningAction.value = null
            viewModelScope.launch { dispatchMotor("off") }
        }
    }

    fun toggleFavorite(id: String) {
        patterns.toggleFavorite(id)
        refreshPatterns()
    }

    fun setPatternSpeed(id: String, speed: Float) {
        patterns.setSpeed(id, speed)
        refreshPatterns()
    }

    fun deletePattern(id: String) {
        if (playingPatternId.value == id) stopPattern()
        patterns.delete(id)
        refreshPatterns()
    }
}