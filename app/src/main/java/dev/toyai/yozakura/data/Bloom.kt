package dev.toyai.yozakura.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Draw-a-pattern ("Bloom"): a freehand trail drawn on the dial. Distance from
 * the center picks the strength; the trail itself is stored in raw canvas
 * coordinates so the drawing always stays under the thumb. Everything here is
 * pure data and math so the Room card and the Draw screen share one definition
 * of levels and loops.
 */

/** Ring radii in outer-ring units: gentle (1), medium (2), strong (3). */
const val BLOOM_R1 = 0.41f
const val BLOOM_R2 = 0.69f
const val BLOOM_R3 = 1.0f

/** Radius thresholds between speed levels: midpoints between the rings. */
private const val BLOOM_T2 = (BLOOM_R1 + BLOOM_R2) / 2f
private const val BLOOM_T3 = (BLOOM_R2 + BLOOM_R3) / 2f

/** Shortest stroke saved as a pattern, in outer-ring units. */
private const val BLOOM_MIN_STROKE = 0.45f

/** Stored point count for every loop; sampled evenly along its length. */
const val BLOOM_SAMPLES = 96

/** v2 points are freehand [x, y] normalized by the outer ring; v1 were polar [t, r]. */
const val BLOOM_FORMAT_FREEHAND = 2

/**
 * Speed level 1..3 for a radius in outer-ring units. Anything outside the
 * outer ring is still level 3, which is why that ring is only dotted.
 */
fun bloomLevelFor(radius: Float): Int = when {
    radius >= BLOOM_T3 -> 3
    radius >= BLOOM_T2 -> 2
    else -> 1
}

data class BloomPoint(val x: Float, val y: Float)

@Serializable
data class BloomPattern(
    val id: String,
    val name: String,
    /** Legacy polar start angle; always 0 for freehand patterns. */
    val rotation: Float = 0f,
    /** Flat [x0, y0, x1, y1, ...] in outer-ring units, evenly spaced along the trail. */
    val points: List<Float>,
    val durationMs: Long = 6000L,
    val createdAt: Long = 0L,
    val format: Int = 1,
)

/** Point on a stored freehand loop at progress t (0..1), in outer-ring units. */
fun bloomPointAt(points: List<Float>, t: Float): BloomPoint {
    val n = points.size / 2
    if (n == 0) return BloomPoint(0f, 0f)
    if (n == 1) return BloomPoint(points[0], points[1])
    val tt = t.coerceIn(0f, 1f) * (n - 1)
    val i = tt.toInt().coerceAtMost(n - 2)
    val f = tt - i
    val x0 = points[i * 2]
    val y0 = points[i * 2 + 1]
    val x1 = points[i * 2 + 2]
    val y1 = points[i * 2 + 3]
    return BloomPoint(x0 + (x1 - x0) * f, y0 + (y1 - y0) * f)
}

/** Distance from the dial center at progress t, in outer-ring units. */
fun bloomRadiusAt(points: List<Float>, t: Float): Float {
    val p = bloomPointAt(points, t)
    return hypot(p.x, p.y)
}

/** Length of a freehand stroke in outer-ring units. */
private fun strokeLength(raw: List<Float>): Float {
    val n = raw.size / 2
    if (n < 2) return 0f
    var total = 0f
    for (i in 1 until n) {
        val dx = raw[i * 2] - raw[(i - 1) * 2]
        val dy = raw[i * 2 + 1] - raw[(i - 1) * 2 + 1]
        total += hypot(dx, dy)
    }
    return total
}

/** Resample a freehand stroke to [count] points spaced evenly by arc length. */
private fun resampleUniform(raw: List<Float>, count: Int): List<Float> {
    val n = raw.size / 2
    if (n == 0) return emptyList()
    if (n == 1) {
        return List(count * 2) { if (it % 2 == 0) raw[0] else raw[1] }
    }
    val cum = FloatArray(n)
    var total = 0f
    for (i in 1 until n) {
        val dx = raw[i * 2] - raw[(i - 1) * 2]
        val dy = raw[i * 2 + 1] - raw[(i - 1) * 2 + 1]
        total += hypot(dx, dy)
        cum[i] = total
    }
    if (total <= 0f) return emptyList()
    val out = ArrayList<Float>(count * 2)
    var seg = 1
    for (k in 0 until count) {
        val target = total * k / (count - 1)
        while (seg < n - 1 && cum[seg] < target) seg++
        val d0 = cum[seg - 1]
        val d1 = cum[seg]
        val f = if (d1 > d0) ((target - d0) / (d1 - d0)).coerceIn(0f, 1f) else 0f
        val x0 = raw[(seg - 1) * 2]
        val y0 = raw[(seg - 1) * 2 + 1]
        val x1 = raw[seg * 2]
        val y1 = raw[seg * 2 + 1]
        out += x0 + (x1 - x0) * f
        out += y0 + (y1 - y0) * f
    }
    return out
}

/**
 * Turn a finished freehand stroke into a saved loop. Raw points are [x, y]
 * pairs normalized by the outer ring. Returns null for taps or marks too
 * short to read as a pattern.
 */
fun bloomBuildPattern(
    raw: List<Float>,
    durationMs: Long,
    id: String,
    name: String,
    createdAt: Long = System.currentTimeMillis(),
): BloomPattern? {
    val n = raw.size / 2
    if (n < 4) return null
    if (strokeLength(raw) < BLOOM_MIN_STROKE) return null
    val points = resampleUniform(raw, BLOOM_SAMPLES)
    if (points.isEmpty()) return null
    return BloomPattern(id, name, 0f, points, durationMs, createdAt, BLOOM_FORMAT_FREEHAND)
}

/** Convert a v1 polar loop [t, r] into freehand [x, y] around the same dial. */
private fun migrateLegacy(p: BloomPattern): BloomPattern {
    if (p.format >= BLOOM_FORMAT_FREEHAND) return p
    val n = p.points.size / 2
    if (n < 2) return p.copy(rotation = 0f, format = BLOOM_FORMAT_FREEHAND)
    val raw = ArrayList<Float>((n + 1) * 2)
    for (i in 0..n) {
        val src = i % n
        val t = if (i == n) 1f else p.points[src * 2]
        val r = p.points[src * 2 + 1]
        val a = (p.rotation + t) * (2.0 * PI)
        raw += (sin(a) * r).toFloat()
        raw += (-cos(a) * r).toFloat()
    }
    val points = resampleUniform(raw, BLOOM_SAMPLES)
    return p.copy(rotation = 0f, points = points, format = BLOOM_FORMAT_FREEHAND)
}

/** Recorded loops, stored on the phone as one JSON list. */
class BloomLibrary(context: Context) {
    private val prefs = context.getSharedPreferences("blooms", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun all(): List<BloomPattern> =
        (prefs.getString("list", null)
            ?.let { runCatching { json.decodeFromString<List<BloomPattern>>(it) }.getOrNull() }
            ?: emptyList())
            .map(::migrateLegacy)
            .sortedByDescending { it.createdAt }

    private fun persist(items: List<BloomPattern>) {
        prefs.edit().putString("list", json.encodeToString(items)).apply()
    }

    fun save(p: BloomPattern) {
        val items = all().toMutableList()
        val idx = items.indexOfFirst { it.id == p.id }
        if (idx >= 0) items[idx] = p else items.add(0, p)
        persist(items)
    }

    fun delete(id: String) {
        persist(all().filterNot { it.id == id })
    }
}

/** The three built-in dial examples shown under Presets. */
object BloomPresets {
    private fun make(id: String, name: String, durationMs: Long, f: (Float) -> Float): BloomPattern {
        val n = 120
        val raw = ArrayList<Float>(n * 2)
        for (i in 0 until n) {
            val t = i / n.toFloat()
            val a = t * 2.0 * PI
            val r = f(t)
            raw += (sin(a) * r).toFloat()
            raw += (-cos(a) * r).toFloat()
        }
        return BloomPattern(
            id, name, 0f, resampleUniform(raw, BLOOM_SAMPLES), durationMs, 0L,
            BLOOM_FORMAT_FREEHAND,
        )
    }

    val all: List<BloomPattern> = listOf(
        make("preset:rose", "Rose", 6000L) { t ->
            (0.70 + 0.30 * cos(6.0 * PI * t)).toFloat()
        },
        make("preset:orbit", "Orbit", 10000L) { t ->
            (0.72 + 0.26 * sin(4.0 * PI * t)).toFloat()
        },
        make("preset:slow", "Slow bloom", 15000L) { t ->
            (0.68 + 0.20 * cos(4.0 * PI * t)).toFloat()
        },
    )
}
