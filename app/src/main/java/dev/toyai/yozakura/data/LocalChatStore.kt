package dev.toyai.yozakura.data

import android.content.Context
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.UUID

/**
 * Direct-mode chat persistence: one JSON file in the app's private storage,
 * holding every chat as its OpenAI-format transcript. System prompts are never
 * stored; they are rebuilt from the character on every turn, same as the
 * backend does. Chats are small text, so a database would be overkill (same
 * reasoning as PatternLibrary).
 *
 * Server mode keeps using the backend's SQLite database; this store is only
 * read and written when the app talks to a model server directly.
 */
@Serializable
data class StoredChat(
    val id: String,
    val characterId: String,
    @SerialName("created_at") val createdAt: Double = 0.0,
    @SerialName("updated_at") val updatedAt: Double = 0.0,
    val messages: List<JsonObject> = emptyList(),
)

@Serializable
private data class StoredChatFile(val chats: List<StoredChat> = emptyList())

class LocalChatStore(context: Context, private val characters: CharacterStore) {

    private val file = File(context.filesDir, "local_chats.json")
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }
    private val lock = Any()
    private var cache: MutableList<StoredChat>? = null

    // ------------------------------------------------------------------ access
    fun all(): List<StoredChat> =
        synchronized(lock) { load().sortedByDescending { it.updatedAt } }

    fun get(id: String): StoredChat? =
        synchronized(lock) { load().firstOrNull { it.id == id } }

    fun create(characterId: String?): StoredChat {
        val now = System.currentTimeMillis() / 1000.0
        val chat = StoredChat(
            id = UUID.randomUUID().toString().take(12),
            characterId = characters.get(characterId).id,
            createdAt = now,
            updatedAt = now,
        )
        synchronized(lock) {
            val list = load()
            list.add(chat)
            persist(list)
        }
        return chat
    }

    fun delete(id: String) = synchronized(lock) {
        val list = load()
        if (list.removeAll { it.id == id }) persist(list)
    }

    /** Replace the transcript and touch the timestamp (called after each turn). */
    fun saveTranscript(id: String, messages: List<JsonObject>) = synchronized(lock) {
        val list = load()
        val idx = list.indexOfFirst { it.id == id }
        if (idx >= 0) {
            list[idx] = list[idx].copy(
                messages = messages,
                updatedAt = System.currentTimeMillis() / 1000.0,
            )
            persist(list)
        }
    }

    /** Wipe a chat's messages but keep the conversation itself. */
    fun reset(id: String) = synchronized(lock) {
        val list = load()
        val idx = list.indexOfFirst { it.id == id }
        if (idx >= 0) {
            list[idx] = list[idx].copy(
                messages = emptyList(),
                updatedAt = System.currentTimeMillis() / 1000.0,
            )
            persist(list)
        }
    }

    /** Swap persona and wipe history, mirroring the backend's set_character. */
    fun setCharacter(id: String, characterId: String) = synchronized(lock) {
        val list = load()
        val idx = list.indexOfFirst { it.id == id }
        if (idx >= 0) {
            list[idx] = list[idx].copy(
                characterId = characters.get(characterId).id,
                messages = emptyList(),
                updatedAt = System.currentTimeMillis() / 1000.0,
            )
            persist(list)
        }
    }

    /**
     * A deleted custom character's chats fall back to the default persona
     * and start fresh, mirroring the backend. Returns the affected chat ids.
     */
    fun reassignCharacter(fromId: String, toId: String = Characters.DEFAULT_ID): List<String> =
        synchronized(lock) {
            val list = load()
            val now = System.currentTimeMillis() / 1000.0
            val affected = mutableListOf<String>()
            list.forEachIndexed { i, chat ->
                if (chat.characterId == fromId) {
                    affected.add(chat.id)
                    list[i] = chat.copy(characterId = toId, messages = emptyList(), updatedAt = now)
                }
            }
            if (affected.isNotEmpty()) persist(list)
            affected
        }

    // ------------------------------------------------------------- conversion
    fun toInfo(c: StoredChat): ChatInfo = ChatInfo(
        id = c.id,
        title = null,
        createdAt = c.createdAt,
        updatedAt = c.updatedAt,
        character = characters.info(c.characterId),
    )

    /**
     * Turn the raw transcript into UI bubbles, mirroring the backend's
     * ChatSession.history: tool calls are merged INTO the assistant bubble
     * that made them (rendered as chips inside it), never emitted as separate
     * bubbles. One turn is one message.
     */
    fun history(messages: List<JsonObject>): List<Message> {
        val results = messages
            .filter { it.str("role") == "tool" }
            .associate { it.str("tool_call_id") to (it.str("content") ?: "") }
        val out = mutableListOf<Message>()
        for (m in messages) {
            when (m.str("role")) {
                "user" -> out.add(Message(role = "user", content = m.str("content") ?: ""))
                "assistant" -> {
                    val text = m.str("content") ?: ""
                    val tools = m["tool_calls"]?.jsonArray?.map { tcEl ->
                        val tc = tcEl.jsonObject
                        val fn = tc["function"]?.jsonObject
                        val raw = fn?.str("arguments") ?: ""
                        val args = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                        ToolChip(
                            id = tc.str("id"),
                            name = fn?.str("name"),
                            args = raw,
                            commands = previewCommands(fn?.str("name"), args),
                            result = results[tc.str("id")],
                        )
                    } ?: emptyList()
                    if (text.isNotEmpty() || tools.isNotEmpty()) {
                        out.add(Message(role = "assistant", content = text, tools = tools))
                    }
                }
                else -> {} // system and stray tool messages render nowhere
            }
        }
        return out
    }

    /** What a tool call moved: the plain action name(s), no shell wrapper. */
    private fun previewCommands(name: String?, args: JsonObject?): List<String> {
        if (args == null) return emptyList()
        return when (name) {
            "motor" -> {
                val action = args.str("action")
                if (action != null) listOf(action) else emptyList()
            }
            "motor_pattern" -> {
                val steps = args["steps"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
                steps.distinct()
            }
            else -> emptyList()
        }
    }

    private fun JsonObject.str(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull

    // ------------------------------------------------------------------- file
    private fun load(): MutableList<StoredChat> {
        cache?.let { return it }
        val list = runCatching {
            json.decodeFromString<StoredChatFile>(file.readText()).chats.toMutableList()
        }.getOrNull() ?: mutableListOf()
        cache = list
        return list
    }

    private fun persist(list: MutableList<StoredChat>) {
        cache = list
        runCatching { file.writeText(json.encodeToString(StoredChatFile(list))) }
    }
}