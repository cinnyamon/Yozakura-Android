package dev.toyai.yozakura.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * A motor pattern the AI created (or the user saved): a list of toy actions
 * cycled at a fixed interval for a fixed total duration, then off.
 * `speed` is the user's time multiplier, 0.5 to 2.0.
 */
@Serializable
data class SavedPattern(
    val id: String,
    val name: String,
    val steps: List<String>,
    val intervalMs: Long,
    val durationMs: Long,
    val randomOrder: Boolean = false,
    val maxIntervalMs: Long = 0,
    val speed: Float = 1.0f,
    val favorite: Boolean = false,
    val createdAt: Long = 0,
)

/**
 * Pattern storage on the phone. Preferences hold one JSON list; patterns are
 * small and few, so a database would be overkill.
 */
class PatternLibrary(context: Context) {
    private val prefs = context.getSharedPreferences("patterns", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun all(): List<SavedPattern> =
        (prefs.getString("list", null)?.let { runCatching { json.decodeFromString<List<SavedPattern>>(it) }.getOrNull() }
            ?: emptyList())
            .sortedWith(compareByDescending<SavedPattern> { it.favorite }.thenByDescending { it.createdAt })

    private fun persist(items: List<SavedPattern>) {
        prefs.edit().putString("list", json.encodeToString(items)).apply()
    }

    /** Insert or replace by id. */
    fun save(p: SavedPattern) {
        val items = all().toMutableList()
        val idx = items.indexOfFirst { it.id == p.id }
        if (idx >= 0) items[idx] = p else items.add(0, p)
        persist(items)
    }

    /**
     * Store a pattern the AI just created. Identical step/interval/duration
     * combinations collapse into the existing entry so a repeated request does
     * not spam the library.
     */
    fun findOrCreate(
        steps: List<String>,
        intervalMs: Long,
        durationMs: Long,
        randomOrder: Boolean,
        maxIntervalMs: Long,
        name: String,
    ): SavedPattern {
        val twin = all().firstOrNull {
            it.steps == steps && it.intervalMs == intervalMs &&
                it.durationMs == durationMs && it.randomOrder == randomOrder
        }
        if (twin != null) return twin
        val p = SavedPattern(
            id = java.util.UUID.randomUUID().toString(),
            name = name,
            steps = steps,
            intervalMs = intervalMs,
            durationMs = durationMs,
            randomOrder = randomOrder,
            maxIntervalMs = maxIntervalMs,
            createdAt = System.currentTimeMillis(),
        )
        save(p)
        return p
    }

    fun delete(id: String) = persist(all().filterNot { it.id == id })

    fun toggleFavorite(id: String) {
        persist(all().map { if (it.id == id) it.copy(favorite = !it.favorite) else it })
    }

    fun setSpeed(id: String, speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        persist(all().map { if (it.id == id) it.copy(speed = clamped) else it })
    }
}