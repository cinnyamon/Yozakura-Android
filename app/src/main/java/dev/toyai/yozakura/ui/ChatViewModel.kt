package dev.toyai.yozakura.ui

import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.toyai.yozakura.data.ApiClient
import dev.toyai.yozakura.data.AppSettings
import dev.toyai.yozakura.data.BloomLibrary
import dev.toyai.yozakura.data.BloomPattern
import dev.toyai.yozakura.data.bloomLevelFor
import dev.toyai.yozakura.data.bloomRadiusAt
import dev.toyai.yozakura.data.CharacterInfo
import dev.toyai.yozakura.data.CharacterStore
import dev.toyai.yozakura.data.Characters
import dev.toyai.yozakura.data.ChatInfo
import dev.toyai.yozakura.data.DirectEngine
import dev.toyai.yozakura.data.LocalChatStore
import dev.toyai.yozakura.data.Message
import dev.toyai.yozakura.data.PatternLibrary
import dev.toyai.yozakura.data.PatternSchedule
import dev.toyai.yozakura.data.PromptLayers
import dev.toyai.yozakura.data.SavedPattern
import dev.toyai.yozakura.data.ToyBle
import dev.toyai.yozakura.data.ToolChip
import dev.toyai.yozakura.data.buildPatternSchedule
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.HashMap

/** One ApiClient for the whole app; baseUrl is re-applied from settings at startup. */
object ServiceLocator {
    val api = ApiClient()
}

class ChatViewModel(app: android.app.Application) : AndroidViewModel(app) {

    val settings = AppSettings(app)
    private val api get() = ServiceLocator.api
    val patterns = PatternLibrary(app)
    val blooms = BloomLibrary(app)

    /** Patterns the user drew on the Bloom dial, newest first. */
    val recordedBlooms = MutableStateFlow<List<BloomPattern>>(emptyList())
    val bloomPlaying = MutableStateFlow(false)
    val bloomPattern = MutableStateFlow<BloomPattern?>(null)
    /** Position 0..1 along the playing loop, for the dial playhead. */
    val bloomHead = MutableStateFlow(0f)
    /** Speed level 1..3 under the playhead (or the finger while drawing). */
    val bloomLevel = MutableStateFlow<Int?>(null)

    private var bloomJob: Job? = null
    private var bloomRun = 0L

    /** Direct-mode character edits and creations; server mode uses the backend. */
    val characterStore = CharacterStore(app)

    /** Direct-mode chat persistence; server mode ignores it entirely. */
    private val store = LocalChatStore(app, characterStore)

    /** "server" (Yozakura backend) or "direct" (model server, chats on phone). */
    val connectionMode = MutableStateFlow("server")
    val isDirect: Boolean get() = connectionMode.value == "direct"

    /** Which direct-mode preset is active: lmstudio / llamacpp / custom. */
    val modelBackend = MutableStateFlow("lmstudio")

    /** True while playback is paused (pattern or single action held). */
    val paused = MutableStateFlow(false)

    /** Last model detected on the direct-mode server; null = auto-detect. */
    private var directModel: String? = null

    // ------------------------------------------------------------- chat state
    val chats = MutableStateFlow<List<ChatInfo>>(emptyList())
    private val messagesByChat = mutableMapOf<String, MutableList<Message>>()
    val messagesVersion = MutableStateFlow(0)          // bump to notify screens
    val streamingChat = MutableStateFlow<String?>(null)
    val error = MutableStateFlow<String?>(null)

    /**
     * Messages typed while a turn is in flight, per chat: they wait as
     * translucent bubbles at the bottom of the list and go out, one at a
     * time, as soon as the reply they were queued behind lands.
     */
    private val queues = HashMap<String, ArrayDeque<PendingSend>>()
    val queued = MutableStateFlow<Map<String, List<PendingSend>>>(emptyMap())

    /** Record a failure and raise the top toast for it. */
    private fun setError(message: String?) {
        error.value = message
        if (!message.isNullOrBlank()) TopToast.show(message, error = true)
    }

    private fun bumpQueued() {
        queued.value = queues.mapValues { (_, q) -> q.toList() }
    }

    /**
     * The failure of the most recent turn, as (chatId, message): shown inside
     * that chat's reply box while it waits for the next message. Cleared on the
     * next send, so a stale error never haunts a healthy conversation.
     */
    val turnError = MutableStateFlow<Pair<String, String>?>(null)
    val characters = MutableStateFlow<List<CharacterInfo>>(emptyList())
    val health = MutableStateFlow<String?>(null)       // model info or null
    /** True when the loaded model reports vision; gates the attach control. */
    val visionSupported = MutableStateFlow(false)

    /** Material You toggle; observable so the theme reacts live. */
    val dynamicColors = MutableStateFlow(false)

    /** Selected toy family; observable so the Room re-renders its controls. */
    val deviceId = MutableStateFlow("lovespouse")

    /** LoveSpouse prefix targeting: -1 cycles all families, 0..4 pin one. */
    val lovespousePrefix = MutableStateFlow(-1)

    /** Radio transport for toy commands: "rf" (default) or "gatt". */
    val toyTransport = MutableStateFlow("rf")

    /** Catalog devices the user hearted; observable so the Device page re-sorts. */
    val favoriteDevices = MutableStateFlow<Set<String>>(emptySet())

    /** Recently used device ids, newest first. */
    val recentDevices = MutableStateFlow<List<String>>(emptyList())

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
        // Keep a short newest-first trail so the Device page can offer it.
        val recents = settings.recentDevices.toMutableList()
        recents.remove(id)
        recents.add(0, id)
        settings.recentDevices = recents
        recentDevices.value = settings.recentDevices
    }

    /** Heart or un-heart a device; favorites float to the top of the Device page. */
    fun toggleFavoriteDevice(id: String) {
        val next = settings.favoriteDevices.toMutableSet()
        if (!next.remove(id)) next.add(id)
        settings.favoriteDevices = next
        favoriteDevices.value = next
    }

    /** Choose the radio transport for toy commands. */
    fun setToyTransport(transport: String) {
        settings.toyTransport = transport
        toyTransport.value = transport
    }

    /** Switch between the Yozakura backend and a direct model-server setup. */
    fun setConnectionMode(mode: String) {
        settings.connectionMode = mode
        connectionMode.value = mode
        directModel = null
        init()
    }

    /** Switch the direct-mode preset (LM Studio / llama.cpp / custom). */
    fun setModelBackend(backend: String) {
        settings.modelBackend = backend
        modelBackend.value = backend
        directModel = null
        init()
    }

    /** Write the URL field for whichever preset is currently selected. */
    fun setModelUrl(url: String) {
        val u = url.trim().trimEnd('/')
        when (settings.modelBackend) {
            "llamacpp" -> settings.llamaCppUrl = u
            "custom" -> settings.modelServerUrl = u
            else -> settings.lmStudioUrl = u
        }
        directModel = null
        init()
    }

    /**
     * Avatar drawable for a character in direct mode (bundled art); null in
     * server mode, where avatars arrive as backend URLs.
     */
    fun avatarResFor(characterId: String): Int? =
        if (isDirect) Characters.avatarResFor(characterId) else null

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
        api.apiToken = settings.apiToken
        connectionMode.value = settings.connectionMode
        modelBackend.value = settings.modelBackend
        dynamicColors.value = settings.dynamicColors
        pinned.value = settings.pinnedIds()
        deviceId.value = settings.deviceId
        lovespousePrefix.value = settings.lovespousePrefix
        toyTransport.value = settings.toyTransport
        favoriteDevices.value = settings.favoriteDevices
        recentDevices.value = settings.recentDevices
        recordedBlooms.value = blooms.all()
        dev.toyai.yozakura.data.ToyBle.lovespousePrefix = settings.lovespousePrefix
        // Parse the bundled device catalog once so catalog ids resolve anywhere.
        viewModelScope.launch {
            dev.toyai.yozakura.data.Devices.loadCatalog(getApplication())
        }
        error.value = null
        viewModelScope.launch {
            // The very first request after a cold start can race a not-yet-warm
            // network stack; retry once before giving up.
            repeat(2) { attempt ->
                val ok = runCatching { loadEverything() }.isSuccess
                if (ok) return@launch
                if (attempt == 0) kotlinx.coroutines.delay(2000)
                else setError(if (isDirect)
                    "Could not reach the model server. Check Setup."
                else "Could not reach the server. Check Setup.")
            }
        }
    }

    private suspend fun loadEverything() {
        if (isDirect) {
            // No backend: personas ship with the app (plus local edits), chats
            // live on the phone. Model detection is best-effort; unreachable
            // just shows Offline.
            characters.value = characterStore.allInfo()
            primeMessageCaches(fetchChats())
            directModel = runCatching {
                DirectEngine.detectLoadedModel(settings.activeModelUrl)
            }.getOrNull()
            visionSupported.value = runCatching {
                DirectEngine.detectVision(settings.activeModelUrl)
            }.getOrDefault(false)
            health.value = directModel
            return
        }
        val h = api.get("/api/health")
        health.value = if (h.jsonObject["ok"]?.jsonPrimitive?.content == "true") {
            h.jsonObject["model"]?.jsonPrimitive?.content ?: "model loaded"
        } else null
        visionSupported.value = runCatching { api.backendVision() }.getOrDefault(false)
        loadCharacters()
        primeMessageCaches(fetchChats())
    }

    private suspend fun loadCharacters() {
        characters.value = api.get("/api/characters").jsonObject["characters"]!!
            .jsonArray.map { api.json.decodeFromJsonElement<CharacterInfo>(it) }
    }

    private fun characterPayload(
        name: String, description: String, greeting: String,
        systemPrompt: String, temperature: Float,
        tagline: String, tags: List<String>, patternTools: Boolean,
    ): JsonObject = buildJsonObject {
        put("name", JsonPrimitive(name.trim()))
        put("description", JsonPrimitive(description.trim()))
        put("greeting", JsonPrimitive(greeting.trim()))
        put("system_prompt", JsonPrimitive(systemPrompt.trim()))
        put("temperature", JsonPrimitive(temperature))
        put("tagline", JsonPrimitive(tagline.trim()))
        put("tags", buildJsonArray { tags.forEach { add(JsonPrimitive(it)) } })
        put("pattern_tools", JsonPrimitive(patternTools))
    }

    /**
     * Create (id null) or update a character; callback gets an error or null.
     * avatarUri picks a new gallery photo (saved with the character), and
     * removeAvatar drops the current one; both are optional.
     */
    fun saveCharacter(
        id: String?,
        name: String,
        description: String,
        greeting: String,
        systemPrompt: String,
        temperature: Float,
        tagline: String = "",
        tags: List<String> = emptyList(),
        patternTools: Boolean = true,
        avatarUri: android.net.Uri? = null,
        removeAvatar: Boolean = false,
        onDone: (String?) -> Unit,
    ) {
        val failure = when {
            name.isBlank() -> "name is required"
            name.trim().length > 60 -> "name must be at most 60 characters"
            description.trim().length > 200 -> "description must be at most 200 characters"
            tagline.trim().length > CharacterStore.TAGLINE_MAX ->
                "tagline must be at most ${CharacterStore.TAGLINE_MAX} characters"
            tags.size > CharacterStore.TAGS_MAX ->
                "at most ${CharacterStore.TAGS_MAX} tags"
            tags.any { it.trim().length > CharacterStore.TAG_MAX } ->
                "each tag must be at most ${CharacterStore.TAG_MAX} characters"
            greeting.trim().length > 2000 -> "greeting must be at most 2000 characters"
            systemPrompt.isBlank() -> "definition is required"
            systemPrompt.trim().length > 12000 ->
                "definition must be at most 12000 characters"
            temperature.isNaN() || temperature !in 0f..1.5f ->
                "temperature must be between 0.0 and 1.5"
            else -> null
        }
        if (failure != null) {
            onDone(failure)
            return
        }
        if (isDirect) {
            runCatching {
                characterStore.save(id, name, description, greeting, systemPrompt, temperature,
                    tagline = tagline, tags = tags, patternTools = patternTools,
                    avatarUri = avatarUri, removeAvatar = removeAvatar)
                characters.value = characterStore.allInfo()
                refreshChats(clearError = false)
            }.onSuccess { onDone(null) }
                .onFailure { onDone(it.message ?: "Could not save character") }
            return
        }
        viewModelScope.launch {
            runCatching {
                val payload = characterPayload(
                    name, description, greeting, systemPrompt, temperature,
                    tagline, tags, patternTools,
                )
                val created = id == null
                val response = if (created) api.post("/api/characters", payload)
                    else api.put("/api/characters/$id", payload)
                val characterId = id
                    ?: response.jsonObject["character"]?.jsonObject
                        ?.get("id")?.jsonPrimitive?.content
                    ?: throw IllegalStateException("Backend did not return a character id")
                if (avatarUri != null || removeAvatar) {
                    uploadCharacterAvatar(characterId, avatarUri, removeAvatar)
                }
                loadCharacters()
                refreshChats(clearError = false)
            }.onSuccess { onDone(null) }
                .onFailure { onDone(it.message ?: "Could not save character") }
        }
    }

    /** Push (or drop) one character's profile picture; server mode only. */
    private suspend fun uploadCharacterAvatar(
        characterId: String,
        avatarUri: android.net.Uri?,
        removeAvatar: Boolean,
    ) {
        if (avatarUri == null) {
            if (removeAvatar) api.delete("/api/characters/$characterId/avatar")
            return
        }
        val resolver = getApplication<android.app.Application>().contentResolver
        val mime = resolver.getType(avatarUri) ?: "image/jpeg"
        val bytes = resolver.openInputStream(avatarUri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Could not read the photo")
        if (bytes.isEmpty()) throw IllegalStateException("The photo file is empty")
        if (bytes.size > 8 * 1024 * 1024) {
            throw IllegalStateException("Photo must be at most 8 MB")
        }
        val ext = when (mime.lowercase()) {
            "image/png" -> ".png"
            "image/webp" -> ".webp"
            else -> ".jpg"
        }
        api.uploadAvatar("/api/characters/$characterId/avatar", bytes, "avatar$ext", mime)
    }

    /** Restore a built-in character's original persona; callback gets an error or null. */
    fun resetCharacter(id: String, onDone: (String?) -> Unit) {
        if (isDirect) {
            characterStore.reset(id)
            characters.value = characterStore.allInfo()
            refreshChats(clearError = false)
            onDone(null)
            return
        }
        viewModelScope.launch {
            runCatching {
                api.post("/api/characters/$id/reset", api.json.parseToJsonElement("{}"))
                loadCharacters()
                refreshChats(clearError = false)
            }.onSuccess { onDone(null) }
                .onFailure { onDone(it.message ?: "Could not reset character") }
        }
    }

    /** Delete a custom character; callback gets an error or null. */
    fun deleteCharacter(id: String, onDone: (String?) -> Unit) {
        if (isDirect) {
            val affected = store.reassignCharacter(id)
            affected.forEach { messagesByChat.remove(it) }
            characterStore.delete(id)
            characters.value = characterStore.allInfo()
            refreshChats(clearError = false)
            onDone(null)
            return
        }
        viewModelScope.launch {
            runCatching {
                api.delete("/api/characters/$id")
                loadCharacters()
                messagesByChat.clear()
                refreshChats(clearError = false)
            }.onSuccess { onDone(null) }
                .onFailure { onDone(it.message ?: "Could not delete character") }
        }
    }

    private suspend fun fetchChats(clearError: Boolean = true): List<ChatInfo> {
        val list = if (isDirect) {
            store.all().map { store.toInfo(it) }
        } else {
            val body = api.get("/api/chats").jsonObject
            body["chats"]!!.jsonArray.map {
                api.json.decodeFromJsonElement<ChatInfo>(it)
            }
        }
        chats.value = list
        if (clearError) error.value = null   // successful fetch clears any stale error
        return list
    }

    private fun primeMessageCaches(list: List<ChatInfo>) {
        list.forEach { chat -> if (!messagesByChat.containsKey(chat.id)) loadChat(chat.id) }
    }

    fun refreshChats(clearError: Boolean = true) {
        viewModelScope.launch {
            runCatching { fetchChats(clearError) }
                .onSuccess { primeMessageCaches(it) }
                .onFailure { setError(it.message) }
        }
    }

    fun clearError() {
        error.value = null
    }

    fun loadChat(chatId: String) {
        if (isDirect) {
            val msgs = store.get(chatId)?.let { store.history(it.messages) } ?: emptyList()
            messagesByChat[chatId] = msgs.toMutableList()
            bumped
            return
        }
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
                        tools = o["tools"]?.jsonArray?.map { tEl ->
                            val t = tEl.jsonObject
                            ToolChip(
                                id = t["id"]?.jsonPrimitive?.content,
                                name = t["name"]?.jsonPrimitive?.content,
                                args = t["args"]?.jsonPrimitive?.content,
                                commands = t["commands"]?.jsonArray?.map { it.jsonPrimitive.content }
                                    ?: emptyList(),
                                result = t["result"]?.jsonPrimitive?.content,
                            )
                        } ?: emptyList(),
                    )
                }
                messagesByChat[chatId] = msgs.toMutableList()
                bumped
            }.onFailure { setError(it.message) }
        }
    }

    // ------------------------------------------------------------------ send
    /** Per-turn stream state, shared by both modes' event handlers. */
    private class Turn(var openAssistant: Boolean = false)

    /** A queued send: the text plus any photos attached to it. */
    data class PendingSend(val text: String, val images: List<String> = emptyList())

    /** Hold [text] (and any photos) for this chat until the turn finishes. */
    fun enqueueMessage(chatId: String, text: String, images: List<String> = emptyList()) {
        val clean = text.trim()
        if (clean.isEmpty() && images.isEmpty()) return
        val q = queues.getOrPut(chatId) { ArrayDeque() }
        if (q.size >= QUEUE_MAX) {
            TopToast.show("The queue holds $QUEUE_MAX messages - let this one land first.")
            return
        }
        q.addLast(PendingSend(clean, images))
        bumpQueued()
    }

    /** Remove one queued message again (long-press on its bubble). */
    fun dropQueued(chatId: String, index: Int) {
        val q = queues[chatId] ?: return
        if (index in q.indices) {
            q.removeAt(index)
            bumpQueued()
        }
    }

    /**
     * Photos attached but not yet sent, per chat. They live here instead of
     * in the screen so a detour to a profile or the chat list keeps them.
     */
    private val attachmentsByChat = HashMap<String, MutableList<String>>()
    val attachments = MutableStateFlow<Map<String, List<String>>>(emptyMap())

    private fun pushAttachments() {
        attachments.value = attachmentsByChat.mapValues { (_, urls) -> urls.toList() }
    }

    fun addAttachment(chatId: String, url: String) {
        attachmentsByChat.getOrPut(chatId) { mutableListOf() }.add(url)
        pushAttachments()
    }

    fun removeAttachment(chatId: String, url: String) {
        attachmentsByChat[chatId]?.remove(url)
        pushAttachments()
    }

    fun clearAttachments(chatId: String) {
        attachmentsByChat.remove(chatId)
        pushAttachments()
    }

    fun send(chatId: String, text: String, images: List<String> = emptyList()) {
        if (text.isBlank() && images.isEmpty()) return
        clearAttachments(chatId)
        if (streamingChat.value != null) {
            // While the AI talks, a send becomes a queued bubble instead of a
            // second concurrent turn; it goes out when this reply lands.
            enqueueMessage(chatId, text, images)
            return
        }
        startTurn(chatId, text, images)
    }

    /** One turn, start to finish: bubbles, the stream, the watchdog. */
    private fun startTurn(chatId: String, text: String, images: List<String> = emptyList()) {
        error.value = null
        // A fresh turn retires this chat's previous error, if any.
        if (turnError.value?.first == chatId) turnError.value = null
        val list = messagesByChat.getOrPut(chatId) { mutableListOf() }
        list.add(Message(role = "user", content = text, images = images))
        // The reply box the AI is about to fill. It waits here showing typing
        // dots, so the dots and the streamed words live in one bubble instead
        // of the dots being a message of their own.
        list.add(Message(role = "assistant", content = ""))
        bumped

        streamingChat.value = chatId
        val turn = Turn(openAssistant = true)
        // A turn finishes exactly once: the engine's own completion or the
        // silence watchdog below, whichever lands first. Without the guard a
        // cancelled stream could report in twice and clear a newer turn.
        val finished = java.util.concurrent.atomic.AtomicBoolean(false)
        var lastEventAt = System.nanoTime()
        val handler: (JsonObject) -> Unit = { event ->
            lastEventAt = System.nanoTime()
            handleStreamEvent(list, turn, event)
        }
        val done: (String?) -> Unit = { failure ->
            if (finished.compareAndSet(false, true)) {
                if (failure != null) {
                    streamingChat.value = null
                    // Refresh first, but never let the refresh's error-clearing
                    // wipe a turn failure: the user must see why nothing came.
                    refreshChats(clearError = false)
                    // Toast for the top of the screen, reply box for context.
                    setError(failure)
                    turnError.value = chatId to failure
                } else {
                    // A turn that never wrote a word (a bare tool call, or a
                    // stop) must not leave its empty reply box behind - unless
                    // its chips moved the toy, in which case the bubble stays.
                    list.removeAll {
                        it.role == "assistant" && it.content.isBlank() && it.tools.isEmpty()
                    }
                    bumped
                    // The reply landed: release the queue, first in first sent.
                    // The handoff happens *before* streamingChat is cleared, so
                    // a send that races it queues up instead of slipping a
                    // second concurrent turn into the gap.
                    val next = queues[chatId]?.removeFirst()
                    if (next != null) {
                        bumpQueued()
                        startTurn(chatId, next.text, next.images)
                    } else {
                        streamingChat.value = null
                    }
                    refreshChats(clearError = true)
                }
            }
        }

        val job: Job = if (isDirect) {
            val stored = store.get(chatId)
            val character = characterStore.get(stored?.characterId)
            DirectEngine.streamChat(
                scope = viewModelScope,
                baseUrl = settings.activeModelUrl,
                model = directModel,
                // Hidden platform layers first, creator definition last; the
                // layers can never be overridden by what the character says.
                systemPrompt = PromptLayers.assembleSystem(
                    definition = character.systemPrompt,
                    patternTools = character.patternTools,
                    tagline = character.tagline,
                    tags = character.tags,
                    // The photo layer only reaches models that can see photos.
                    vision = visionSupported.value,
                ),
                temperature = character.temperature,
                history = stored?.messages ?: emptyList(),
                userText = text,
                userImages = images,
                deviceId = settings.deviceId,
                toolsEnabled = character.patternTools,
                onTranscript = { store.saveTranscript(chatId, it) },
                onEvent = handler,
                onDone = done,
            )
        } else {
            val catalog = dev.toyai.yozakura.data.Devices
                .profile(settings.deviceId)?.takeIf { it.isCatalog }
            api.streamChat(
                scope = viewModelScope,
                chatId = chatId,
                message = text,
                images = images,
                model = null,
                phoneMotor = true,
                device = settings.deviceId.takeIf { it != "classic" },
                actions = catalog?.let { it.actionIds() + "off" },
                actionLabels = catalog?.let { p ->
                    p.groups.flatMap { g -> g.actions.map { it.id to it.label } }.toMap()
                },
                onEvent = handler,
                onDone = done,
            )
        }

        // Silence watchdog: a turn that stops talking mid-flight (a hung model,
        // a stream that never closes) would otherwise leave the composer
        // disabled forever. Toy playback exempts itself, because a long pattern
        // is quiet by design; only a truly abandoned stream times out.
        viewModelScope.launch {
            while (isActive) {
                delay(5_000)
                if (finished.get()) return@launch
                val silentNanos = System.nanoTime() - lastEventAt
                val toyBusy = playingPatternId.value != null || bloomPlaying.value
                val limit = if (toyBusy) 5 * 60_000_000_000L else 30_000_000_000L
                if (silentNanos > limit) {
                    job.cancel()
                    done("The model went quiet for too long, so the turn was closed. Send again to retry.")
                    return@launch
                }
            }
        }
    }

    /**
     * One stream event, identical in both modes: append bubbles as text
     * arrives, and when a motor tool call appears, fire it on this phone
     * (BLE pulses, HTTP relay only as a server-mode fallback).
     */
    private fun handleStreamEvent(list: MutableList<Message>, turn: Turn, event: JsonObject) {
        when (event["type"]?.jsonPrimitive?.content) {
            "text" -> {
                val delta = event["content"]?.jsonPrimitive?.content ?: ""
                val last = list.lastOrNull()
                if (turn.openAssistant && last?.role == "assistant") {
                    list[list.lastIndex] = last.copy(content = last.content + delta)
                } else {
                    list.add(Message(role = "assistant", content = delta))
                    turn.openAssistant = true
                }
                bumped
            }
            "tool" -> {
                // The chip rides inside the reply bubble that made the call:
                // one turn stays one message, words and tool call together.
                val commands = event["commands"]?.jsonArray?.map { it.jsonPrimitive.content }
                    ?: emptyList()
                val chip = ToolChip(
                    id = event["id"]?.jsonPrimitive?.content,
                    name = event["name"]?.jsonPrimitive?.content,
                    args = event["args"]?.jsonPrimitive?.content,
                    commands = commands,
                )
                val last = list.lastOrNull()
                if (turn.openAssistant && last?.role == "assistant") {
                    list[list.lastIndex] = last.copy(tools = last.tools + chip)
                } else {
                    list.add(Message(role = "assistant", tools = listOf(chip)))
                    turn.openAssistant = true
                }
                bumped
                // The phone owns motor execution in both modes: BLE pulses
                // from this device, the backend relay only as server fallback.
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
                val idx = list.indexOfLast { it.role == "assistant" }
                if (idx >= 0) {
                    val msg = list[idx]
                    val chipIdx = msg.tools.indexOfLast { it.result == null }
                    if (chipIdx >= 0) {
                        list[idx] = msg.copy(
                            tools = msg.tools.toMutableList().also {
                                it[chipIdx] = it[chipIdx].copy(result = result)
                            },
                        )
                        bumped
                    }
                }
            }
            "vetted" -> {
                // Vetting replaced the reply after the fact (a disclaimer was
                // stripped or harm blocked): swap the bubble to the clean text.
                val clean = event["content"]?.jsonPrimitive?.content ?: ""
                val idx = list.indexOfLast { it.role == "assistant" }
                if (idx >= 0) {
                    list[idx] = list[idx].copy(content = clean)
                    bumped
                }
            }
            else -> {}
        }
    }

    // ------------------------------------------------------------- chat admin
    fun newChat(characterId: String?) {
        if (isDirect) {
            store.create(characterId)
            refreshChats()
            return
        }
        viewModelScope.launch {
            runCatching {
                val body = if (characterId != null)
                    """{"character":"$characterId"}"""
                else "{}"
                val chat = api.post("/api/chats", api.json.parseToJsonElement(body))
                    .jsonObject["chat"]!!
                val info = api.json.decodeFromJsonElement<ChatInfo>(chat)
                refreshChats()
            }.onFailure { setError(it.message) }
        }
    }

    fun deleteChat(chatId: String) {
        queues.remove(chatId)
        bumpQueued()
        if (isDirect) {
            store.delete(chatId)
            messagesByChat.remove(chatId)
            refreshChats()
            return
        }
        viewModelScope.launch {
            runCatching { api.delete("/api/chats/$chatId") }
            messagesByChat.remove(chatId)
            refreshChats()
        }
    }

    fun resetChat(chatId: String) {
        if (isDirect) {
            store.reset(chatId)
            messagesByChat.remove(chatId)
            bumped
            return
        }
        viewModelScope.launch {
            runCatching {
                api.post("/api/chats/$chatId/reset")
                messagesByChat.remove(chatId)
                bumped
            }.onFailure { setError(it.message) }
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
        val profile = dev.toyai.yozakura.data.Devices.profile(deviceId.value)
        val catalog = profile?.takeIf { it.isCatalog }
        val viaBle = if (catalog != null) {
            dispatchCatalogMotor(ctx, catalog, action)
        } else {
            ToyBle.send(ctx, action)
        }
        if (viaBle) {
            appendLog(action, "ble", ok = true)
        } else if (catalog != null || isDirect) {
            // Catalog toys are driven only from this phone, and direct mode has
            // no backend: Bluetooth or nothing.
            appendLog(action, "ble", ok = false)
            setError("Motor command failed. Check Bluetooth.")
        } else {
            val ok = runCatching {
                api.post("/api/motor", api.json.parseToJsonElement("""{"action":"$action"}"""))
            }.isSuccess
            appendLog(action, "server", ok)
            if (!ok) setError("Motor command failed. Check Setup or Bluetooth.")
        }
    }

    /**
     * Catalog device dispatch: the action's own command byte under the
     * device's broadcast prefix. "off" replays the stop byte of the last
     * action fired on this channel, so the right motor actually stops.
     */
    private suspend fun dispatchCatalogMotor(
        ctx: android.app.Application,
        profile: dev.toyai.yozakura.data.DeviceProfile,
        action: String,
    ): Boolean {
        if (action == "off") return ToyBle.sendStop(ctx, ToyBle.CHANNEL_LOCAL)
        val ta = profile.actionById(action) ?: return false
        val cmd = ta.command ?: return false
        ToyBle.rememberStop(
            ToyBle.CHANNEL_LOCAL, ta.stop ?: dev.toyai.yozakura.data.fallbackStop(cmd),
            profile.prefix,
        )
        return ToyBle.sendRf(ctx, cmd, profile.prefix)
    }

    private fun appendLog(action: String, via: String, ok: Boolean) {
        val fmt = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)
        val entry = MotorLogEntry(fmt.format(java.util.Date()), action, via, ok)
        motorLog.value = (motorLog.value + entry).takeLast(50)
    }

    /** Bluetooth status label for the UI, recomputed when screens open. */
    fun bleReady(): Boolean = ToyBle.isReady(getApplication())

    // -------------------------------------------------------------- patterns
    /** Saved pattern library, observable so the Patterns screen re-renders. */
    val patternList = MutableStateFlow<List<SavedPattern>>(emptyList())

    /** Id of the pattern currently playing, null when idle. */
    val playingPatternId = MutableStateFlow<String?>(null)

    /** Exact schedule of the pattern that is running right now. */
    val patternSchedule = MutableStateFlow<PatternSchedule?>(null)

    /** Playback position 0..1 of the running pattern, for the scrubber. */
    val patternHead = MutableStateFlow(0f)

    /**
     * Args of the motor_pattern tool call that started the pattern currently
     * playing, so the chat's tool card can draw its playhead over the exact
     * call that fired it. Null when nothing AI-driven is running.
     */
    val aiPatternKey = MutableStateFlow<String?>(null)

    private var patternJob: Job? = null
    private var patternRun = 0L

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
        // Remember which tool call fired this pattern, so its chat card can
        // draw the playhead while it runs. Set after playPattern, which starts
        // every run keyless, so replays from the library never steal it.
        refreshPatterns()
        playPattern(p)
        aiPatternKey.value = argsJson?.trim()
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
     * Play a saved pattern on the phone's own Bluetooth. One concrete schedule
     * is built first (random order, variable waits and the exact total are all
     * fixed there), then shared with playback and the UI so the waveform, the
     * playhead and the toy agree. `fromFrac` seeks, `loop` repeats, and
     * `speed` scales every wait (0.25 to 4).
     */
    fun playPattern(p: SavedPattern, fromFrac: Float = 0f, loop: Boolean = false,
                    speed: Float = p.speed) {
        val sp = speed.coerceIn(0.25f, 4f)
        val token = ++patternRun
        // Every run starts keyless; startAIPattern re-arms the key afterwards,
        // so a library replay never leaves a stale playhead on a chat card.
        aiPatternKey.value = null
        val schedule = buildPatternSchedule(
            p.steps, p.intervalMs, p.durationMs, p.randomOrder, p.maxIntervalMs,
            seed = if (p.randomOrder || p.maxIntervalMs > p.intervalMs) System.nanoTime() else 0L,
        )
        patternJob?.cancel()
        playingPatternId.value = p.id
        patternSchedule.value = PatternSchedule(p.id, p.durationMs, schedule)
        patternHead.value = fromFrac.coerceIn(0f, 1f)
        paused.value = false
        heldAction = null
        patternJob = viewModelScope.launch {
            val duration = p.durationMs.coerceAtLeast(1L)
            var posMs = (fromFrac.coerceIn(0f, 1f) * duration).toLong()
            var index = if (schedule.isEmpty()) 0
                        else schedule.indexOfLast { it.startMs <= posMs }.coerceAtLeast(0)
            var currentAction: String? = null
            try {
                while (isActive) {
                    if (schedule.isEmpty()) break
                    if (posMs >= duration) {
                        if (loop) {
                            posMs = 0L
                            index = 0
                            currentAction = null
                        } else break
                    }
                    if (index !in schedule.indices) index = 0
                    val slot = schedule[index]
                    if (posMs < slot.startMs) posMs = slot.startMs
                    if (posMs >= slot.endMs) { index++; continue }

                    if (paused.value) {
                        if (currentAction != null) {
                            currentAction = null
                            dispatchMotor("off")
                        }
                        delay(60L)
                        continue
                    }

                    if (currentAction != slot.action) {
                        currentAction = slot.action
                        runningAction.value = slot.action
                        dispatchMotor(slot.action)
                    }
                    patternHead.value = posMs.toFloat() / duration
                    val tickBase = minOf(50L, slot.endMs - posMs)
                    delay((tickBase / sp).toLong().coerceAtLeast(1L))
                    if (paused.value) continue
                    posMs += tickBase
                    patternHead.value = posMs.toFloat() / duration
                    if (posMs >= slot.endMs) {
                        index++
                        currentAction = null
                    }
                }
            } finally {
                if (patternRun == token && playingPatternId.value == p.id) {
                    playingPatternId.value = null
                    patternSchedule.value = null
                    patternHead.value = 0f
                    runningAction.value = null
                    paused.value = false
                    withContext(NonCancellable) { dispatchMotor("off") }
                }
            }
        }
    }

    /** Single action remembered across a pause so it can be re-fired on resume. */
    private var heldAction: String? = null

    /**
     * Pause or resume whatever the toy is doing: a playing pattern freezes its
     * timeline and lets the pattern loop turn the motor off, a drawn loop freezes
     * its trail position, and a lone speed or action is held (motor off) and
     * re-fired on resume. The same button flips back, so pause never loses
     * state. Does nothing when nothing is running.
     */
    fun togglePause() {
        val motorBusy = playingPatternId.value != null ||
            runningAction.value != null || bloomPlaying.value
        if (paused.value) {
            paused.value = false
            val held = heldAction
            heldAction = null
            if (playingPatternId.value == null && held != null) {
                runningAction.value = held
                viewModelScope.launch { dispatchMotor(held) }
            }
        } else {
            if (!motorBusy) return
            paused.value = true
            if (playingPatternId.value == null) {
                heldAction = runningAction.value
                viewModelScope.launch { dispatchMotor("off") }
            }
        }
    }

    /** Cancel a running AI pattern without sending "off", for a replacement action. */
    internal fun cancelPatternForReplace() {
        patternRun++
        patternJob?.cancel()
        patternJob = null
        playingPatternId.value = null
        patternSchedule.value = null
        patternHead.value = 0f
    }

    /** Let a dial stroke take over from a running AI pattern without a race. */
    fun cancelPatternSilently() {
        if (playingPatternId.value != null) cancelPatternForReplace()
    }

    /** Tap one of the floating card's built-in quick controls. */
    fun toggleQuickAction(action: String) {
        val hadPattern = playingPatternId.value != null
        if (hadPattern) cancelPatternForReplace()
        paused.value = false
        heldAction = null
        if (!hadPattern && runningAction.value == action) {
            runningAction.value = null
            motorAction("off")
        } else {
            motorAction(action)
        }
    }

    /** Tap one of the floating card's custom-pattern buttons. */
    fun toggleFloatingPattern(p: SavedPattern) {
        if (playingPatternId.value == p.id) stopPattern() else playPattern(p)
    }

    /** Restart a playing pattern from its current position after a speed edit. */
    fun restartPatternIfPlaying(id: String) {
        if (playingPatternId.value != id) return
        val p = patterns.all().firstOrNull { it.id == id } ?: return
        playPattern(p, fromFrac = patternHead.value, loop = false, speed = p.speed)
    }

    fun stopPattern() {
        patternRun++
        patternJob?.cancel()
        patternJob = null
        paused.value = false
        heldAction = null
        if (playingPatternId.value != null) {
            playingPatternId.value = null
            patternSchedule.value = null
            patternHead.value = 0f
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

    // ---------------------------------------------------------- Bloom dial
    fun refreshBlooms() {
        recordedBlooms.value = blooms.all()
    }

    /** Save a drawn loop; the next default name is "Pattern N". */
    fun recordBloom(p: BloomPattern) {
        blooms.save(p)
        refreshBlooms()
    }

    fun deleteBloom(id: String) {
        if (bloomPattern.value?.id == id) stopBloom()
        blooms.delete(id)
        refreshBlooms()
    }

    fun nextBloomName(): String {
        val max = recordedBlooms.value.mapNotNull {
            Regex("^Pattern (\\d+)$").find(it.name)?.groupValues?.get(1)?.toIntOrNull()
        }.maxOrNull() ?: 0
        return "Pattern ${max + 1}"
    }

    /**
     * Play a drawn loop around the dial on repeat until [stopBloom]. Progress
     * through the trail decides the radius, and the radius picks the speed
     * level; the toy is only sent a new command when the level changes.
     */
    fun playBloom(
        p: BloomPattern,
        levelActions: List<String>,
        fromT: Float = 0f,
    ) {
        if (levelActions.isEmpty()) return
        if (playingPatternId.value != null) cancelPatternForReplace()
        if (bloomPlaying.value) {
            // Replace without flashing the motor off between loops.
            bloomRun++
            bloomJob?.cancel()
            bloomJob = null
        }
        val token = ++bloomRun
        val dur = p.durationMs.coerceAtLeast(500L)
        bloomPattern.value = p
        bloomPlaying.value = true
        bloomHead.value = fromT.coerceIn(0f, 1f)
        bloomJob = viewModelScope.launch {
            var posMs = fromT.coerceIn(0f, 1f) * dur
            var lastLevel = -1
            var wasPaused = false
            try {
                while (isActive) {
                    if (paused.value) {
                        // Freeze the trail and forget the held level, so resume
                        // re-fires whatever level the trail is sitting on.
                        if (!wasPaused) {
                            wasPaused = true
                            lastLevel = -1
                        }
                        delay(60L)
                        continue
                    }
                    wasPaused = false
                    val t = (posMs / dur).coerceIn(0f, 0.9999f)
                    bloomHead.value = t
                    val lvl = bloomLevelFor(bloomRadiusAt(p.points, t))
                    bloomLevel.value = lvl
                    if (lvl != lastLevel) {
                        lastLevel = lvl
                        motorAction(levelActions[(lvl - 1).coerceIn(0, levelActions.lastIndex)])
                    }
                    delay(40L)
                    posMs += 40L
                    if (posMs >= dur) posMs %= dur
                }
            } finally {
                if (bloomRun == token) {
                    bloomPlaying.value = false
                    bloomLevel.value = null
                    bloomHead.value = 0f
                    withContext(NonCancellable) { motorAction("off") }
                }
            }
        }
    }

    fun stopBloom() {
        val wasActive = bloomPlaying.value
        bloomRun++
        bloomJob?.cancel()
        bloomJob = null
        bloomPlaying.value = false
        bloomLevel.value = null
        bloomHead.value = 0f
        if (wasActive) motorAction("off")
    }
}
/** How many messages may wait behind the in-flight reply. */
private const val QUEUE_MAX = 3
