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
import com.composables.icons.lucide.CircleStop
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.PhoneOff
import kotlinx.coroutines.delay

private data class CallTrailPoint(val x: Float, val y: Float, val lane: Int, val time: Long)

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
                    .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 4.dp),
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
 * Bloom dial when the toy has drawn levels (releasing the dial stops it, so
 * nothing else is needed), otherwise their device's own board. Then STOP.
 * Every command travels through the relay.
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
    var live by remember { mutableStateOf(false) }
    var activeLane by remember { mutableStateOf<Int?>(null) }
    var lastFire by remember { mutableStateOf(0L) }
    val trail = remember { mutableStateListOf<CallTrailPoint>() }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    val lanes = yozakuraLanes()
    val scheme = MaterialTheme.colorScheme
    val levelActions = remember(deviceId, profile) {
        bloomLevelActions(deviceId, profile)
    }

    // Fade ticker: only runs while there is something to fade.
    LaunchedEffect(live, trail.isNotEmpty()) {
        while (live || trail.isNotEmpty()) {
            now = System.currentTimeMillis()
            trail.removeAll { it.time < now - TRAIL_MS - 200 }
            delay(50)
        }
    }

    fun laneOf(y: Float, height: Float): Int =
        (y / (height / 3f)).toInt().coerceIn(0, 2)

    fun fire(action: String, force: Boolean = false) {
        val t = System.currentTimeMillis()
        if (!force && t - lastFire < FIRE_THROTTLE_MS) return
        lastFire = t
        selected = action
        vm.sendToyCommand(action)
    }

    /** Tap on a grid cell: fire it, or tap the lit one again to stop. */
    fun toggle(action: String) {
        if (selected == action) {
            live = false
            activeLane = null
            trail.clear()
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
        // The Room's freehand dial is the control. Releasing it stops the toy,
        // so the device's own board would just be a second card doing the
        // same job; the dial stands alone here.
        BloomRoomCard(
            levelActions = levelActions,
            selected = selected,
            rootModifier = Modifier.fillMaxWidth(),
            dialModifier = Modifier.fillMaxWidth().height(200.dp),
            onAction = { action -> fire(action) },
            onOff = { vm.sendToyCommand("off") },
        )
    } else if (profile != null) {
        // Catalog device: the friend's own control board.
        CatalogControls(profile = profile, selected = selected, onToggle = ::toggle)
    } else if (kind == "classic") {
        // ------------------------------------------------------ lane canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(MaterialTheme.shapes.large)
                .background(scheme.surfaceContainer)
                .border(1.dp, scheme.outlineVariant, MaterialTheme.shapes.large)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var lane: Int? = null
                            live = true
                            val l0 = laneOf(down.position.y, size.height.toFloat())
                            lane = l0
                            activeLane = l0
                            trail.add(CallTrailPoint(down.position.x, down.position.y, l0, System.currentTimeMillis()))
                            fire(lanes[l0].action)
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.first()
                                if (!change.pressed) break
                                val l = laneOf(change.position.y, size.height.toFloat())
                                trail.add(CallTrailPoint(change.position.x, change.position.y, l, System.currentTimeMillis()))
                                if (l != lane) {
                                    lane = l
                                    activeLane = l
                                    fire(lanes[l].action)
                                }
                            }
                            live = false
                            activeLane = null
                            lane = null
                            vm.sendToyCommand("off")
                        }
                    }
                },
        ) {
            val gridColor = scheme.outlineVariant.copy(alpha = 0.6f)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val laneH = size.height / 3f
                for (i in 0..2) {
                    val top = i * laneH
                    when {
                        activeLane == i -> drawRect(
                            lanes[i].color.copy(alpha = 0.10f),
                            Offset(0f, top),
                            androidx.compose.ui.geometry.Size(size.width, laneH),
                        )
                        i % 2 == 1 -> drawRect(
                            Color.White.copy(alpha = 0.025f),
                            Offset(0f, top),
                            androidx.compose.ui.geometry.Size(size.width, laneH),
                        )
                    }
                    if (i in 1..2) {
                        drawLine(
                            gridColor,
                            Offset(0f, top), Offset(size.width, top),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(
                                floatArrayOf(8.dp.toPx(), 8.dp.toPx())
                            ),
                        )
                    }
                }
                // trail: one connected, fading stroke through recent points
                for (i in 1 until trail.size) {
                    val a = trail[i - 1]
                    val b = trail[i]
                    val age = now - b.time
                    if (age > TRAIL_MS) continue
                    val fade = (1f - age / TRAIL_MS).toFloat().coerceIn(0f, 1f)
                    drawLine(
                        lanes[b.lane].color.copy(alpha = fade * 0.85f),
                        Offset(a.x, a.y), Offset(b.x, b.y),
                        strokeWidth = (3.dp + 6.dp * fade).toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                // glowing head at the finger
                if (live && trail.isNotEmpty()) {
                    val last = trail.last()
                    val headColor = lanes[last.lane].color
                    drawCircle(headColor.copy(alpha = 0.25f), radius = 16.dp.toPx(),
                               center = Offset(last.x, last.y))
                    drawCircle(headColor.copy(alpha = 0.6f), radius = 9.dp.toPx(),
                               center = Offset(last.x, last.y))
                    drawCircle(Color.White, radius = 4.dp.toPx(),
                               center = Offset(last.x, last.y))
                }
            }
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                lanes.forEach { lane ->
                    Text(
                        lane.label, color = lane.color.copy(alpha = 0.8f),
                        fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
                        letterSpacing = 2.sp,
                        modifier = Modifier.padding(start = 12.dp, top = 8.dp),
                    )
                }
            }
        }
        Text(
            "Drag across lanes. Release to stop.",
            color = scheme.muted, fontSize = 12.sp, lineHeight = 16.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
        Spacer(Modifier.height(14.dp))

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

    // ------------------------------------------------------------------ stop all
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(scheme.error)
            .clickable {
                trail.clear()
                live = false
                activeLane = null
                selected = null
                vm.sendToyCommand("off")
            },
    ) {
        Icon(
            Lucide.CircleStop,
            contentDescription = null, tint = scheme.onError,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.size(8.dp))
        Text(
            "STOP", color = scheme.onError,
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

private const val TRAIL_MS = 1400L
private const val FIRE_THROTTLE_MS = 50L
