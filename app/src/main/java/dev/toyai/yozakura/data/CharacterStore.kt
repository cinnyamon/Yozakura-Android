package dev.toyai.yozakura.data

import android.content.Context
import android.net.Uri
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

    private val app = context.applicationContext
    private val file = File(context.filesDir, "characters.json")
    private val avatarsDir = File(context.filesDir, "avatars")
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
        withAvatar(c).toInfo(builtin, customized)
    }

    /** Copy with the stored avatar file name resolved to a renderable URI. */
    private fun withAvatar(c: LocalCharacter): LocalCharacter {
        val resolved = resolveAvatar(c.avatar)
        return if (resolved == c.avatar) c else c.copy(avatar = resolved)
    }

    /**
     * Uploaded photos live beside the JSON as files/avatars/<character id>.<ext>.
     * Hand back a file:// URI the UI can load; a missing file reads as "no photo"
     * so a stray entry never shows a broken image.
     */
    private fun resolveAvatar(name: String?): String? {
        if (name == null) return null
        val f = File(avatarsDir, name)
        return if (f.isFile) Uri.fromFile(f).toString() else null
    }

    private fun avatarFiles(id: String): List<File> {
        val dir = avatarsDir
        if (!dir.isDirectory) return emptyList()
        val prefix = id + "."
        return dir.listFiles()?.filter { it.name.startsWith(prefix) } ?: emptyList()
    }

    private fun deleteAvatarFiles(id: String) {
        avatarFiles(id).forEach { it.delete() }
    }

    private val mimeExtensions = mapOf(
        "image/png" to ".png",
        "image/jpeg" to ".jpg",
        "image/jpg" to ".jpg",
        "image/webp" to ".webp",
    )

    /**
     * Copy a picked gallery image into the avatars dir under the character's
     * id and return its file name. Returns null when the mime type is not one
     * the rest of the app can show (png, jpeg, webp).
     */
    private fun importAvatar(id: String, source: Uri): String {
        val mime = app.contentResolver.getType(source)?.lowercase()
        val ext = mime?.let { mimeExtensions[it] }
        if (ext == null) {
            throw IllegalArgumentException("Photo must be a png, jpeg or webp image")
        }
        val bytes = app.contentResolver.openInputStream(source)?.use { it.readBytes() }
            ?: throw IllegalArgumentException("Could not read the photo")
        if (bytes.isEmpty()) throw IllegalArgumentException("The photo file is empty")
        if (bytes.size > 8 * 1024 * 1024) {
            throw IllegalArgumentException("Photo must be at most 8 MB")
        }
        avatarsDir.mkdirs()
        deleteAvatarFiles(id)
        val target = File(avatarsDir, "$id$ext")
        target.writeBytes(bytes)
        return target.name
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
            return withAvatar(stored).toInfo(builtin = builtin, customized = builtin)
        }
        val base = Characters.all.firstOrNull { it.id == wanted } ?: Characters.all.first()
        val baseOverride = list.firstOrNull { it.id == base.id }
        return withAvatar(baseOverride ?: base).toInfo(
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
        tagline: String = "",
        tags: List<String> = emptyList(),
        patternTools: Boolean = true,
        avatarUri: Uri? = null,
        removeAvatar: Boolean = false,
    ): LocalCharacter = synchronized(lock) {
        val cleanTagline = tagline.trim()
        if (cleanTagline.length > TAGLINE_MAX) {
            throw IllegalArgumentException("tagline must be at most $TAGLINE_MAX characters")
        }
        val cleanTags = cleanTags(tags)
        val list = load()
        val characterId = id ?: newId(name, list)
        val existing = list.firstOrNull { it.id == characterId }
        var avatar = existing?.avatar
        if (avatarUri != null) {
            avatar = importAvatar(characterId, avatarUri)
        } else if (removeAvatar) {
            deleteAvatarFiles(characterId)
            avatar = null
        }
        val cleaned = LocalCharacter(
            id = characterId,
            name = name.trim(),
            description = description.trim(),
            greeting = greeting.trim(),
            systemPrompt = systemPrompt.trim(),
            temperature = temperature.coerceIn(0f, 1.5f),
            avatar = avatar,
            tagline = cleanTagline,
            tags = cleanTags,
            patternTools = patternTools,
        )
        val idx = list.indexOfFirst { it.id == characterId }
        if (idx >= 0) list[idx] = cleaned else list.add(cleaned)
        persist(list)
        cleaned
    }

    /** Lowercase, trim, cap each tag, drop duplicates and empties, cap the count. */
    private fun cleanTags(raw: List<String>): List<String> {
        val out = mutableListOf<String>()
        for (tag in raw) {
            val clean = tag.trim().lowercase().take(TAG_MAX)
            if (clean.isNotEmpty() && clean !in out) out.add(clean)
            if (out.size > TAGS_MAX) {
                throw IllegalArgumentException("at most $TAGS_MAX tags")
            }
        }
        return out
    }

    companion object {
        const val TAGLINE_MAX = 80
        const val TAG_MAX = 24
        const val TAGS_MAX = 6
    }

    /** Remove an override so a built-in returns to its shipped persona. */
    fun reset(id: String): Boolean = synchronized(lock) {
        if (id !in Characters.builtinIds) return false
        val list = load()
        val changed = list.removeAll { it.id == id }
        if (changed) persist(list)
        deleteAvatarFiles(id)
        changed
    }

    /** Delete a custom character; built-ins are reset, never deleted. */
    fun delete(id: String): Boolean = synchronized(lock) {
        if (id in Characters.builtinIds) return false
        val list = load()
        val changed = list.removeAll { it.id == id }
        if (changed) persist(list)
        deleteAvatarFiles(id)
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
