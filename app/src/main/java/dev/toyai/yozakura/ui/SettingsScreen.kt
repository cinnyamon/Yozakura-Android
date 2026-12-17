package dev.toyai.yozakura.ui

import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.Bluetooth
import com.composables.icons.lucide.BluetoothConnected
import com.composables.icons.lucide.BluetoothOff
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Lucide
import dev.toyai.yozakura.data.ToyBle
import kotlinx.coroutines.launch

/**
 * Setup, kept to four quiet menus: Connectivity, Device, Appearance, Test.
 * Bluetooth status re-reads from a system broadcast, so turning Bluetooth on
 * from the dialog updates the card without restarting the app.
 */
@Composable
fun SettingsScreen(vm: ChatViewModel) {
    val health by vm.health.collectAsState()
    val context = LocalContext.current
    var url by remember { mutableStateOf(vm.settings.baseUrl) }
    var btTick by remember { mutableStateOf(0) }

    // Re-read Bluetooth state whenever the system says it changed.
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) { btTick++ }
        }
        context.registerReceiver(receiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
        onDispose { context.unregisterReceiver(receiver) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
    ) {
        Text("Setup", style = MaterialTheme.typography.titleLarge,
             modifier = Modifier.padding(bottom = 14.dp))

        ConnectivityCard(vm, url, { url = it }, btTick, { btTick++ }, health)
        Spacer(Modifier.height(14.dp))
        DeviceCard(vm)
        Spacer(Modifier.height(14.dp))
        AppearanceCard(vm)
        Spacer(Modifier.height(14.dp))
        TestCard()
        Spacer(Modifier.height(20.dp))
    }
}
/** Which toy family this phone drives, and (for Weibu) which prefix family. */
@Composable
private fun DeviceCard(vm: ChatViewModel) {
    val deviceId by vm.deviceId.collectAsState()
    val prefix by vm.weibuPrefix.collectAsState()
    val familyNames = listOf("wbMSE", "wb#C", "wb8a5E", "wb96e5", "wbeb67")

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(16.dp),
    ) {
        Column {
            Text("Device", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(10.dp))

            dev.toyai.yozakura.data.Devices.ALL.forEach { profile ->
                val selected = deviceId == profile.id
                val shape = RoundedCornerShape(12.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(if (selected) Yozakura.Blossom.copy(alpha = 0.10f) else Yozakura.Panel)
                        .border(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) Yozakura.Blossom else Yozakura.Line,
                            shape = shape,
                        )
                        .clickable { vm.setDevice(profile.id) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(profile.name, color = Yozakura.Paper,
                             fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(profile.blurb, color = Yozakura.Dim, fontSize = 11.sp)
                    }
                    if (selected) {
                        Icon(Lucide.Check, contentDescription = null,
                             tint = Yozakura.Blossom, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            if (deviceId == "weibu") {
                Text("Prefix family", color = Yozakura.Dim, fontSize = 11.sp,
                     fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    val chipShape = RoundedCornerShape(9.dp)
                    @Composable
                    fun chip(label: String, on: Boolean, onClick: () -> Unit) {
                        Text(
                            label,
                            color = if (on) Yozakura.Blossom else Yozakura.Soft,
                            fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(chipShape)
                                .background(if (on) Yozakura.Blossom.copy(alpha = 0.12f) else Yozakura.Panel)
                                .border(
                                    width = 1.dp,
                                    color = if (on) Yozakura.Blossom else Yozakura.Line,
                                    chipShape,
                                )
                                .clickable(onClick = onClick)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                    chip("Auto", prefix == -1) { vm.setWeibuPrefix(-1) }
                    familyNames.forEachIndexed { i, name ->
                        chip(name, prefix == i) { vm.setWeibuPrefix(i) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Not sure? Keep Auto: Yozakura tries every known family " +
                        "until one responds.",
                    color = Yozakura.Dim, fontSize = 11.sp,
                )
            }
        }
    }
}

/** Server URL, connection status, and the Bluetooth controls. */
@Composable
private fun ConnectivityCard(
    vm: ChatViewModel,
    url: String,
    onUrlChange: (String) -> Unit,
    btTick: Int,
    onBtTick: () -> Unit,
    health: String?,
) {
    @Suppress("UNUSED_EXPRESSION") btTick
    var saved by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(16.dp),
    ) {
        Column {
            Text("Connectivity", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.Canvas(modifier = Modifier.size(8.dp)) {
                    drawCircle(if (health != null) Yozakura.Jade else Yozakura.EmberHi)
                }
                Spacer(Modifier.size(8.dp))
                Text(
                    if (health != null) "Connected" else "Not connected",
                    color = if (health != null) Yozakura.Jade else Yozakura.Blush,
                    fontSize = 13.sp,
                )
            }
            if (health != null) {
                Text(health!!, color = Yozakura.Dim, fontSize = 11.sp,
                     maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = url,
                onValueChange = onUrlChange,
                label = { Text("Server URL", color = Yozakura.Dim) },
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Yozakura.Panel,
                    unfocusedContainerColor = Yozakura.Panel,
                    focusedIndicatorColor = Yozakura.Blossom,
                    unfocusedIndicatorColor = Yozakura.Line,
                    cursorColor = Yozakura.Blossom,
                    focusedTextColor = Yozakura.Paper,
                    unfocusedTextColor = Yozakura.Paper,
                    focusedLabelColor = Yozakura.Blossom,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        vm.settings.baseUrl = url.trim().trimEnd('/')
                        ServiceLocator.api.baseUrl = vm.settings.baseUrl
                        vm.clearError()
                        vm.refreshChats()
                        saved = true
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Yozakura.Blossom, contentColor = Color(0xFF2A0F1D),
                    ),
                ) { Text("Save") }
                Button(
                    onClick = {
                        vm.settings.baseUrl = url.trim().trimEnd('/')
                        ServiceLocator.api.baseUrl = vm.settings.baseUrl
                        vm.init()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Yozakura.Panel2, contentColor = Yozakura.Paper,
                    ),
                ) { Text("Test") }
            }
            if (saved) {
                Spacer(Modifier.height(6.dp))
                Text("Saved.", color = Yozakura.Jade, fontSize = 12.sp)
            }

            Spacer(Modifier.height(16.dp))
            BluetoothRow(onBtTick)
        }
    }
}

/** Bluetooth status plus the two fix buttons, only when something is missing. */
@Composable
private fun BluetoothRow(onBtTick: () -> Unit) {
    val context = LocalContext.current
    val adapter = ToyBle.adapter(context)
    val supported = adapter != null
    val enabled = adapter?.isEnabled == true
    val missing = ToyBle.missingPermissions(context)
    val ready = ToyBle.isReady(context)

    val (statusText, statusColor) = when {
        !supported -> "No Bluetooth" to Yozakura.Blush
        !enabled -> "Bluetooth off" to Yozakura.Lantern
        missing.isNotEmpty() -> "Permission needed" to Yozakura.Lantern
        else -> "Connected" to Yozakura.Jade
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { onBtTick() }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            when {
                !supported || !enabled -> Lucide.BluetoothOff
                ready -> Lucide.BluetoothConnected
                else -> Lucide.Bluetooth
            },
            contentDescription = null,
            tint = statusColor,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.size(8.dp))
        Text("Bluetooth", color = Yozakura.Paper, fontSize = 14.sp,
             fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        Text(statusText, color = statusColor, fontSize = 12.sp)
    }

    if (ready) return
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (supported && !enabled) {
            Button(
                onClick = {
                    runCatching { context.startActivity(ToyBle.enableIntent()) }
                    // The state broadcast refreshes the row; no restart needed.
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Yozakura.Panel2, contentColor = Yozakura.Paper,
                ),
            ) { Text("Enable") }
        }
        if (supported && enabled && missing.isNotEmpty() &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        ) {
            Button(
                onClick = { permissionLauncher.launch(missing.toTypedArray()) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Yozakura.Panel2, contentColor = Yozakura.Paper,
                ),
            ) { Text("Grant") }
        }
    }
}

/** Material You colors from the phone's wallpaper, Android 12+ only. */
@Composable
private fun AppearanceCard(vm: ChatViewModel) {
    val dynamic by vm.dynamicColors.collectAsState()
    val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(16.dp),
    ) {
        Column {
            Text("Appearance", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Material You", color = Yozakura.Paper, fontSize = 14.sp,
                         fontWeight = FontWeight.SemiBold)
                    Text(
                        if (supported) "Colors from your wallpaper."
                        else "Needs Android 12 or newer.",
                        color = Yozakura.Dim, fontSize = 12.sp,
                    )
                }
                Switch(
                    checked = dynamic && supported,
                    onCheckedChange = { vm.setDynamicColors(it) },
                    enabled = supported,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Yozakura.Ink,
                        checkedTrackColor = Yozakura.Blossom,
                    ),
                )
            }
        }
    }
}

/** One-shot pulse to check the toy responds to this phone. */
@Composable
private fun TestCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(16.dp),
    ) {
        Column {
            Text("Test", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = {
                        result = null
                        scope.launch {
                            val ok = ToyBle.send(context, "speed1")
                            result = if (ok) "Sent" else "Failed"
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Yozakura.Jade.copy(alpha = 0.15f),
                        contentColor = Yozakura.Jade,
                    ),
                ) { Text("Send speed 1") }
                result?.let {
                    Spacer(Modifier.size(10.dp))
                    Text(it, color = Yozakura.Jade, fontSize = 12.sp)
                }
            }
        }
    }
}
