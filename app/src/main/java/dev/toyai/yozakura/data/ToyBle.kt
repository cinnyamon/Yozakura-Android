package dev.toyai.yozakura.data

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume

/**
 * The toy is a passive BLE receiver: it listens for advertisements whose
 * manufacturer data begins with its identity prefix and executes the 3-byte
 * command at the end. The PC's `toyctl` broadcasts those exact packets with
 * btmgmt - the phone can advertise them itself with BluetoothLeAdvertiser,
 * so motor control no longer needs the server at all.
 *
 * Packets captured from the official app (MuSe/Galaku/Leten-style OEM platform):
 *   AD structure: len 0x0e, type 0xff (manufacturer specific),
 *   company id ff 00 (LE), payload 6db643ce97fe427c + <3-byte command>.
 */
object ToyBle {

    private const val COMPANY_ID = 0x00FF

    /** Channel key for this phone's own selected device. */
    const val CHANNEL_LOCAL = "local"

    /** Channel key for commands a friend sent us to run on our toy. */
    const val CHANNEL_FRIEND = "friend"

    /** OEM identity prefix inside the manufacturer payload. */
    private val ID = hex("6db643ce97fe427c")

    /**
     * LoveSpouse device prefixes. Index -1 in [lovespousePrefix] cycles
     * through all of them so an unknown device family still hears the command.
     * New families are appended so saved index choices keep meaning the same.
     */
    private val LS_PREFIXES = listOf(
        hex("77624d5345"), // wbMSE
        hex("7762162343"), // wb#C
        hex("776238a545"), // wb8a5E
        hex("776296e533"), // wb96e5
        hex("7762eb67c5"), // wbeb67
        hex("77624b9665"), // wbK96e
        hex("7762737079"), // wbspy
    )

    /** Same list as hex strings, for pinning by catalog prefix. */
    private val LS_PREFIX_HEX = listOf(
        "77624d5345", "7762162343", "776238a545",
        "776296e533", "7762eb67c5", "77624b9665", "7762737079",
    )
    private val LS_SERVICE = android.os.ParcelUuid(
        java.util.UUID.fromString("0000ae8f-0000-1000-8000-00805f9b34fb"),
    )

    /** -1 cycles every known prefix; 0..6 targets one family. */
    var lovespousePrefix: Int = -1

    /** Same command bytes as /usr/local/bin/toyctl on the PC. */
    private val COMMANDS = mapOf(
        "speed1" to hex("e49c6c"),
        "speed2" to hex("e7075e"),
        "speed3" to hex("e68e4f"),
        "off" to hex("e5157d"),
        "pattern4" to hex("e1313b"),
        "pattern5" to hex("e0b82a"),
        "pattern6" to hex("e32318"),
        "pattern7" to hex("e2aa09"),
        "pattern8" to hex("ed5df1"),
        "pattern9" to hex("ecd4e0"),
    )

    /**
     * Advertise once per command. The phone radio is close and strong, so a
     * single advertisement is enough; repeats only add latency.
     */
    private const val REPEATS = 1

    private fun hex(s: String): ByteArray =
        s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    fun adapter(context: Context): BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    /** True when the device can plausibly advertise (hardware + enabled + permitted). */
    fun isReady(context: Context): Boolean {
        val adapter = adapter(context) ?: return false
        if (!adapter.isEnabled) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!hasPerm(context, Manifest.permission.BLUETOOTH_ADVERTISE) ||
                !hasPerm(context, Manifest.permission.BLUETOOTH_CONNECT)
            ) return false
        }
        return adapter.bluetoothLeAdvertiser != null
    }

    private fun hasPerm(context: Context, perm: String): Boolean =
        context.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED

    /** Runtime permissions to request on Android 12+ (empty on older releases). */
    fun missingPermissions(context: Context): List<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT)
                .filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        } else emptyList()

    fun enableIntent(): Intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)

    private val lock = Mutex()

    /** Keep each pulse alive long enough for the stack to emit real packets. */
    private const val PULSE_MS = 260L

    /** Dwell per prefix while cycling families in one LoveSpouse dispatch. */
    private const val LS_DWELL_MS = 300L

    /**
     * Broadcast [action] to the toy. Returns true when at least one advertise
     * started successfully; false means BLE is unavailable (no adapter, BT off,
     * no permission, advertise failed) and the caller should fall back.
     */
    suspend fun send(context: Context, action: String): Boolean = lock.withLock {
        val cmd = COMMANDS[action]
        if (cmd != null) return@withLock sendClassic(context, cmd)
        // Not a classic action: try the LoveSpouse protocol.
        val byte = Devices.lovespouseCommand(action) ?: return@withLock false
        sendLovespouse(context, byte)
    }

    /** The original MuSe-style packet: identity prefix plus 3-byte command. */
    private suspend fun sendClassic(context: Context, cmd: ByteArray): Boolean {
        val data = AdvertiseData.Builder()
            .addManufacturerData(COMPANY_ID, ID + cmd)
            .setIncludeDeviceName(false)
            .build()
        return advertise(context, data)
    }

    /**
     * The LoveSpouse packet: the command byte wrapped in the RF-style
     * encoder, addressed under the device's 5-byte broadcast prefix (prefix
     * only; the encoder already emits the full 11-byte frame). When the
     * prefix is unset the app cycles every known family inside this one
     * dispatch, so the device hears the command whatever its prefix, instead
     * of one random family per command (which made patterns land on the
     * wrong prefix).
     */
    private suspend fun sendLovespouse(context: Context, commandByte: Int): Boolean {
        val prefix = if (lovespousePrefix in LS_PREFIXES.indices) {
            LS_PREFIX_HEX[lovespousePrefix]
        } else {
            null
        }
        return sendRfByte(context, commandByte, prefix)
    }

    /**
     * Catalog dispatch: one explicit RF command byte under the device's own
     * prefix when known, otherwise every known family in turn.
     */
    suspend fun sendRf(context: Context, command: Int, prefix: String?): Boolean =
        lock.withLock { sendRfByte(context, command, prefix) }

    /**
     * Stop whatever is running on [channel] by sending the stop byte remembered
     * for its last action, falling back to the universal 0x00.
     */
    suspend fun sendStop(context: Context, channel: String): Boolean = lock.withLock {
        val last = lastStops[channel]
        if (last == null) sendRfByte(context, 0x00, null)
        else sendRfByte(context, last.first, last.second)
    }

    /** Remember the stop byte of the last RF action fired on [channel]. */
    fun rememberStop(channel: String, stop: Int?, prefix: String?) {
        if (stop != null) lastStops[channel] = stop to prefix
    }

    /** Stop bytes remembered per channel: channel -> (stop byte, prefix). */
    private val lastStops = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, String?>>()

    /** Encode one command byte under [prefix] (hex) and advertise it. */
    private suspend fun sendRfByte(context: Context, command: Int, prefix: String?): Boolean {
        val prefixes = if (prefix != null) {
            listOf(hex(prefix))
        } else {
            LS_PREFIXES
        }
        var ok = false
        for (p in prefixes) {
            val payload = LoveSpouseEncoder.encode(p, command)
            val data = AdvertiseData.Builder()
                .addManufacturerData(COMPANY_ID, payload)
                .addServiceUuid(LS_SERVICE)
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false)
                .build()
            if (advertiseLs(context, data)) ok = true
        }
        return ok
    }

    /**
     * LoveSpouse advertiser settings, matching the reference implementations
     * (official BeaconManager, lovespouse-controller): connectable, high tx
     * power, no timeout (we stop it ourselves). The mode stays LOW_LATENCY on
     * purpose: it is the only shape verified to put packets on air within a
     * short dwell on real hardware, while BALANCED's first packet can arrive
     * later than the dwell window.
     */
    private suspend fun advertiseLs(context: Context, data: AdvertiseData): Boolean {
        val adapter = adapter(context) ?: return false
        if (!adapter.isEnabled) return false
        val advertiser = adapter.bluetoothLeAdvertiser ?: return false
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setConnectable(true)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .setTimeout(0) // we stop it ourselves after the dwell
            .build()
        return pulse(advertiser, settings, data, LS_DWELL_MS)
    }

    /** Advertise-once machinery for the verified classic packet shape. */
    private suspend fun advertise(context: Context, data: AdvertiseData): Boolean {
        val adapter = adapter(context) ?: return false
        if (!adapter.isEnabled) return false
        val advertiser = adapter.bluetoothLeAdvertiser ?: return false
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .setTimeout(0) // we stop it ourselves after the pulse
            .build()
        repeat(REPEATS) {
            if (!pulse(advertiser, settings, data, PULSE_MS)) return false
        }
        return true
    }

    /**
     * One start → stay live → stop cycle. The dwell must finish before the
     * next command can start: starting a new advertisement while the old one
     * is still running makes the advertiser reject or drop it, which is what
     * made rapid speed switches arrive late or not at all. The caller holds
     * the send lock across the whole pulse, so pulses never overlap.
     */
    private suspend fun pulse(
        advertiser: android.bluetooth.le.BluetoothLeAdvertiser,
        settings: AdvertiseSettings,
        data: AdvertiseData,
        dwellMs: Long,
    ): Boolean {
        lateinit var callback: AdvertiseCallback
        val started = suspendCancellableCoroutine { cont ->
            callback = object : AdvertiseCallback() {
                override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
                    if (cont.isActive) cont.resume(true)
                }
                override fun onStartFailure(errorCode: Int) {
                    if (cont.isActive) cont.resume(false)
                }
            }
            cont.invokeOnCancellation {
                runCatching { advertiser.stopAdvertising(callback) }
            }
            val ok = runCatching {
                advertiser.startAdvertising(settings, data, callback)
            }.isSuccess
            if (!ok && cont.isActive) cont.resume(false)
        }
        if (!started) return false
        try {
            delay(dwellMs)
        } finally {
            runCatching { advertiser.stopAdvertising(callback) }
        }
        return true
    }
}