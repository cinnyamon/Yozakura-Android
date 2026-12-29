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
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavHostController
import androidx.lifecycle.LifecycleEventObserver
import com.composables.icons.lucide.Bluetooth
import com.composables.icons.lucide.BluetoothConnected
import com.composables.icons.lucide.BluetoothOff
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MessagesSquare
import com.composables.icons.lucide.Users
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
fun SettingsScreen(nav: NavHostController, vm: ChatViewModel) {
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
        null -> SettingsHub(onOpen = { page = it }, onCompanions = { nav.navigate("characters") })
        "connectivity" -> CategoryPage("Connectivity", Lucide.Wifi, onBack = { page = null }) {
            ConnectivityBody(vm, btTick, { btTick++ })
        }
        "device" -> DevicePage(vm, onBack = { page = null })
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
        "chat" -> CategoryPage("Chat", Lucide.MessagesSquare, onBack = { page = null }) {
            ChatSettingsBody(vm)
        }
    }
}

// --------------------------------------------------------------------- hub

@Composable
private fun SettingsHub(onOpen: (String) -> Unit, onCompanions: () -> Unit) {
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
        HubRow(Lucide.Users, "Companions", "Characters, greetings and system prompts",
            "companions", onOpen = { onCompanions() })
        HubRow(Lucide.Vibrate, "Device", "Toy family, catalog devices and prefix targeting",
            "device", onOpen)
        HubRow(Lucide.Play, "Playback", "Keep patterns playing in the background",
            "playback", onOpen)
        HubRow(Lucide.MessagesSquare, "Chat", "Keyboard scrolling behavior in chats",
            "chat", onOpen)
        HubRow(Lucide.Palette, "Appearance", "Material You colors from your wallpaper",
            "appearance", onOpen)
    }
}

@Composable
private fun ChatSettingsBody(vm: ChatViewModel) {
    var scrollOnIme by remember { mutableStateOf(vm.settings.chatScrollOnKeyboard) }
    val scheme = MaterialTheme.colorScheme
    Panel("Keyboard") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Scroll to the newest message",
                     color = scheme.onSurface,
                     fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "When the keyboard opens, jump to the bottom of the chat. " +
                        "Turn off to keep your place.",
                    color = scheme.muted,
                    fontSize = 12.sp, lineHeight = 16.sp,
                )
            }
            Spacer(Modifier.size(10.dp))
            Switch(
                checked = scrollOnIme,
                onCheckedChange = { on ->
                    scrollOnIme = on
                    vm.settings.chatScrollOnKeyboard = on
                },
                colors = yozakuraSwitchColors(),
            )
        }
    }
    Spacer(Modifier.height(12.dp))
    Text(
        "Applies to character chats. Friend chats always follow the newest message.",
        color = scheme.muted, fontSize = 11.sp, lineHeight = 15.sp,
    )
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
private fun CategoryHeader(title: String, icon: ImageVector, onBack: () -> Unit) {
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
}

@Composable
private fun CategoryPage(title: String, icon: ImageVector, onBack: () -> Unit,
                         content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        CategoryHeader(title, icon, onBack)
        Spacer(Modifier.height(12.dp))
        content()
        Spacer(Modifier.height(20.dp))
    }
}

/** Same chrome as [CategoryPage], but the body is a lazily-loaded list. */
@Composable
private fun LazyCategoryPage(
    title: String, icon: ImageVector, onBack: () -> Unit,
    listState: LazyListState,
    content: LazyListScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .padding(horizontal = 20.dp),
    ) {
        CategoryHeader(title, icon, onBack)
        Spacer(Modifier.height(12.dp))
        LazyColumn(state = listState, content = content)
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

private const val CATALOG_PAGE = 20

@Composable
private fun DevicePage(vm: ChatViewModel, onBack: () -> Unit) {
    val deviceId by vm.deviceId.collectAsState()
    val prefix by vm.lovespousePrefix.collectAsState()
    val transport by vm.toyTransport.collectAsState()
    val catalogReady by dev.toyai.yozakura.data.Devices.catalogReady.collectAsState()
    val favorites by vm.favoriteDevices.collectAsState()
    val recents by vm.recentDevices.collectAsState()
    val profile = remember(deviceId, catalogReady) {
        dev.toyai.yozakura.data.Devices.profile(deviceId)
    }
    var detail by remember { mutableStateOf<dev.toyai.yozakura.data.DeviceProfile?>(null) }

    val listState = rememberLazyListState()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(dev.toyai.yozakura.data.CatalogFilter.ALL) }
    var genre by remember { mutableStateOf(dev.toyai.yozakura.data.CatalogGenre.ANY) }
    var shown by remember { mutableStateOf(CATALOG_PAGE) }
    LaunchedEffect(query, filter, genre) {
        shown = CATALOG_PAGE
    }
    val results = remember(query, filter, genre, shown, catalogReady) {
        dev.toyai.yozakura.data.Devices.searchCatalog(query, filter, genre, 0, shown)
    }
    val matches = remember(query, filter, genre, catalogReady) {
        dev.toyai.yozakura.data.Devices.catalogMatchCount(query, filter, genre)
    }
    // Infinite scroll: as soon as the last row nears the viewport, load the
    // next page, so browsing 3000+ devices never needs a tap.
    val hasMore = shown < matches
    val hasMoreLive = rememberUpdatedState(hasMore)
    val nearEnd by remember { derivedStateOf {
        val info = listState.layoutInfo
        val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
        hasMoreLive.value && info.totalItemsCount > 0 &&
            lastVisible >= info.totalItemsCount - 3
    } }
    LaunchedEffect(nearEnd) { if (nearEnd) shown += CATALOG_PAGE }

    val favoriteProfiles = remember(favorites, catalogReady) {
        favorites.mapNotNull { dev.toyai.yozakura.data.Devices.profile(it) }
            .filter { it.isCatalog }
    }
    val recentProfiles = remember(recents, deviceId, catalogReady) {
        recents.filter { it.startsWith("muse:") && it != deviceId }
            .mapNotNull { dev.toyai.yozakura.data.Devices.profile(it) }
    }
    val hasPersonalSections = favoriteProfiles.isNotEmpty() || recentProfiles.isNotEmpty()

    // The IME shrinks the list viewport. Left alone, focus pins the field to
    // the new bottom edge and everything below it (chips, hint, results)
    // clips out of view behind a black gap, so taking focus lifts the search
    // panel to the top of the viewport instead.
    var focusTick by remember { mutableIntStateOf(0) }
    val searchIndex = 1 +
        (if (profile?.isCatalog == true) 1 else 0) +
        (if (favoriteProfiles.isNotEmpty()) 1 else 0) +
        (if (recentProfiles.isNotEmpty()) 1 else 0) +
        (if (hasPersonalSections) 1 else 0)
    LaunchedEffect(focusTick) {
        if (focusTick > 0) listState.scrollToItem(searchIndex)
    }

    LazyCategoryPage("Device", Lucide.Vibrate, onBack, listState) {
        item { ToyFamilyPanel(vm, deviceId, prefix, profile, favorites) }
        if (profile?.isCatalog == true) {
            item {
                Spacer(Modifier.height(14.dp))
                RadioPanel(transport) { vm.setToyTransport(it) }
            }
        }
        if (favoriteProfiles.isNotEmpty()) {
            item {
                Spacer(Modifier.height(14.dp))
                Panel("Favorites") {
                    favoriteProfiles.forEach { device ->
                        DeviceCard(
                            profile = device,
                            selected = deviceId == device.id,
                            onClick = { vm.setDevice(device.id) },
                            onLongClick = { detail = device },
                            favorite = favorites.contains(device.id),
                            onToggleFavorite = { vm.toggleFavoriteDevice(device.id) },
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
        if (recentProfiles.isNotEmpty()) {
            item {
                Spacer(Modifier.height(14.dp))
                Panel("Recently used") {
                    recentProfiles.forEach { device ->
                        DeviceCard(
                            profile = device,
                            selected = deviceId == device.id,
                            onClick = { vm.setDevice(device.id) },
                            onLongClick = { detail = device },
                            favorite = favorites.contains(device.id),
                            onToggleFavorite = { vm.toggleFavoriteDevice(device.id) },
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
        if (hasPersonalSections) {
            item {
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        item {
            Spacer(Modifier.height(14.dp))
            CatalogSearchPanel(
                query, { query = it },
                filter, { filter = it },
                genre, { genre = it },
                onFieldFocus = { focusTick++ },
            )
        }
        item { Spacer(Modifier.height(14.dp)) }
        if (!catalogReady) {
            item {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Loading the device catalog…",
                    color = MaterialTheme.colorScheme.muted,
                    fontSize = 12.sp, lineHeight = 16.sp,
                )
            }
        }
        if (catalogReady && query.isNotBlank() && results.isEmpty()) {
            item {
                Text(
                    "No catalog products found.",
                    color = MaterialTheme.colorScheme.muted,
                    fontSize = 12.sp, lineHeight = 16.sp,
                )
            }
        }
        items(results.chunked(2)) { pair ->
            DeviceGridRow(
                devices = pair,
                deviceId = deviceId,
                favorites = favorites,
                onSelect = { vm.setDevice(it) },
                onInspect = { detail = it },
                onToggleFavorite = { vm.toggleFavoriteDevice(it) },
            )
        }
        item { CatalogFooter(matches - shown) { shown += CATALOG_PAGE } }
        item { Spacer(Modifier.height(20.dp)) }
    }

    detail?.let { device ->
        DeviceDetailSheet(
            profile = device,
            selected = deviceId == device.id,
            favorite = favorites.contains(device.id),
            onToggleFavorite = { vm.toggleFavoriteDevice(device.id) },
            onUse = { vm.setDevice(device.id); detail = null },
            onDismiss = { detail = null },
        )
    }
}

@Composable
private fun ToyFamilyPanel(
    vm: ChatViewModel,
    deviceId: String,
    prefix: Int,
    profile: dev.toyai.yozakura.data.DeviceProfile?,
    favorites: Set<String>,
) {
    val familyNames = listOf("wbMSE", "wb#C", "wb8a5E", "wb96e5", "wbeb67", "wbK96e", "wbspy")

    Panel("Toy family") {
        // "Original toy" is no longer offered; it stays internally as a
        // legacy profile so old saves and friends' shared devices resolve.
        dev.toyai.yozakura.data.Devices.ALL.filter { it.id != "classic" }.forEach { legacy ->
            ModeCard(
                title = legacy.name,
                blurb = legacy.blurb,
                selected = deviceId == legacy.id,
                onClick = { vm.setDevice(legacy.id) },
            )
            Spacer(Modifier.height(8.dp))
        }

        if (profile != null && profile.isCatalog) {
            // The chosen catalog device, with its photo and identity.
            DeviceCard(
                profile = profile,
                selected = true,
                onClick = null,
                favorite = favorites.contains(profile.id),
                onToggleFavorite = { vm.toggleFavoriteDevice(profile.id) },
            )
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

/** Transport picker for the selected catalog device. */
@Composable
private fun RadioPanel(transport: String, onTransport: (String) -> Unit) {
    Panel("Radio") {
        val scheme = MaterialTheme.colorScheme
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SettingChip(
                label = "RF broadcast",
                selected = transport == "rf",
                onClick = { onTransport("rf") },
            )
            SettingChip(
                label = "GATT (soon)",
                selected = transport == "gatt",
                onClick = { },
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "RF broadcasts the command like the official app. GATT write " +
                "support arrives with the next update.",
            color = scheme.muted, fontSize = 11.sp, lineHeight = 15.sp,
        )
    }
}

@Composable
private fun CatalogSearchPanel(
    query: String,
    onQuery: (String) -> Unit,
    filter: dev.toyai.yozakura.data.CatalogFilter,
    onFilter: (dev.toyai.yozakura.data.CatalogFilter) -> Unit,
    genre: dev.toyai.yozakura.data.CatalogGenre,
    onGenre: (dev.toyai.yozakura.data.CatalogGenre) -> Unit,
    /** Fires when the field takes focus, so the page can reposition for the IME. */
    onFieldFocus: () -> Unit = {},
) {
    Panel("Device catalog") {
        val scheme = MaterialTheme.colorScheme
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            placeholder = {
                Text("Search by name, model or barcode",
                     color = scheme.muted, fontSize = 12.sp)
            },
            textStyle = androidx.compose.ui.text.TextStyle(
                fontSize = 13.sp, color = scheme.onSurface,
            ),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = scheme.primary,
                unfocusedIndicatorColor = scheme.outlineVariant,
            ),
            modifier = Modifier.fillMaxWidth()
                .onFocusChanged { if (it.isFocused) onFieldFocus() },
        )
        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            catalogFilterLabels.forEach { (f, label) ->
                FilterChip(label, filter == f) { onFilter(f) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            catalogGenreLabels.forEach { (g, label) ->
                FilterChip(label, genre == g) { onGenre(g) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Tap to select · hold for details · heart to favorite.",
            color = scheme.muted, fontSize = 11.sp, lineHeight = 15.sp,
        )
    }
}

/**
 * A solid heart for the favorited state; lucide only ships the outline, so
 * the filled shape borrows the same path with a solid fill.
 */
private val HeartFilled: ImageVector = ImageVector.Builder(
    name = "HeartFilled",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(fill = SolidColor(Color.Black)) {
        // The lucide heart outline, filled: two 90-degree lobe arcs (as
        // cubics), the top notch and the bottom tip, closed.
        moveTo(19f, 14f)
        curveTo(20.49f, 12.54f, 22f, 10.79f, 22f, 8.5f)
        curveTo(22f, 5.46f, 19.54f, 3f, 16.5f, 3f)
        curveTo(14.74f, 3f, 13.5f, 3.5f, 12f, 5f)
        curveTo(10.5f, 3.5f, 9.26f, 3f, 7.5f, 3f)
        curveTo(4.46f, 3f, 2f, 5.46f, 2f, 8.5f)
        curveTo(2f, 10.8f, 3.5f, 12.55f, 5f, 14f)
        lineTo(12f, 21f)
        close()
    }
}.build()

/** The six browse filters, in chip order. */
private val catalogFilterLabels = listOf(
    dev.toyai.yozakura.data.CatalogFilter.ALL to "All",
    dev.toyai.yozakura.data.CatalogFilter.ONE_MOTOR to "1 motor",
    dev.toyai.yozakura.data.CatalogFilter.TWO_MOTORS to "2 motors",
    dev.toyai.yozakura.data.CatalogFilter.MANY_MOTORS to "3+ motors",
    dev.toyai.yozakura.data.CatalogFilter.SUCTION to "Suction",
    dev.toyai.yozakura.data.CatalogFilter.HEATING to "Heating",
)

/**
 * The name-based categories, in chip order. Both the English and the Chinese
 * vendor names feed each chip; only products whose title actually says the
 * word show up under it.
 */
private val catalogGenreLabels = listOf(
    dev.toyai.yozakura.data.CatalogGenre.ANY to "Any type",
    dev.toyai.yozakura.data.CatalogGenre.WEARABLE to "Wearable",
    dev.toyai.yozakura.data.CatalogGenre.ANAL to "Anal",
    dev.toyai.yozakura.data.CatalogGenre.EGG to "Egg",
    dev.toyai.yozakura.data.CatalogGenre.RING to "Ring",
    dev.toyai.yozakura.data.CatalogGenre.COUPLE to "Couple",
    dev.toyai.yozakura.data.CatalogGenre.ORAL to "Oral",
    dev.toyai.yozakura.data.CatalogGenre.NIPPLE to "Nipple",
    dev.toyai.yozakura.data.CatalogGenre.PROSTATE to "Prostate",
)

/** One filter pill in the catalog's horizontal chip row. */
@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(9.dp)
    Text(
        label,
        color = if (selected) scheme.primary else scheme.onSurfaceVariant,
        fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(shape)
            .background(
                if (selected) scheme.primary.copy(alpha = 0.12f)
                else scheme.surfaceContainerHigh
            )
            .border(1.dp, if (selected) scheme.primary else scheme.outlineVariant, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

/** Bottom-of-list paging affordance; infinite scroll loads before this is needed. */
@Composable
private fun CatalogFooter(remaining: Int, onLoadMore: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    if (remaining <= 0) return
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, scheme.outlineVariant, RoundedCornerShape(10.dp))
            .clickable(onClick = onLoadMore)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "Load more · $remaining left",
            color = scheme.primary, fontSize = 12.sp, lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Two catalog cards side by side; an odd tail keeps the half-width rhythm. */
@Composable
private fun DeviceGridRow(
    devices: List<dev.toyai.yozakura.data.DeviceProfile>,
    deviceId: String,
    favorites: Set<String>,
    onSelect: (String) -> Unit,
    onInspect: (dev.toyai.yozakura.data.DeviceProfile) -> Unit,
    onToggleFavorite: (String) -> Unit,
) {
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            devices.forEach { device ->
                DeviceGridCard(
                    profile = device,
                    selected = deviceId == device.id,
                    favorite = favorites.contains(device.id),
                    onClick = { onSelect(device.id) },
                    onLongClick = { onInspect(device) },
                    onToggleFavorite = { onToggleFavorite(device.id) },
                    modifier = Modifier.weight(1f),
                )
            }
            repeat(2 - devices.size) { Spacer(Modifier.weight(1f)) }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** Compact half-width catalog card: photo, name, control summary, heart. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun DeviceGridCard(
    profile: dev.toyai.yozakura.data.DeviceProfile,
    selected: Boolean,
    favorite: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(
                if (selected) scheme.primary.copy(alpha = 0.10f)
                else scheme.surfaceContainer
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) scheme.primary else scheme.outlineVariant,
                shape = shape,
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(8.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(scheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (profile.imageUrl != null) {
                coil.compose.AsyncImage(
                    model = profile.imageUrl,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(5.dp),
                )
            } else {
                Icon(
                    Lucide.Vibrate,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            profile.name,
            color = scheme.onSurface, fontSize = 12.sp, lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                controlSummary(profile),
                color = scheme.muted, fontSize = 10.sp, lineHeight = 14.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onToggleFavorite, modifier = Modifier.size(28.dp)) {
                Icon(
                    if (favorite) HeartFilled else Lucide.Heart,
                    contentDescription =
                        if (favorite) "Remove from favorites" else "Add to favorites",
                    tint = if (favorite) scheme.primary else scheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

/** "0100 · 18 controls" — barcode first, so same-name families stay tellable apart. */
private fun controlSummary(profile: dev.toyai.yozakura.data.DeviceProfile): String {
    val controls = profile.groups.sumOf { it.actions.size }
    val code = profile.barcode?.let { "$it · " } ?: ""
    return "$code$controls controls"
}

/**
 * One catalog device row: its photo, name and identity, selectable like the
 * legacy family cards. `onClick = null` renders the read-only selected card.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun DeviceCard(
    profile: dev.toyai.yozakura.data.DeviceProfile,
    selected: Boolean,
    onClick: (() -> Unit)?,
    onLongClick: (() -> Unit)? = null,
    favorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
) {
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
            .then(
                if (onClick != null || onLongClick != null)
                    Modifier.combinedClickable(
                        onClick = onClick ?: {},
                        onLongClick = onLongClick,
                    )
                else Modifier,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(scheme.surfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            if (profile.imageUrl != null) {
                coil.compose.AsyncImage(
                    model = profile.imageUrl,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(4.dp),
                )
            } else {
                Icon(
                    Lucide.Vibrate,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(Modifier.size(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                profile.name,
                color = scheme.onSurface, fontSize = 13.sp, lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                profile.blurb,
                color = scheme.muted, fontSize = 11.sp, lineHeight = 15.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (onToggleFavorite != null) {
            IconButton(onClick = onToggleFavorite, modifier = Modifier.size(32.dp)) {
                Icon(
                    if (favorite) HeartFilled else Lucide.Heart,
                    contentDescription =
                        if (favorite) "Remove from favorites" else "Add to favorites",
                    tint = if (favorite) scheme.primary else scheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
        if (selected) {
            Icon(Lucide.Check, contentDescription = null,
                 tint = scheme.primary, modifier = Modifier.size(18.dp))
        }
    }
}

/**
 * Hold-a-device modal: the product photo large, its identity, and every
 * control the device carries, grouped the way the Room board groups them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeviceDetailSheet(
    profile: dev.toyai.yozakura.data.DeviceProfile,
    selected: Boolean,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onUse: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .fillMaxWidth(0.92f)
                    .heightIn(max = 560.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(scheme.surfaceContainerHigh)
                    .border(1.dp, scheme.outlineVariant, RoundedCornerShape(20.dp))
                    .clickable(enabled = false) {}
                    .padding(16.dp),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(scheme.surfaceContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    if (profile.imageUrl != null) {
                        coil.compose.AsyncImage(
                            model = profile.imageUrl,
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(10.dp),
                        )
                    } else {
                        Icon(
                            Lucide.Vibrate, contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            profile.name, color = scheme.onSurface,
                            fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            profile.blurb, color = scheme.muted,
                            fontSize = 12.sp, lineHeight = 16.sp,
                        )
                    }
                    IconButton(onClick = onToggleFavorite, modifier = Modifier.size(36.dp)) {
                        Icon(
                            if (favorite) HeartFilled else Lucide.Heart,
                            contentDescription =
                                if (favorite) "Remove from favorites" else "Add to favorites",
                            tint = if (favorite) scheme.primary else scheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                ) {
                    profile.groups.forEach { group ->
                        Text(
                            group.title, color = scheme.muted,
                            fontSize = 11.sp, lineHeight = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            group.actions.forEach { action ->
                                Text(
                                    action.label,
                                    color = scheme.onSurface.copy(alpha = 0.85f),
                                    fontSize = 11.sp, lineHeight = 15.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(scheme.surfaceContainerHighest)
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onUse,
                    enabled = !selected,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (selected) "In use" else "Use this device",
                        fontSize = 13.sp,
                    )
                }
            }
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
    val deviceId by vm.deviceId.collectAsState()
    val catalogReady by dev.toyai.yozakura.data.Devices.catalogReady.collectAsState()
    val profile = remember(deviceId, catalogReady) {
        dev.toyai.yozakura.data.Devices.profile(deviceId)
    }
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
        val catalog = profile?.takeIf { it.isCatalog }
        Text(
            if (catalog != null) "Device controls" else "Built-in",
            color = scheme.muted, fontSize = 11.sp, lineHeight = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val candidates = if (catalog != null) {
                catalog.groups.flatMap { g -> g.actions.map { it.id to it.label } }
            } else {
                listOf(
                    "speed1" to "Speed 1", "speed2" to "Speed 2", "speed3" to "Speed 3",
                    "pattern4" to "P4", "pattern5" to "P5", "pattern6" to "P6",
                    "pattern7" to "P7", "pattern8" to "P8", "pattern9" to "P9",
                )
            }
            candidates.forEach { (key, label) ->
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