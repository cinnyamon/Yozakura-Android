package dev.toyai.yozakura.data

/**
 * The toy devices Yozakura can drive. Each profile lists the actions its
 * firmware understands; the encoder in [ToyBle] turns an action id into the
 * right Bluetooth advertisement for the selected profile.
 */

/** One control a device understands. */
data class ToyAction(val id: String, val label: String)

/** A titled block of actions, e.g. Vibration or Suction. */
data class DeviceGroup(val title: String, val actions: List<ToyAction>)

/** A supported device family. */
data class DeviceProfile(
    val id: String,
    val name: String,
    val blurb: String,
    val groups: List<DeviceGroup>,
)

object Devices {

    /** The MuSe / OEM vibration toy Yozakura was built around. */
    val CLASSIC = DeviceProfile(
        id = "classic",
        name = "Original toy",
        blurb = "The MuSe-style vibration toy: three speeds plus six built-in patterns.",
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

    fun byId(id: String): DeviceProfile = ALL.firstOrNull { it.id == id } ?: CLASSIC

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