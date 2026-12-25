package dev.toyai.yozakura.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

/**
 * The bundled MuSe catalog: one JSON asset with every product the official
 * app knows, deduplicated into shared command templates. Profiles are built
 * lazily per barcode and cached, so picking a device is cheap and the whole
 * catalog is never held as objects.
 */

@Serializable
private class CatalogFile(
    val version: Int = 1,
    val templates: Map<String, Template> = emptyMap(),
    val products: List<Product> = emptyList(),
)

@Serializable
private class Template(
    val name: String = "",
    val groups: List<Group> = emptyList(),
)

@Serializable
private class Group(
    val name: String = "",
    val special: Int = 0,
    val buttons: List<Button> = emptyList(),
)

@Serializable
private class Button(
    val name: String = "",
    val cmd: String = "",
    val stop: String = "",
)

@Serializable
private class Product(
    val barcode: String,
    val title: String = "",
    val model: String = "",
    val image: String = "",
    val prefix: String = "",
    val template: Int = 0,
    val wireless: String = "",
    val bleName: String = "",
    val funcs: List<String> = emptyList(),
)

object Catalog {

    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    private var products: List<Product> = emptyList()
    private var byBarcode: Map<String, Product> = emptyMap()
    private var templates: Map<String, Template> = emptyMap()
    private val profileCache = ConcurrentHashMap<String, DeviceProfile>()

    /** Number of products in the catalog; 0 until loaded. */
    val count: Int get() = products.size

    /** Parse the asset once. Repeated calls are cheap no-ops. */
    suspend fun load(context: Context) = mutex.withLock {
        if (byBarcode.isNotEmpty()) return@withLock
        val text = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open("muse_catalog.json").use { input ->
                    input.readBytes().toString(Charsets.UTF_8)
                }
            }.getOrNull()
        } ?: return@withLock
        val file = runCatching {
            json.decodeFromString(CatalogFile.serializer(), text)
        }.getOrNull() ?: return@withLock
        products = file.products.filter { it.barcode.isNotBlank() }
        byBarcode = products.associateBy { it.barcode }
        templates = file.templates
    }

    /** Build (and cache) the profile for one barcode, or null when unknown. */
    fun profile(barcode: String): DeviceProfile? {
        // Before the catalog finishes loading we cannot tell "unknown" from
        // "not parsed yet", so never cache a miss during that window.
        if (byBarcode.isEmpty()) return null
        return profileCache.getOrPut(barcode) { buildProfile(barcode) ?: PLACEHOLDER }
            .takeIf { it !== PLACEHOLDER }
    }

    private val PLACEHOLDER = DeviceProfile(
        id = "muse:__missing__", name = "", blurb = "", groups = emptyList(),
    )

    /**
     * Search by title, model or barcode, narrowed by [filter] and [genre] and
     * paged: skips the first [offset] matches and returns at most [limit].
     */
    fun search(
        query: String,
        filter: CatalogFilter,
        genre: CatalogGenre,
        offset: Int,
        limit: Int,
    ): List<DeviceProfile> {
        val q = query.trim().lowercase()
        val out = ArrayList<DeviceProfile>()
        var skipped = 0
        for (p in products) {
            if (!matches(p, q)) continue
            if (!matchesGenre(p, genre)) continue
            val prof = profile(p.barcode) ?: continue
            if (!matchesFilter(prof, filter)) continue
            if (skipped < offset) { skipped++; continue }
            out.add(prof)
            if (out.size >= limit) break
        }
        return out
    }

    /** How many products match [query], [filter] and [genre]; drives paging. */
    fun matchCount(query: String, filter: CatalogFilter, genre: CatalogGenre): Int {
        val q = query.trim().lowercase()
        var n = 0
        for (p in products) {
            if (!matches(p, q)) continue
            if (!matchesGenre(p, genre)) continue
            val prof = profile(p.barcode) ?: continue
            if (matchesFilter(prof, filter)) n++
        }
        return n
    }

    /** Name-based categories; ANY accepts every product. */
    private fun matchesGenre(p: Product, g: CatalogGenre): Boolean =
        g == CatalogGenre.ANY || genresOf(p.title).contains(g)

    /**
     * Name-based categories straight from the vendor title. The descriptive
     * names are scarce and bilingual, so Chinese keywords carry their English
     * gloss in the comment and both languages feed the one chip set.
     */
    private fun genresOf(title: String): Set<CatalogGenre> {
        val t = title.lowercase()
        val out = mutableSetOf<CatalogGenre>()
        // wear(pable) · panty/underwear · 穿戴 wearable · 内裤 panty
        if ("wear" in t || "panty" in t || "underwear" in t || "穿戴" in title || "内裤" in title)
            out += CatalogGenre.WEARABLE
        // anal · plug · 肛 anal plug · 后庭 backdoor
        if ("anal" in t || "plug" in t || "肛" in title || "后庭" in title)
            out += CatalogGenre.ANAL
        // ring · cock ring · 环 ring · 锁精环 cock ring
        if ("ring" in t || "环" in title) out += CatalogGenre.RING
        // egg · 跳蛋/蛋 jump egg
        if ("egg" in t || "跳蛋" in title || "蛋" in title) out += CatalogGenre.EGG
        // couple · 情侣/夫妻/伴侣 couple, spouse
        if ("couple" in t || "情侣" in title || "夫妻" in title || "伴侣" in title)
            out += CatalogGenre.COUPLE
        // lick · tongue · suck · oral · 舔 lick · 舌 tongue · 吮 suck
        if ("lick" in t || "tongue" in t || "suck" in t || "oral" in t ||
            "舔" in title || "舌" in title || "吮" in title)
            out += CatalogGenre.ORAL
        // nipple · breast · 乳夹 nipple clamp
        if ("nipple" in t || "breast" in t || "乳" in title) out += CatalogGenre.NIPPLE
        // prostate · for men · 前列腺 prostate massager
        if ("prostate" in t || "men's" in t || "for men" in t || "前列腺" in title)
            out += CatalogGenre.PROSTATE
        return out
    }

    /** Suction shows up as a suction-kind action or a group named for it. */
    private fun matchesFilter(p: DeviceProfile, f: CatalogFilter): Boolean = when (f) {
        CatalogFilter.ALL -> true
        CatalogFilter.ONE_MOTOR -> p.groups.size == 1
        CatalogFilter.TWO_MOTORS -> p.groups.size == 2
        CatalogFilter.MANY_MOTORS -> p.groups.size >= 3
        CatalogFilter.SUCTION -> p.groups.any { g ->
            g.actions.any { it.kind == ActionKind.SUCTION } ||
                g.title.lowercase().let { t -> t.contains("suck") || t.contains("pull") }
        }
        CatalogFilter.HEATING -> p.groups.any { g -> g.actions.any { it.kind == ActionKind.HEAT } }
    }

    private fun matches(p: Product, q: String): Boolean =
        q.isEmpty() ||
            p.title.lowercase().contains(q) ||
            p.model.lowercase().contains(q) ||
            p.barcode.contains(q, ignoreCase = true)

    // ------------------------------------------------------------- building

    private fun buildProfile(barcode: String): DeviceProfile? {
        val p = byBarcode[barcode] ?: return null
        val groups = buildGroups(p)
        val name = p.title.ifBlank { p.model.ifBlank { "Device ${p.barcode}" } }
        val controls = groups.sumOf { it.actions.size }
        val prefixText = p.prefix.ifBlank { null }
        return DeviceProfile(
            id = "muse:$barcode",
            name = name,
            blurb = buildString {
                append("Barcode $barcode")
                if (prefixText != null) append(" · $prefixText")
                append(" · $controls controls")
            },
            groups = groups,
            imageUrl = p.image.ifBlank { null },
            barcode = p.barcode,
            prefix = p.prefix.ifBlank { null },
        )
    }

    private fun buildGroups(p: Product): List<DeviceGroup> {
        val template = templates[p.template.toString()]
        val explicit = template?.groups?.filter { g -> g.buttons.isNotEmpty() }
        if (!explicit.isNullOrEmpty()) {
            return explicit.mapIndexed { gi, g ->
                DeviceGroup(
                    title = g.name.ifBlank { "Group ${gi + 1}" },
                    actions = g.buttons.mapIndexed { bi, b ->
                        val cmd = b.cmd.trim().toIntOrNull(16)
                        ToyAction(
                            id = "g${gi}b$bi",
                            label = b.name.ifBlank { "Button ${bi + 1}" },
                            kind = kindOf(cmd),
                            command = cmd,
                            stop = parseStop(b.stop),
                            group = gi,
                            level = bi,
                        )
                    },
                )
            }
        }
        // Templates without usable buttons fall back to conservative generic
        // banks, so every product still has something sensible to drive.
        return fallbackGroups(p.template)
    }

    /** Only a two-digit hex value is an explicit stop; NO / NOV / empty mean none. */
    private fun parseStop(raw: String): Int? {
        val s = raw.trim()
        if (s.length != 2) return null
        return s.toIntOrNull(16)?.takeIf { s.all { c -> c.isDigit() || c.lowercaseChar() in 'a'..'f' } }
    }

    private fun kindOf(cmd: Int?): ActionKind = when {
        cmd == null -> ActionKind.GENERIC
        cmd in 0x24..0x29 -> ActionKind.HEAT
        (cmd shr 4) in intArrayOf(0, 3, 4) && (cmd and 0x0F) in 1..9 -> ActionKind.VIBRATION
        (cmd shr 4) == 5 -> ActionKind.SUCTION
        else -> ActionKind.GENERIC
    }

    /**
     * Fallback banks for the empty-template products, mirroring the official
     * app's classic templates: one vibration bank by default, dual-motor
     * templates get an A/B split, 12-button templates stay six per channel.
     */
    private fun fallbackGroups(template: Int): List<DeviceGroup> = when (template) {
        2 -> listOf(bank("Extension", 0, 0x31..0x39))
        3, 4, 5 -> listOf(
            bank("Motor A", 0, 0x31..0x39),
            bank("Motor B", 1, 0x41..0x49),
        )
        9 -> listOf(
            bank("Motor A", 0, 0x31..0x39),
            bank("Motor B", 1, 0x41..0x46),
        )
        12 -> listOf(bank("Vibration", 0, 0x31..0x36))
        13 -> listOf(
            bank("Top", 0, 0x31..0x36),
            bank("Bottom", 1, 0x41..0x46),
        )
        16 -> listOf(
            bank("Top", 0, 0x31..0x39),
            bank("Bottom", 1, 0x41..0x49),
        )
        else -> listOf(bank("Vibration", 0, 0x31..0x39))
    }

    private fun bank(title: String, gi: Int, cmds: IntRange): DeviceGroup = DeviceGroup(
        title = title,
        actions = cmds.mapIndexed { bi, cmd ->
            ToyAction(
                id = "g${gi}b$bi",
                label = "Mode ${cmd and 0x0F}",
                kind = kindOf(cmd),
                command = cmd,
                stop = parseStop(""),
                group = gi,
                level = bi,
            )
        },
    )
}