package dev.toyai.yozakura.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.composables.icons.lucide.BluetoothConnected
import com.composables.icons.lucide.CircleStop
import com.composables.icons.lucide.History
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.ListMusic
import com.composables.icons.lucide.Radio
import coil.compose.AsyncImage
import dev.toyai.yozakura.data.ActionKind
import dev.toyai.yozakura.data.DeviceProfile
import dev.toyai.yozakura.data.Devices
import kotlinx.coroutines.delay

private data class TrailPoint(val x: Float, val y: Float, val lane: Int, val time: Long)

internal data class LaneDef(val action: String, val label: String, val num: String, val color: Color)

/** The three speed lanes, tinted from the active theme. */
@Composable
internal fun yozakuraLanes(): List<LaneDef> {
    val scheme = MaterialTheme.colorScheme
    return remember(scheme.primary, scheme.secondary, scheme.tertiary) {
        listOf(
            LaneDef("speed3", "SPEED 3", "3", scheme.primary),
            LaneDef("speed2", "SPEED 2", "2", scheme.secondary),
            LaneDef("speed1", "SPEED 1", "1", scheme.tertiary),
        )
    }
}

/** P4..P9 - the toy's six built-in programs. */
internal val extraPatterns = listOf("pattern4", "pattern5", "pattern6", "pattern7", "pattern8", "pattern9")

private const val TRAIL_MS = 1400L
private const val FIRE_THROTTLE_MS = 50L

@Composable
fun DashboardScreen(nav: NavHostController, vm: ChatViewModel) {
    var live by remember { mutableStateOf(false) }
    var activeLane by remember { mutableStateOf<Int?>(null) }
    /** Last fired action, kept highlighted until another fire or STOP. Lives
     *  in the ViewModel so leaving this screen never loses the status. */
    val selected by vm.runningAction.collectAsState()
    var lastFire by remember { mutableStateOf(0L) }
    val trail = remember { mutableStateListOf<TrailPoint>() }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    val deviceId by vm.deviceId.collectAsState()
    val catalogReady by Devices.catalogReady.collectAsState()
    val profile = remember(deviceId, catalogReady) { Devices.profile(deviceId) }
    val lanes = yozakuraLanes()
    val scheme = MaterialTheme.colorScheme

    // Bluetooth readiness, re-polled while the screen is open (user may flip BT
    // in system settings and come straight back here).
    var bleReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            bleReady = vm.bleReady()
            delay(1500)
        }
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
        vm.motorAction(action)
    }

    /** Tap on a grid cell: fire it, or tap the lit one again to stop. */
    fun toggle(action: String) {
        if (selected == action) {
            live = false
            activeLane = null
            trail.clear()
            vm.motorAction("off")
        } else {
            fire(action, force = true)
        }
    }

    // The drag card's lanes: the original three speeds on the classic toy,
    // the top three vibration modes on anything with a bank of them, and
    // null for devices without three, which simply do not show the card.
    val boardLanes: List<LaneDef>? = when {
        deviceId == "lovespouse" -> listOf(
            LaneDef("v3", "SPEED 3", "3", scheme.primary),
            LaneDef("v2", "SPEED 2", "2", scheme.secondary),
            LaneDef("v1", "SPEED 1", "1", scheme.tertiary),
        )
        profile != null && profile.isCatalog -> {
            val bank = profile.groups.firstOrNull { g ->
                g.actions.count { it.kind == ActionKind.VIBRATION } >= 3
            }
            val vib = bank?.actions?.filter { it.kind == ActionKind.VIBRATION }
            if (vib == null || vib.size < 3) null
            else listOf(
                LaneDef(vib[2].id, "SPEED 3", "3", scheme.primary),
                LaneDef(vib[1].id, "SPEED 2", "2", scheme.secondary),
                LaneDef(vib[0].id, "SPEED 1", "1", scheme.tertiary),
            )
        }
        else -> yozakuraLanes()
    }

    /**
     * The speed card the Room was built around: big readout, three lanes to
     * drag across, release to stop. Every device type shows it when it has a
     * bank of vibration modes; the toy's own board keeps the rest below.
     */
    @Composable
    fun LaneBoard(lanes: List<LaneDef>, rootModifier: Modifier, canvasModifier: Modifier) {
        val shownLane = lanes.indexOfFirst { it.action == selected }.takeIf { it >= 0 }
        val shownColor = shownLane?.let { lanes[it].color }
        Column(modifier = Modifier.fillMaxWidth().then(rootModifier)) {
            SectionLabel("SPEED")
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    shownLane?.let { lanes[it].num } ?: "–",
                    color = shownColor ?: scheme.muted.copy(alpha = 0.4f),
                    fontSize = 52.sp, fontWeight = FontWeight.Bold,
                    lineHeight = 52.sp,
                )
                if (shownLane != null) {
                    Spacer(Modifier.size(10.dp))
                    Text(
                        if (live) "running" else "last",
                        color = scheme.onSurfaceVariant,
                        fontSize = 12.sp, lineHeight = 16.sp,
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            // Fills whatever vertical space is left, so the page always fits.
            Box(
                modifier = canvasModifier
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
                                trail.add(TrailPoint(down.position.x, down.position.y, l0, System.currentTimeMillis()))
                                fire(lanes[l0].action)
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.first()
                                    if (!change.pressed) break
                                    val l = laneOf(change.position.y, size.height.toFloat())
                                    trail.add(TrailPoint(change.position.x, change.position.y, l, System.currentTimeMillis()))
                                    if (l != lane) {
                                        lane = l
                                        activeLane = l
                                        fire(lanes[l].action)
                                    }
                                }
                                live = false
                                activeLane = null
                                lane = null
                                fire("off", force = true)
                            }
                        }
                    },
            ) {
                val gridColor = scheme.outlineVariant.copy(alpha = 0.6f)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val laneH = size.height / 3f
                    // lanes: subtle alternation, highlight the active one
                    for (i in 0..2) {
                        val top = i * laneH
                        when {
                            activeLane == i -> drawRect(
                                lanes[i].color.copy(alpha = 0.10f),
                                Offset(0f, top), androidx.compose.ui.geometry.Size(size.width, laneH)
                            )
                            i % 2 == 1 -> drawRect(
                                Color.White.copy(alpha = 0.025f),
                                Offset(0f, top), androidx.compose.ui.geometry.Size(size.width, laneH)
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
                // lane labels
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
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
        }
    }

    // Page does not scroll: the canvas must never fight a drag gesture. Only
    // the command log below scrolls, inside its own weighted area.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        ) {
            ScreenTitle("The Room", modifier = Modifier.weight(1f))
            IconButton(onClick = { nav.navigate("patterns") }) {
                Icon(Lucide.ListMusic, contentDescription = "Patterns",
                     tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = { nav.navigate("log") }) {
                Icon(Lucide.History, contentDescription = "Command log",
                     tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
            StatusChip(
                label = if (bleReady) "Connected" else "Server",
                color = if (bleReady) Yozakura.Jade else Yozakura.Lantern,
                icon = if (bleReady) Lucide.BluetoothConnected else Lucide.Radio,
            )
        }

        if (profile != null && profile.isCatalog) {
            // Catalog devices: the lane card on top, then the profile's own
            // board scrolling beneath it.
            boardLanes?.let {
                LaneBoard(it, Modifier, Modifier.fillMaxWidth().height(200.dp))
                Spacer(Modifier.height(12.dp))
            }
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            ) {
                CatalogControls(profile = profile, selected = selected, onToggle = ::toggle)
            }
        } else if (deviceId == "lovespouse") {
            // LoveSpouse toys: the lane card on top, mode grid beneath.
            boardLanes?.let {
                LaneBoard(it, Modifier, Modifier.fillMaxWidth().height(200.dp))
                Spacer(Modifier.height(12.dp))
            }
            LoveSpouseControls(selected = selected, onToggle = ::toggle)
        } else {
            LaneBoard(lanes, Modifier.weight(1f), Modifier.fillMaxWidth().weight(1f))

            Spacer(Modifier.height(14.dp))

            // --------------------------------------------- 3x3 command grid
            // Row 1: the three speeds (P1–P3). Rows 2–3: built-in programs P4–P9.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // speeds row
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
                // patterns 3x2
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
        }

        Spacer(Modifier.height(12.dp))

        // ------------------------------------------------------------- stop all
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
                    vm.stopPattern()
                    vm.motorAction("off")
                },
        ) {
            Icon(
                Lucide.CircleStop,
                contentDescription = null, tint = scheme.onError,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.size(8.dp))
            Text("STOP", color = scheme.onError,
                 fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = 1.sp)
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** Small spaced-out section label above a control group. */
@Composable
internal fun GroupLabel(text: String) {
    SectionLabel(text, modifier = Modifier.padding(top = 4.dp))
}

/**
 * The LoveSpouse control panel: nine vibration modes, five suction
 * levels and the heater, each tile showing its own wave trace.
 */
@Composable
internal fun LoveSpouseControls(selected: String?, onToggle: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    @Composable
    fun tile(modifier: Modifier, action: String, num: String, color: Color) {
        GridButton(
            modifier = modifier,
            big = num,
            color = color,
            selected = selected == action,
            onClick = { onToggle(action) },
            viz = { m ->
                WaveIcon(
                    action = action,
                    modifier = m.height(32.dp),
                    tint = if (selected == action) color else scheme.onSurfaceVariant,
                )
            },
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GroupLabel("VIBRATION")
        (1..9).chunked(3).forEach { trio ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                trio.forEach { n ->
                    GridButton(
                        modifier = Modifier.weight(1f),
                        big = "$n",
                        color = scheme.primary,
                        selected = selected == "v$n",
                        onClick = { onToggle("v$n") },
                        viz = { m ->
                            WaveIcon(
                                action = "v$n",
                                modifier = m.height(32.dp),
                                tint = if (selected == "v$n") scheme.primary
                                      else scheme.onSurfaceVariant,
                            )
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        GroupLabel("SUCTION")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (1..5).forEach { n -> tile(Modifier.weight(1f), "s$n", "$n", scheme.secondary) }
        }
        Spacer(Modifier.height(4.dp))
        GroupLabel("HEAT")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tile(Modifier.weight(1f), "heat_on", "ON", scheme.tertiary)
            tile(Modifier.weight(1f), "heat_off", "OFF", scheme.onSurfaceVariant)
        }
    }
}

/**
 * The shared catalog control board: the selected device's photo and its own
 * control groups, every tile showing the wave for its real command byte. Used
 * by the Room and by the call screen so both feel like the same toy.
 */
@Composable
internal fun CatalogControls(
    profile: DeviceProfile,
    selected: String?,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        profile.imageUrl?.let { url ->
            AsyncImage(
                model = url,
                contentDescription = profile.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .clip(MaterialTheme.shapes.large),
            )
            Spacer(Modifier.height(4.dp))
        }
        profile.groups.forEach { group ->
            GroupLabel(group.title.uppercase())
            val cols = when {
                group.actions.size >= 5 -> 4
                group.actions.size >= 3 -> 3
                else -> group.actions.size.coerceAtLeast(1)
            }
            group.actions.chunked(cols).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { action ->
                        val color = when (action.kind) {
                            ActionKind.VIBRATION -> scheme.primary
                            ActionKind.SUCTION -> scheme.secondary
                            ActionKind.HEAT -> scheme.tertiary
                            ActionKind.GENERIC -> scheme.primary
                        }
                        GridButton(
                            modifier = Modifier.weight(1f),
                            big = action.label,
                            color = color,
                            selected = selected == action.id,
                            onClick = { onToggle(action.id) },
                            viz = { m ->
                                ActionViz(
                                    action = action.id,
                                    modifier = m.height(32.dp),
                                    tint = if (selected == action.id) color
                                           else scheme.onSurfaceVariant,
                                    profile = profile,
                                )
                            },
                        )
                    }
                    // Keep the last row aligned with full ones.
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}



/**
 * One cell of the command grid: the waveform itself is the star, with just a
 * small number tucked in the corner to name it.
 */
@Composable
internal fun GridButton(
    modifier: Modifier,
    big: String,
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
    viz: @Composable (Modifier) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    val haptics = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (pressed) 0.94f else 1f,
        animationSpec = androidx.compose.animation.core.tween(110),
        label = "press",
    )
    Box(
        modifier = modifier
            .height(76.dp)
            .clip(shape)
            .background(
                if (selected) color.copy(alpha = 0.16f) else scheme.surfaceContainer
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) color else scheme.outlineVariant,
                shape = shape,
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    },
                )
            },
    ) {
        viz(
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
        )
        Text(
            big,
            color = if (selected) color else scheme.muted,
            fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 10.dp, top = 7.dp),
        )
    }
}
