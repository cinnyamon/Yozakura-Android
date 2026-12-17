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
import kotlinx.coroutines.launch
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

    /** OEM identity prefix inside the manufacturer payload. */
    private val ID = hex("6db643ce97fe427c")

    /**
     * Weibu / LoveSpouse device prefixes. Index -1 in [weibuPrefix] cycles
     * through all of them so an unknown device family still hears the command.
     */
    private val WEIBU_PREFIXES = listOf(
        hex("77624d5345"), // wbMSE
        hex("7762162343"), // wb#C
        hex("776238a545"), // wb8a5E
        hex("776296e533"), // wb96e5
        hex("7762eb67c5"), // wbeb67
    )
    private val WEIBU_SERVICE = android.os.ParcelUuid(
        java.util.UUID.fromString("0000ae8f-0000-1000-8000-00805f9b34fb"),
    )

    /** -1 cycles every known prefix; 0..4 targets one family. */
    var weibuPrefix: Int = -1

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

    /** Keeps pulses alive long enough for the stack to emit real packets. */
    private val scope = kotlinx.coroutines.MainScope()
    private const val PULSE_MS = 260L

    /**
     * Broadcast [action] to the toy. Returns true when at least one advertise
     * started successfully; false means BLE is unavailable (no adapter, BT off,
     * no permission, advertise failed) and the caller should fall back.
     */
    suspend fun send(context: Context, action: String): Boolean = lock.withLock {
        val cmd = COMMANDS[action]
        if (cmd != null) return@withLock sendClassic(context, cmd)
        // Not a classic action: try the Weibu / LoveSpouse protocol.
        val byte = Devices.weibuCommand(action) ?: return@withLock false
        sendWeibu(context, byte)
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
     * The Weibu / LoveSpouse packet: the command byte wrapped in the RF-style
     * encoder, addressed under one of the known device prefixes. When the
     * prefix is unset the app cycles through all families until one responds.
     */
    private var weibuRotate = 0
    private val WEIBU_ADDRESS = hex("112233445566")

    private suspend fun sendWeibu(context: Context, commandByte: Int): Boolean {
        val prefixes = WEIBU_PREFIXES
        val prefix = if (weibuPrefix in prefixes.indices) {
            listOf(prefixes[weibuPrefix])
        } else {
            // Cycle: try every family, newest attempt first.
            val i = weibuRotate++ % prefixes.size
            listOf(prefixes[i])
        }
        var ok = false
        for (p in prefix) {
            val payload = WeibuEncoder.encode(p + WEIBU_ADDRESS, commandByte)
            val data = AdvertiseData.Builder()
                .addManufacturerData(COMPANY_ID, payload)
                .addServiceUuid(WEIBU_SERVICE)
                .setIncludeDeviceName(false)
                .build()
            if (advertise(context, data)) ok = true
        }
        return ok
    }

    /** Shared advertise-once machinery for both packet shapes. */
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
            if (!pulse(advertiser, settings, data)) return false
        }
        return true
    }

    /**
     * One start → keep alive briefly → stop cycle. Stopping the moment the
     * advertise "starts" can beat the first radio event, so the packet stays
     * live for a short window instead; the toy hears it for sure.
     */
    private suspend fun pulse(
        advertiser: android.bluetooth.le.BluetoothLeAdvertiser,
        settings: AdvertiseSettings,
        data: AdvertiseData,
    ): Boolean = suspendCancellableCoroutine { cont ->
        lateinit var callback: AdvertiseCallback
        callback = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
                if (cont.isActive) cont.resume(true)
                scope.launch {
                    kotlinx.coroutines.delay(PULSE_MS)
                    runCatching { advertiser.stopAdvertising(callback) }
                }
            }
            override fun onStartFailure(errorCode: Int) {
                if (cont.isActive) cont.resume(false)
            }
        }
        cont.invokeOnCancellation { runCatching { advertiser.stopAdvertising(callback) } }
        val started = runCatching { advertiser.startAdvertising(settings, data, callback) }.isSuccess
        if (!started && cont.isActive) cont.resume(false)
    }
}