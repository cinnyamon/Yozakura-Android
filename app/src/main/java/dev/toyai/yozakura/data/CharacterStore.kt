package dev.toyai.yozakura.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * Direct-mode characters: the bundled roster plus the user's overrides of
 * built-ins and their own creations, in one JSON file beside local_chats.json.
 * Server mode keeps the same roster on the backend instead; this store is only
 * read and written when the app talks to a model server directly.
 */
@Serializable
private data class StoredCharacterFile(val characters: List<LocalCharacter> = emptyList())

class CharacterStore(context: Context) {

    private val file = File(context.filesDir, "characters.json")
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }
    private val lock = Any()
    private var cache: MutableList<LocalCharacter>? = null

    // ------------------------------------------------------------------ read
    private fun load(): MutableList<LocalCharacter> {
        cache?.let { return it }
        val list = runCatching {
            json.decodeFromString<StoredCharacterFile>(file.readText()).characters.toMutableList()
        }.getOrNull() ?: mutableListOf()
        cache = list
        return list
    }

    private fun persist(list: MutableList<LocalCharacter>) {
        cache = list
        runCatching { file.writeText(json.encodeToString(StoredCharacterFile(list))) }
    }

    /** Built-ins in roster order (overridden where stored), then customs. */
    private fun merged(): List<Triple<LocalCharacter, Boolean, Boolean>> = synchronized(lock) {
        val stored = load().toList()
        val storedById = stored.associateBy { it.id }
        val out = mutableListOf<Triple<LocalCharacter, Boolean, Boolean>>()
        Characters.all.forEach { base ->
            val override = storedById[base.id]
            if (override != null) out.add(Triple(override, true, true))
            else out.add(Triple(base, true, false))
        }
        stored.filter { it.id !in Characters.builtinIds }
            .forEach { out.add(Triple(it, false, false)) }
        out
    }

    fun allInfo(): List<CharacterInfo> = merged().map { (c, builtin, customized) ->
        c.toInfo(builtin, customized)
    }

    fun get(id: String?): LocalCharacter = synchronized(lock) {
        val wanted = id ?: Characters.DEFAULT_ID
        val stored = load().firstOrNull { it.id == wanted }
        if (stored != null) return stored
        Characters.all.firstOrNull { it.id == wanted } ?: Characters.all.first()
    }

    fun info(id: String?): CharacterInfo {
        val wanted = id ?: Characters.DEFAULT_ID
        val list = synchronized(lock) { load().toList() }
        val stored = list.firstOrNull { it.id == wanted }
        if (stored != null) {
            val builtin = wanted in Characters.builtinIds
            return stored.toInfo(builtin = builtin, customized = builtin)
        }
        val base = Characters.all.firstOrNull { it.id == wanted } ?: Characters.all.first()
        val baseOverride = list.firstOrNull { it.id == base.id }
        return (baseOverride ?: base).toInfo(
            builtin = true,
            customized = baseOverride != null,
        )
    }

    fun exists(id: String): Boolean = synchronized(lock) {
        load().any { it.id == id } || Characters.all.any { it.id == id }
    }

    // ----------------------------------------------------------------- write
    fun save(
        id: String?,
        name: String,
        description: String,
        greeting: String,
        systemPrompt: String,
        temperature: Float,
    ): LocalCharacter = synchronized(lock) {
        val list = load()
        val characterId = id ?: newId(name, list)
        val cleaned = LocalCharacter(
            id = characterId,
            name = name.trim(),
            description = description.trim(),
            greeting = greeting.trim(),
            systemPrompt = systemPrompt.trim(),
            temperature = temperature.coerceIn(0f, 1.5f),
        )
        val idx = list.indexOfFirst { it.id == characterId }
        if (idx >= 0) list[idx] = cleaned else list.add(cleaned)
        persist(list)
        cleaned
    }

    /** Remove an override so a built-in returns to its shipped persona. */
    fun reset(id: String): Boolean = synchronized(lock) {
        if (id !in Characters.builtinIds) return false
        val list = load()
        val changed = list.removeAll { it.id == id }
        if (changed) persist(list)
        changed
    }

    /** Delete a custom character; built-ins are reset, never deleted. */
    fun delete(id: String): Boolean = synchronized(lock) {
        if (id in Characters.builtinIds) return false
        val list = load()
        val changed = list.removeAll { it.id == id }
        if (changed) persist(list)
        changed
    }

    private fun newId(name: String, list: List<LocalCharacter>): String {
        val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "_")
            .trim('_').take(24).ifEmpty { "character" }
        while (true) {
            val id = "custom_${slug}_${UUID.randomUUID().toString().take(4)}"
            if (id !in Characters.builtinIds && list.none { it.id == id }) return id
        }
    }
}
