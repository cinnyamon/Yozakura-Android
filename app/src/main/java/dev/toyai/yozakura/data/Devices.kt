package dev.toyai.yozakura.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The toy devices Yozakura can drive. Two legacy families are built in; the
 * bundled MuSe catalog adds one profile per catalog product, so every device
 * the official app knows can be selected and driven with its exact commands.
 */

/** What kind of control an action is; drives its visual and the AI hints. */
enum class ActionKind { VIBRATION, SUCTION, HEAT, GENERIC }

/**
 * Browse filters for the device catalog, derived from each device's own
 * groups: motor count, and whether it carries suction or heating controls.
 */
enum class CatalogFilter { ALL, ONE_MOTOR, TWO_MOTORS, MANY_MOTORS, SUCTION, HEATING }

/**
 * Name-based browse categories. The vendor titles carry a handful of
 * descriptive names in English and Chinese; Catalog.genresOf maps both
 * languages onto this one chip set.
 */
enum class CatalogGenre { ANY, WEARABLE, ANAL, EGG, RING, COUPLE, ORAL, NIPPLE, PROSTATE }

/** One control a device understands. */
data class ToyAction(
    val id: String,
    val label: String,
    val kind: ActionKind = ActionKind.GENERIC,
    /** RF command byte this action sends; null for legacy actions. */
    val command: Int? = null,
    /** Explicit catalog stop byte; null when the catalog gives none. */
    val stop: Int? = null,
    /** Index of the owning group inside the profile. */
    val group: Int = 0,
    /** Index of the button inside its group. */
    val level: Int = 0,
)

/** A titled block of actions, e.g. Vibration or Suction. */
data class DeviceGroup(val title: String, val actions: List<ToyAction>)

/** A supported device: a legacy family or one catalog product. */
data class DeviceProfile(
    val id: String,
    val name: String,
    val blurb: String,
    val groups: List<DeviceGroup>,
    val imageUrl: String? = null,
    val barcode: String? = null,
    /** Catalog broadcast prefix (hex string), null for legacy families. */
    val prefix: String? = null,
) {
    /** True for catalog devices (id "muse:<barcode>"). */
    val isCatalog: Boolean get() = id.startsWith("muse:")

    fun actionById(action: String): ToyAction? =
        groups.asSequence().flatMap { it.actions }.firstOrNull { it.id == action }

    fun actionIds(): List<String> = groups.flatMap { g -> g.actions.map { it.id } }

    /**
     * Stop byte for an action: the catalog's explicit stop when present,
     * otherwise the conservative fallback for its command family.
     */
    fun stopByteFor(action: String): Int? = actionById(action)?.let {
        it.stop ?: fallbackStop(it.command)
    }
}

/**
 * Conservative stop byte for a command with no explicit catalog stop: each
 * command block stops with its own base byte (0x31-0x39 -> 0x30, 0x41-0x49
 * -> 0x40, 0x91-0x99 -> 0x90, heat 0x25 -> 0x24), everything else stops with
 * the universal 0x00.
 */
fun fallbackStop(command: Int?): Int? = when {
    command == null -> null
    else -> when (command shr 4) {
        3 -> 0x30
        4 -> 0x40
        9 -> 0x90
        0 -> 0x00
        5 -> 0x50
        6 -> 0x60
        2 -> if (command and 1 == 1) command - 1 else 0x00
        else -> 0x00
    }
}

object Devices {

    /** The MuSe / OEM vibration toy Yozakura was built around. */
    val CLASSIC = DeviceProfile(
        id = "classic",
        name = "Original toy",
        blurb = "MuSe-style vibration toy: three speeds plus six patterns.",
        groups = listOf(
            DeviceGroup("Speed", (1..3).map { ToyAction("speed$it", "Speed $it") }),
            DeviceGroup("Patterns", (4..9).map { ToyAction("pattern$it", "Pattern $it") }),
        ),
    )

    /**
     * Generic LoveSpouse-family devices. These speak an RF-style protocol
     * inside BLE advertisements: nine vibration modes, five suction levels and
     * heat on/off. Unverified firmware may not implement all of them; unused
     * buttons simply do nothing on such devices.
     */
    val LOVESPOUSE = DeviceProfile(
        id = "lovespouse",
        name = "LoveSpouse",
        blurb = "Generic LoveSpouse toys: vibration, suction and heat modes.",
        groups = listOf(
            DeviceGroup("Vibration", (1..9).map { ToyAction("v$it", "Vibration $it") }),
            DeviceGroup("Suction", (1..5).map { ToyAction("s$it", "Suction $it") }),
            DeviceGroup("Heat", listOf(
                ToyAction("heat_on", "Heat on"),
                ToyAction("heat_off", "Heat off"),
            )),
        ),
    )

    val ALL = listOf(CLASSIC, LOVESPOUSE)

    /** Bumped once the bundled catalog finishes loading, so screens re-resolve. */
    val catalogReady = MutableStateFlow(false)

    /**
     * Load the bundled catalog once (idempotent, off the main thread). Safe
     * to call from several view models; only the first call parses.
     */
    suspend fun loadCatalog(context: Context) {
        Catalog.load(context)
        catalogReady.value = true
    }

    /**
     * Resolve any device id: the two legacy families first, then the bundled
     * catalog. Null when the id is unknown or the catalog is still loading.
     */
    fun profile(id: String): DeviceProfile? = when {
        id == CLASSIC.id -> CLASSIC
        id == LOVESPOUSE.id -> LOVESPOUSE
        id.startsWith("muse:") -> Catalog.profile(id.removePrefix("muse:"))
        else -> null
    }

    /** Legacy-style resolution with the classic fallback, for old call sites. */
    fun byId(id: String): DeviceProfile = profile(id) ?: CLASSIC

    /**
     * Search the catalog by title, model or barcode (case-insensitive),
     * narrowed by [filter] and [genre] and paged with [offset]/[limit].
     */
    fun searchCatalog(
        query: String,
        filter: CatalogFilter = CatalogFilter.ALL,
        genre: CatalogGenre = CatalogGenre.ANY,
        offset: Int = 0,
        limit: Int = 30,
    ): List<DeviceProfile> = Catalog.search(query, filter, genre, offset, limit)

    /** Total number of catalog products matching [query], [filter] and [genre]. */
    fun catalogMatchCount(
        query: String,
        filter: CatalogFilter = CatalogFilter.ALL,
        genre: CatalogGenre = CatalogGenre.ANY,
    ): Int = Catalog.matchCount(query, filter, genre)

    /**
     * LoveSpouse command byte for an action id, or null when the action
     * belongs to another device. `off` is the universal stop (0x00).
     */
    fun lovespouseCommand(action: String): Int? = when {
        action == "off" -> 0x00
        action == "heat_on" -> 0x25
        action == "heat_off" -> 0x24
        action.length == 2 && action[0] == 'v' ->
            action[1].digitToIntOrNull()?.takeIf { it in 1..9 }
        action.length == 2 && action[0] == 's' ->
            action[1].digitToIntOrNull()?.takeIf { it in 1..5 }?.plus(0x50)
        else -> null
    }
}