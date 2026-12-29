package dev.toyai.yozakura.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.PhoneOff
import kotlinx.coroutines.delay

/**
 * Full-screen in-call view: the peer, a running timer, chat and their toy
 * board. Every board command travels through the relay to the friend's phone,
 * which is the standing grant the call opens. Back minimizes (the call keeps
 * running); the hang-up button ends it.
 */
@Composable
fun CallScreen(nav: NavHostController, vm: FriendsViewModel, peerId: String) {
    val friends by vm.friends.collectAsState()
    val messages by vm.messages.collectAsState()
    val toyAck by vm.toyAck.collectAsState()
    val activeCall by vm.activeCall.collectAsState()
    val callStartedAt by vm.callStartedAt.collectAsState()
    val scheme = MaterialTheme.colorScheme

    var tab by remember { mutableStateOf(0) } // 0 = chat, 1 = toys
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    // Newest message id we have seen, and whether a message landed while the
    // Toys tab was up: that waits for a dot on the Chat tab.
    var seenId by remember(peerId) { mutableStateOf(0L) }
    var chatDot by remember(peerId) { mutableStateOf(false) }

    val friend = friends.firstOrNull { it.id == peerId }

    // Arrived without the thread open (call answered from the friends list):
    // open it so the chat and the toy board have a target.
    LaunchedEffect(peerId, friends) {
        if (friend != null && vm.thread.value?.id != peerId) vm.openThread(friend)
    }

    // The call ended, or reconciliation cleared it: leave the screen.
    LaunchedEffect(activeCall) {
        if (activeCall == null) nav.popBackStack()
    }

    LaunchedEffect(messages) {
        val last = messages.lastOrNull() ?: return@LaunchedEffect
        if (last.id <= seenId) return@LaunchedEffect
        seenId = last.id
        if (last.from != vm.me.value?.id && tab != 0) chatDot = true
    }

    LaunchedEffect(toyAck) {
        if (toyAck != null) {
            delay(1500)
            vm.clearToyAck()
        }
    }

    // One-second ticker for the call timer.
    var nowTick by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowTick = System.currentTimeMillis()
            delay(1000)
        }
    }

    val seconds = ((callStartedAt?.let { nowTick - it } ?: 0L) / 1000).toInt()
    val timerText = "%02d:%02d".format(seconds / 60, seconds % 60)

    Column(Modifier.fillMaxSize().background(scheme.background)) {
        // ---------------------------------------------------------------- header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(scheme.surface)
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            IconButton(onClick = { nav.popBackStack() }) {
                Icon(Lucide.ChevronLeft, "Minimize (call stays up)",
                     tint = scheme.onSurfaceVariant)
            }
            Box(
                Modifier.size(34.dp).background(scheme.surfaceContainerHigh, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    (friend?.username ?: "?").take(1).uppercase(),
                    color = scheme.primary, fontSize = 15.sp, lineHeight = 20.sp,
                    fontFamily = FontFamily.Serif,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    friend?.username ?: "friend",
                    color = scheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(6.dp).background(Yozakura.Jade, CircleShape),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        timerText, color = Yozakura.Jade,
                        fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            IconButton(onClick = { vm.endCall() }) {
                Icon(Lucide.PhoneOff, "End call", tint = scheme.error)
            }
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            // ------------------------------------------------------------- tabs
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(scheme.surfaceContainerHigh)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                CallTab(
                    "Chat", selected = tab == 0, dot = chatDot,
                    modifier = Modifier.weight(1f),
                ) {
                    tab = 0
                    chatDot = false
                }
                CallTab("Toys", selected = tab == 1, modifier = Modifier.weight(1f)) { tab = 1 }
            }
            Spacer(Modifier.height(10.dp))

            if (tab == 0) {
                // --------------------------------------------------------- chat
                BoxWithConstraints(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    ChatStickToBottom(
                        listState = listState,
                        itemCount = messages.size,
                        availableHeight = maxHeight.value,
                        // A fresh Chat tab always opens on the newest message.
                        screenKey = peerId to tab,
                    )
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 8.dp),
                    ) {
                        items(messages, key = { it.id }) { msg ->
                            MessageBubble(msg = msg, mine = msg.from == vm.me.value?.id)
                        }
                    }
                }
            } else {
                // --------------------------------------------------------- toys
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState()),
                ) {
                    val catalogReady by dev.toyai.yozakura.data.Devices.catalogReady
                        .collectAsState()
                    val friendProfile = remember(friend?.device, catalogReady) {
                        friend?.device?.let { dev.toyai.yozakura.data.Devices.profile(it) }
                            ?.takeIf { it.isCatalog }
                    }
                    FriendToyBoards(
                        vm = vm,
                        deviceId = friend?.device ?: "classic",
                        kind = if (friend?.device == "lovespouse") "lovespouse" else "classic",
                        profile = friendProfile,
                        toyAck = toyAck,
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        if (tab == 0) {
            // Composer band: matches the AI and friend chats and paints behind
            // the keyboard and gesture bar.
            Box(
                Modifier.fillMaxWidth()
                    .background(scheme.surface)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
            ) {
                ChatComposer(draft = draft, onDraftChange = { draft = it }, onSend = {
                    vm.send(draft)
                    draft = ""
                })
            }
        }
    }
}

@Composable
private fun CallTab(
    label: String,
    selected: Boolean,
    modifier: Modifier,
    dot: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) scheme.primary.copy(alpha = 0.18f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) scheme.primary else scheme.onSurfaceVariant,
            fontSize = 13.sp, lineHeight = 18.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
        if (dot) {
            // A message arrived while this tab was away.
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 5.dp, end = 10.dp)
                    .size(7.dp)
                    .background(scheme.primary, CircleShape),
            )
        }
    }
}

/**
 * The friend's toy board, aimed at their phone over the relay: the Room's
 * Bloom dial on top when the toy has drawn levels, then their device's own
 * board (the classic patterns or the LoveSpouse modes), then STOP. Every
 * command travels through the relay.
 */
@Composable
private fun FriendToyBoards(
    vm: FriendsViewModel,
    deviceId: String,
    kind: String,
    toyAck: String?,
    profile: dev.toyai.yozakura.data.DeviceProfile? = null,
) {
    var selected by remember { mutableStateOf<String?>(null) }
    // Pause holds the friend's toy mid-action and the same button resumes it.
    // This is local to the call's board: the friend's phone runs one command at
    // a time, so "pause" here means stop-and-remember, not freeze a loop.
    var paused by remember { mutableStateOf(false) }
    var lastFire by remember { mutableStateOf(0L) }
    val lanes = yozakuraLanes()
    val scheme = MaterialTheme.colorScheme
    val levelActions = remember(deviceId, profile) {
        bloomLevelActions(deviceId, profile)
    }

    fun fire(action: String, force: Boolean = false) {
        // While paused the toy is held: only "off" may move it, so a stray tap
        // or dial drag can't un-hold the action the user paused on.
        if (paused && action != "off") return
        val t = System.currentTimeMillis()
        if (!force && t - lastFire < FIRE_THROTTLE_MS) return
        lastFire = t
        selected = action
        vm.sendToyCommand(action)
    }

    /** Pause holds the friend's toy (off, selection kept); resume re-fires it. */
    fun togglePause() {
        if (paused) {
            paused = false
            val held = selected
            if (held != null) vm.sendToyCommand(held)
        } else {
            if (selected == null) return
            paused = true
            vm.sendToyCommand("off")
        }
    }

    /** Tap on a grid cell: fire it, or tap the lit one again to stop. */
    fun toggle(action: String) {
        if (selected == action) {
            selected = null
            vm.sendToyCommand("off")
        } else {
            fire(action, force = true)
        }
    }

    val ackColor = when (toyAck) {
        "ok" -> Yozakura.Jade
        "fail" -> scheme.error
        else -> scheme.muted
    }

    if (levelActions.isNotEmpty()) {
        // The Room's freehand dial: drag to pick levels live, release to stop.
        BloomRoomCard(
            levelActions = levelActions,
            selected = selected,
            rootModifier = Modifier.fillMaxWidth(),
            dialModifier = Modifier.fillMaxWidth().height(200.dp),
            onAction = { action -> fire(action) },
            onOff = { vm.sendToyCommand("off") },
        )
        Spacer(Modifier.height(14.dp))
    }

    if (profile != null) {
        // Catalog device: the friend's own control board.
        CatalogControls(profile = profile, selected = selected, onToggle = ::toggle)
    } else if (kind == "classic") {
        // The dial above already covers the three speeds, so the board here is
        // just the pattern tiles: row 1 the built-in speeds, rows 2-3 P4-P9.

        // ------------------------------------------------------- 3x3 command grid
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                lanes.forEach { lane ->
                    GridButton(
                        modifier = Modifier.weight(1f),
                        big = lane.num,
                        color = lane.color,
                        selected = selected == lane.action,
                        onClick = { toggle(lane.action) },
                        viz = { m ->
                            WaveformView(
                                segs = remember(lane.action) { speedWave(lane.action) },
                                progress = null,
                                tint = if (selected == lane.action) lane.color else scheme.onSurfaceVariant,
                                modifier = m.height(36.dp),
                                strokeWidth = 1.6.dp,
                            )
                        },
                    )
                }
            }
            extraPatterns.chunked(3).forEachIndexed { rowIndex, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEachIndexed { i, p ->
                        GridButton(
                            modifier = Modifier.weight(1f),
                            big = "P${rowIndex * 3 + i + 4}",
                            color = scheme.secondary,
                            selected = selected == p,
                            onClick = { toggle(p) },
                            viz = { m ->
                                WaveIcon(
                                    action = p,
                                    modifier = m.height(36.dp),
                                    tint = if (selected == p) scheme.secondary else scheme.onSurfaceVariant,
                                )
                            },
                        )
                    }
                }
            }
        }
    } else {
        LoveSpouseControls(selected = selected, onToggle = ::toggle)
    }

    Spacer(Modifier.height(14.dp))

    // ------------------------------------------------------------- pause/resume
    val motorBusy = paused || selected != null
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .alpha(if (motorBusy) 1f else 0.45f)
            .clip(MaterialTheme.shapes.medium)
            .background(if (paused) scheme.primary else scheme.surfaceContainerHigh)
            .border(
                1.dp,
                if (paused) scheme.primary else scheme.outlineVariant,
                MaterialTheme.shapes.medium,
            )
            .clickable(enabled = motorBusy, onClick = { togglePause() }),
    ) {
        Icon(
            if (paused) Lucide.Play else Lucide.Pause,
            contentDescription = null,
            tint = if (paused) scheme.onPrimary else scheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.size(8.dp))
        Text(
            if (paused) "RESUME" else "PAUSE",
            color = if (paused) scheme.onPrimary else scheme.onSurface,
            fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 19.sp,
            letterSpacing = 1.sp,
        )
    }

    if (toyAck != null) {
        Text(
            if (toyAck == "ok") "sent" else "failed",
            color = ackColor, fontSize = 12.sp, lineHeight = 16.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

private const val FIRE_THROTTLE_MS = 50L
