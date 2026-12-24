package dev.toyai.yozakura.ui

import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember

import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.composables.icons.lucide.Bluetooth
import com.composables.icons.lucide.BluetoothConnected
import com.composables.icons.lucide.BluetoothOff
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Palette
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Vibrate
import com.composables.icons.lucide.Wifi
import dev.toyai.yozakura.data.UrlPolicy
import dev.toyai.yozakura.data.ToyBle


/**
 * Setup, split into quiet category pages so nothing feels cluttered:
 * Connectivity, Device, Playback and Appearance. The hub lists them; a page
 * shows one card family at a time and the back arrow returns to the hub.
 *
 * Bluetooth status re-reads from a system broadcast and from every return to
 * the app, so turning Bluetooth on from the system dialog always updates.
 */
@Composable
fun SettingsScreen(vm: ChatViewModel) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var btTick by remember { mutableStateOf(0) }

    // Refresh Bluetooth state whenever the system says it changed, and again
    // whenever the user comes back to the app (covers every path that can
    // change the adapter: dialog, quick settings, the system Settings app).
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) { btTick++ }
        }
        runCatching {
            context.registerReceiver(receiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) btTick++
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
            owner.lifecycle.removeObserver(observer)
        }
    }

    var page by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = page != null) { page = null }

    when (page) {
        null -> SettingsHub(onOpen = { page = it })
        "connectivity" -> CategoryPage("Connectivity", Lucide.Wifi, onBack = { page = null }) {
            ConnectivityBody(vm, btTick, { btTick++ })
        }
        "device" -> CategoryPage("Device", Lucide.Vibrate, onBack = { page = null }) {
            DeviceBody(vm)
        }
        "playback" -> CategoryPage("Playback", Lucide.Play, onBack = { page = null }) {
            PlaybackBody(vm, onCustomize = { page = "floating" })
        }
        "floating" -> CategoryPage("Floating window", Lucide.Palette,
                                   onBack = { page = "playback" }) {
            FloatingWindowBody(vm)
        }
        "appearance" -> CategoryPage("Appearance", Lucide.Palette, onBack = { page = null }) {
            AppearanceBody(vm)
        }
    }
}

// --------------------------------------------------------------------- hub

@Composable
private fun SettingsHub(onOpen: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        ScreenTitle("Setup", modifier = Modifier.padding(vertical = 12.dp))
        HubRow(Lucide.Wifi, "Connectivity", "Server address, connection and Bluetooth",
            "connectivity", onOpen)
        HubRow(Lucide.Vibrate, "Device", "Toy family and prefix targeting",
            "device", onOpen)
        HubRow(Lucide.Play, "Playback", "Keep patterns playing in the background",
            "playback", onOpen)
        HubRow(Lucide.Palette, "Appearance", "Material You colors from your wallpaper",
            "appearance", onOpen)
    }
}

@Composable
private fun HubRow(
    icon: ImageVector, title: String, blurb: String, route: String,
    onOpen: (String) -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable { onOpen(route) }
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                 modifier = Modifier.size(19.dp))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, lineHeight = 19.sp,
                 fontWeight = FontWeight.SemiBold)
            Text(blurb, color = MaterialTheme.colorScheme.muted, fontSize = 11.sp, lineHeight = 15.sp)
        }
        Icon(Lucide.ChevronRight, contentDescription = null,
             tint = MaterialTheme.colorScheme.muted,
             modifier = Modifier.size(18.dp))
    }
}

// ----------------------------------------------------------- category page

@Composable
private fun CategoryPage(title: String, icon: ImageVector, onBack: () -> Unit,
                         content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Lucide.ChevronLeft, contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.size(4.dp))
            Icon(icon, contentDescription = null,
                 tint = MaterialTheme.colorScheme.primary,
                 modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(title, style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.height(12.dp))
        content()
        Spacer(Modifier.height(20.dp))
    }
}

/** One rounded panel wrapping a card family's content. */
@Composable
private fun Panel(title: String, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(16.dp),
    ) {
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

// ------------------------------------------------------------- connectivity

@Composable
private fun ConnectivityBody(vm: ChatViewModel, btTick: Int, onBtTick: () -> Unit) {
    @Suppress("UNUSED_EXPRESSION") btTick
    val health by vm.health.collectAsState()
    val mode by vm.connectionMode.collectAsState()
    val backend by vm.modelBackend.collectAsState()
    val direct = mode == "direct"
    val errorColor = MaterialTheme.colorScheme.error
    // The URL field only applies to Custom (direct) and Server mode; presets
    // keep their own saved address, so the field resets when the preset changes.
    var url by remember(mode, backend) {
        mutableStateOf(
            when {
                !direct -> vm.settings.baseUrl
                backend == "llamacpp" -> vm.settings.llamaCppUrl
                backend == "custom" -> vm.settings.modelServerUrl
                else -> vm.settings.lmStudioUrl
            }
        )
    }
    var saved by remember { mutableStateOf(false) }
    // Shared-secret token for server mode; empty means the server has no
    // TOY_API_TOKEN configured (the common local case).
    var token by remember { mutableStateOf(vm.settings.apiToken) }
    // Why the typed URL was rejected: Android blocks cleartext HTTP to
    // anything but loopback/Tailscale hosts (see UrlPolicy).
    var urlError by remember { mutableStateOf<String?>(null) }

    Panel("Connection") {
        ModeCard(
            "Direct",
            "LM Studio or llama.cpp; chats stay on this phone.",
            selected = direct,
        ) { vm.setConnectionMode("direct") }
        Spacer(Modifier.height(8.dp))
        ModeCard(
            "Yozakura server",
            "Yozakura backend; chats sync with the web client.",
            selected = !direct,
        ) { vm.setConnectionMode("server") }
    }

    Spacer(Modifier.height(14.dp))
    Panel(if (direct) "Model server" else "Server") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Canvas(modifier = Modifier.size(8.dp)) {
                drawCircle(if (health != null) Yozakura.Jade else errorColor)
            }
            Spacer(Modifier.size(8.dp))
            Text(
                if (health != null) "Connected" else "Not connected",
                color = if (health != null) Yozakura.Jade
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp, lineHeight = 18.sp,
            )
        }
        if (health != null) {
            Text(prettyModel(health!!), color = MaterialTheme.colorScheme.muted, fontSize = 11.sp,
                 lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(10.dp))
        if (direct) {
            // Preset option group: each backend remembers its own address, so
            // switching never needs retyping an IP. Only Custom reveals the URL.
            ModeCard("LM Studio", "Runs on your PC, default port 1234.",
                backend == "lmstudio") { vm.setModelBackend("lmstudio") }
            Spacer(Modifier.height(8.dp))
            ModeCard("llama.cpp", "llama-server, default port 8080.",
                backend == "llamacpp") { vm.setModelBackend("llamacpp") }
            Spacer(Modifier.height(8.dp))
            ModeCard("Custom", "Any OpenAI-compatible address.",
                backend == "custom") { vm.setModelBackend("custom") }
        }
        if (!direct || backend == "custom") {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = url,
                onValueChange = { url = it; saved = false; urlError = null },
                label = { Text(if (direct) "Model server URL" else "Server URL") },
                singleLine = true,
                colors = surfaceFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            urlError?.let { reason ->
                Text(
                    reason,
                    color = MaterialTheme.colorScheme.error, fontSize = 11.sp, lineHeight = 16.sp,
                )
            }
        } else {
            Spacer(Modifier.height(8.dp))
            Text(
                "Using " + if (backend == "llamacpp") vm.settings.llamaCppUrl
                          else vm.settings.lmStudioUrl,
                color = MaterialTheme.colorScheme.muted, fontSize = 11.sp, lineHeight = 16.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (!direct) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = token,
                onValueChange = { token = it; saved = false },
                label = { Text("API token") },
                singleLine = true,
                colors = surfaceFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "Leave empty unless the server was started with TOY_API_TOKEN.",
                color = MaterialTheme.colorScheme.muted, fontSize = 11.sp, lineHeight = 16.sp,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    urlError = UrlPolicy.violation(url)
                    if (urlError == null) {
                        if (direct) {
                            if (backend == "custom") vm.setModelUrl(url) else vm.init()
                        } else {
                            val u = url.trim().trimEnd('/')
                            vm.settings.baseUrl = u
                            vm.settings.apiToken = token.trim()
                            ServiceLocator.api.baseUrl = u
                            ServiceLocator.api.apiToken = token.trim().ifEmpty { null }
                            vm.clearError()
                            vm.refreshChats()
                        }
                        saved = true
                    }
                },
                colors = primaryButtonColors(),
            ) { Text("Save") }
            Button(
                onClick = {
                    urlError = UrlPolicy.violation(url)
                    if (urlError == null) {
                        if (direct) {
                            if (backend == "custom") vm.setModelUrl(url)
                            vm.init()
                        } else {
                            val u = url.trim().trimEnd('/')
                            vm.settings.baseUrl = u
                            vm.settings.apiToken = token.trim()
                            ServiceLocator.api.baseUrl = u
                            ServiceLocator.api.apiToken = token.trim().ifEmpty { null }
                            vm.init()
                        }
                    }
                },
                colors = secondaryButtonColors(),
            ) { Text("Test") }
        }
        if (saved) {
            Spacer(Modifier.height(6.dp))
            Text("Saved.", color = Yozakura.Jade, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }

    Spacer(Modifier.height(14.dp))
    Panel("Bluetooth") { BluetoothRow(onBtTick) }
}

/** Loaded-model strings are full filesystem paths; show just the model name. */
private fun prettyModel(raw: String): String =
    raw.substringAfterLast('/')
        .removeSuffix(".gguf")
        .replace(Regex("-\\d{5}-of-\\d{5}$"), "")

/** One selectable connection-mode card, same shape as the toy family rows. */
@Composable
private fun ModeCard(title: String, blurb: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (selected) scheme.primary.copy(alpha = 0.10f)
                else scheme.surfaceContainerHigh
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) scheme.primary else scheme.outlineVariant,
                shape = shape,
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = scheme.onSurface, fontSize = 13.sp, lineHeight = 18.sp,
                 fontWeight = FontWeight.SemiBold)
            Text(blurb, color = scheme.muted, fontSize = 11.sp, lineHeight = 15.sp)
        }
        if (selected) {
            Icon(Lucide.Check, contentDescription = null,
                 tint = scheme.primary, modifier = Modifier.size(18.dp))
        }
    }
}

/** Bluetooth state with its fix button inline, only when something is missing. */
@Composable
private fun BluetoothRow(onBtTick: () -> Unit) {
    val context = LocalContext.current
    val adapter = ToyBle.adapter(context)
    val supported = adapter != null
    val enabled = adapter?.isEnabled == true
    val missing = ToyBle.missingPermissions(context)
    val ready = ToyBle.isReady(context)

    val (statusText, statusColor) = when {
        !supported -> "No Bluetooth" to androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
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
        Text(statusText, color = statusColor, fontSize = 12.sp, lineHeight = 16.sp)
        Spacer(Modifier.weight(1f))
        if (supported && !enabled) {
            Button(
                onClick = { runCatching { context.startActivity(ToyBle.enableIntent()) } },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                colors = secondaryButtonColors(),
            ) { Text("Enable") }
        }
        if (supported && enabled && missing.isNotEmpty() &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        ) {
            Button(
                onClick = { permissionLauncher.launch(missing.toTypedArray()) },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                colors = secondaryButtonColors(),
            ) { Text("Grant") }
        }
    }
}

// ------------------------------------------------------------------- device

@Composable
private fun DeviceBody(vm: ChatViewModel) {
    val deviceId by vm.deviceId.collectAsState()
    val prefix by vm.lovespousePrefix.collectAsState()
    val familyNames = listOf("wbMSE", "wb#C", "wb8a5E", "wb96e5", "wbeb67", "wbK96e", "wbspy")

    Panel("Toy family") {
        dev.toyai.yozakura.data.Devices.ALL.forEach { profile ->
            ModeCard(
                title = profile.name,
                blurb = profile.blurb,
                selected = deviceId == profile.id,
                onClick = { vm.setDevice(profile.id) },
            )
            Spacer(Modifier.height(8.dp))
        }

        if (deviceId == "lovespouse") {
            Text("Prefix family", color = MaterialTheme.colorScheme.muted, fontSize = 11.sp, lineHeight = 15.sp,
                 fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                val scheme = MaterialTheme.colorScheme
                val chipShape = RoundedCornerShape(9.dp)
                @Composable
                fun chip(label: String, on: Boolean, onClick: () -> Unit) {
                    Text(
                        label,
                        color = if (on) scheme.primary else scheme.onSurfaceVariant,
                        fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(chipShape)
                            .background(
                                if (on) scheme.primary.copy(alpha = 0.12f)
                                else scheme.surfaceContainerHigh
                            )
                            .border(
                                width = 1.dp,
                                color = if (on) scheme.primary else scheme.outlineVariant,
                                chipShape,
                            )
                            .clickable(onClick = onClick)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
                chip("Auto", prefix == -1) { vm.setLovespousePrefix(-1) }
                familyNames.forEachIndexed { i, name ->
                    chip(name, prefix == i) { vm.setLovespousePrefix(i) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Keep Auto to try every known family until one responds.",
                color = MaterialTheme.colorScheme.muted, fontSize = 11.sp, lineHeight = 15.sp,
            )
        }
    }

}

// ----------------------------------------------------------------- playback

/** Compact selectable chip used across the floating-window settings. */
@Composable
private fun SettingChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dot: Color? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(9.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(shape)
            .background(
                if (selected) scheme.primary.copy(alpha = 0.12f)
                else scheme.surfaceContainerHigh
            )
            .border(
                width = 1.dp,
                color = if (selected) scheme.primary else scheme.outlineVariant,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        if (dot != null) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dot)
            )
            Spacer(Modifier.size(6.dp))
        }
        Text(
            label,
            color = if (selected) scheme.primary else scheme.onSurfaceVariant,
            fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PlaybackBody(vm: ChatViewModel, onCustomize: () -> Unit) {
    var bg by remember { mutableStateOf(vm.settings.backgroundKeepAlive) }
    var overlay by remember { mutableStateOf(vm.settings.overlayEnabled) }
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val needsNotif = Build.VERSION.SDK_INT >= 33 &&
        context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
        android.content.pm.PackageManager.PERMISSION_GRANTED
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { vm.setBackgroundKeepAlive(true); bg = true }
    // Launch the system "display over other apps" page; when the user returns,
    // read back whether the grant actually happened before flipping the toggle.
    val overlayLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val granted = FloatingControl.canDraw(context)
        vm.settings.overlayEnabled = granted
        overlay = granted
    }

    LaunchedEffect(Unit) { vm.refreshPatterns() }

    Panel("Background playback") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Keep running in background",
                     color = scheme.onSurface,
                     fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Patterns keep playing when the app is closed.",
                    color = scheme.muted,
                    fontSize = 12.sp, lineHeight = 16.sp,
                )
            }
            Spacer(Modifier.size(10.dp))
            Switch(
                checked = bg,
                onCheckedChange = { on ->
                    bg = on
                    if (on && needsNotif) notifLauncher.launch(
                        android.Manifest.permission.POST_NOTIFICATIONS
                    ) else vm.setBackgroundKeepAlive(on)
                },
                colors = yozakuraSwitchColors(),
            )
        }
    }

    Spacer(Modifier.height(14.dp))
    Panel("Floating control") {
        FloatingPreview(
            vm = vm,
            accent = vm.settings.floatingAccent,
            size = vm.settings.floatingSize,
            pausePos = vm.settings.floatingPausePos,
            showWave = vm.settings.floatingShowWave,
            buttonKeys = vm.settings.floatingButtons,
        )
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Show over other apps",
                     color = scheme.onSurface,
                     fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "A small control with the live waveform appears when you leave the app. " +
                        "Drag it to the bottom edge or hold it to close.",
                    color = scheme.muted,
                    fontSize = 12.sp, lineHeight = 16.sp,
                )
            }
            Spacer(Modifier.size(10.dp))
            Switch(
                checked = overlay,
                onCheckedChange = { on ->
                    if (on) {
                        if (FloatingControl.canDraw(context)) {
                            vm.settings.overlayEnabled = true
                            overlay = true
                        } else {
                            runCatching {
                                overlayLauncher.launch(FloatingControl.requestIntent(context))
                            }
                        }
                    } else {
                        vm.settings.overlayEnabled = false
                        overlay = false
                    }
                },
                colors = yozakuraSwitchColors(),
            )
        }
        if (overlay) {
            Spacer(Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(scheme.surfaceContainerHigh)
                    .clickable { onCustomize() }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Customize floating window",
                        color = scheme.onSurface,
                        fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Size, accent, pause button, waveform and quick buttons",
                        color = scheme.muted, fontSize = 11.sp, lineHeight = 15.sp,
                    )
                }
                Icon(
                    Lucide.ChevronRight, contentDescription = null,
                    tint = scheme.muted, modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FloatingWindowBody(vm: ChatViewModel) {
    val scheme = MaterialTheme.colorScheme
    val patterns by vm.patternList.collectAsState()
    LaunchedEffect(Unit) { vm.refreshPatterns() }

    var accent by remember { mutableStateOf(vm.settings.floatingAccent) }
    var size by remember { mutableStateOf(vm.settings.floatingSize) }
    var pausePos by remember { mutableStateOf(vm.settings.floatingPausePos) }
    var showWave by remember { mutableStateOf(vm.settings.floatingShowWave) }
    var buttons by remember { mutableStateOf(vm.settings.floatingButtons) }

    fun setAccent(value: String) { accent = value; vm.settings.floatingAccent = value }
    fun setSize(value: String) { size = value; vm.settings.floatingSize = value }
    fun setPausePos(value: String) { pausePos = value; vm.settings.floatingPausePos = value }
    fun setShowWave(value: Boolean) { showWave = value; vm.settings.floatingShowWave = value }
    fun toggleButton(key: String) {
        buttons = if (key in buttons) buttons - key else buttons + key
        vm.settings.floatingButtons = buttons
    }

    FloatingPreview(
        vm = vm,
        accent = accent,
        size = size,
        pausePos = pausePos,
        showWave = showWave,
        buttonKeys = buttons,
    )

    Spacer(Modifier.height(14.dp))
    Panel("Appearance") {
        Text("Size", color = scheme.muted, fontSize = 11.sp, lineHeight = 15.sp,
             fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("small" to "Small", "medium" to "Medium", "large" to "Large")
                .forEach { (key, label) ->
                    SettingChip(label, size == key, onClick = { setSize(key) })
                }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Medium is about a third of the screen width.",
            color = scheme.muted, fontSize = 11.sp, lineHeight = 15.sp,
        )
        Spacer(Modifier.height(12.dp))
        Text("Accent", color = scheme.muted, fontSize = 11.sp, lineHeight = 15.sp,
             fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(
                Triple("theme", "Theme", scheme.primary),
                Triple("blossom", "Blossom", Yozakura.Blossom),
                Triple("jade", "Jade", Yozakura.Jade),
                Triple("moon", "Moon", Yozakura.Moon),
                Triple("lantern", "Lantern", Yozakura.Lantern),
            ).forEach { (key, label, dot) ->
                SettingChip(label, accent == key, onClick = { setAccent(key) }, dot = dot)
            }
        }
    }

    Spacer(Modifier.height(14.dp))
    Panel("Layout") {
        Text("Pause button", color = scheme.muted, fontSize = 11.sp, lineHeight = 15.sp,
             fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(
                "top_start" to "Top left",
                "top_end" to "Top right",
                "bottom_start" to "Bottom left",
                "bottom_end" to "Bottom right",
            ).forEach { (key, label) ->
                SettingChip(label, pausePos == key, onClick = { setPausePos(key) })
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Show waveform",
                    color = scheme.onSurface,
                    fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Same visual as the Room cards, with the live playhead.",
                    color = scheme.muted, fontSize = 12.sp, lineHeight = 16.sp,
                )
            }
            Spacer(Modifier.size(10.dp))
            Switch(
                checked = showWave,
                onCheckedChange = { setShowWave(it) },
                colors = yozakuraSwitchColors(),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "Drag the card to the bottom edge, or hold it for a moment, to close it.",
            color = scheme.muted, fontSize = 11.sp, lineHeight = 15.sp,
        )
    }

    Spacer(Modifier.height(14.dp))
    Panel("Quick buttons") {
        Text(
            "Extra controls shown under the waveform. Tap one in the floating window to run it.",
            color = scheme.muted, fontSize = 11.sp, lineHeight = 15.sp,
        )
        Spacer(Modifier.height(12.dp))
        Text("Built-in", color = scheme.muted, fontSize = 11.sp, lineHeight = 15.sp,
             fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(
                "speed1" to "Speed 1", "speed2" to "Speed 2", "speed3" to "Speed 3",
                "pattern4" to "P4", "pattern5" to "P5", "pattern6" to "P6",
                "pattern7" to "P7", "pattern8" to "P8", "pattern9" to "P9",
            ).forEach { (key, label) ->
                SettingChip(label, key in buttons, onClick = { toggleButton(key) })
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Custom patterns", color = scheme.muted, fontSize = 11.sp, lineHeight = 15.sp,
             fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        if (patterns.isEmpty()) {
            Text(
                "No saved patterns yet. Ask a companion to build one.",
                color = scheme.muted, fontSize = 12.sp, lineHeight = 16.sp,
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                patterns.forEach { p ->
                    val key = "p:${p.id}"
                    val label = if (p.name.length > 24) p.name.take(23) + "…" else p.name
                    SettingChip(label, key in buttons, onClick = { toggleButton(key) })
                }
            }
        }
    }
}

// --------------------------------------------------------------- appearance

@Composable
private fun AppearanceBody(vm: ChatViewModel) {
    val dynamic by vm.dynamicColors.collectAsState()
    val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    Panel("Colors") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Material You", color = MaterialTheme.colorScheme.onSurface,
                     fontSize = 14.sp, lineHeight = 19.sp,
                     fontWeight = FontWeight.SemiBold)
                Text(
                    if (supported) "Colors from your wallpaper."
                    else "Needs Android 12 or newer.",
                    color = MaterialTheme.colorScheme.muted,
                    fontSize = 12.sp, lineHeight = 16.sp,
                )
            }
            Switch(
                checked = dynamic && supported,
                onCheckedChange = { vm.setDynamicColors(it) },
                enabled = supported,
                colors = yozakuraSwitchColors(),
            )
        }
    }
}