package dev.toyai.yozakura.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.composables.icons.lucide.BluetoothConnected
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.History
import com.composables.icons.lucide.ListMusic
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.PenLine
import com.composables.icons.lucide.Radio
import dev.toyai.yozakura.data.ActionKind
import dev.toyai.yozakura.data.DeviceProfile
import dev.toyai.yozakura.data.Devices
import dev.toyai.yozakura.data.bloomLevelFor
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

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

@Composable
fun DashboardScreen(nav: NavHostController, vm: ChatViewModel) {
    /** Last fired action, kept highlighted until another fire or STOP. */
    val selected by vm.runningAction.collectAsState()
    val paused by vm.paused.collectAsState()
    val playingPatternId by vm.playingPatternId.collectAsState()
    val bloomPlaying by vm.bloomPlaying.collectAsState()
    val deviceId by vm.deviceId.collectAsState()
    val catalogReady by Devices.catalogReady.collectAsState()
    val profile = remember(deviceId, catalogReady) { Devices.profile(deviceId) }
    val lanes = yozakuraLanes()
    val scheme = MaterialTheme.colorScheme
    var menuOpen by remember { mutableStateOf(false) }

    BackHandler(enabled = menuOpen) { menuOpen = false }

    // Bluetooth readiness, re-polled while the screen is open (user may flip BT
    // in system settings and come straight back here).
    var bleReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            bleReady = vm.bleReady()
            delay(1500)
        }
    }

    val levelActions = remember(deviceId, catalogReady, profile) {
        bloomLevelActions(deviceId, profile)
    }

    /** Fire a dial or grid action, taking over from any running pattern. */
    fun play(action: String) {
        vm.cancelPatternSilently()
        if (vm.bloomPlaying.value) vm.stopBloom()
        vm.motorAction(action)
    }

    /** Tap on a grid cell: fire it, or tap the lit one again to stop. */
    fun toggle(action: String) {
        if (selected == action) {
            vm.cancelPatternSilently()
            if (vm.bloomPlaying.value) vm.stopBloom()
            vm.motorAction("off")
        } else {
            play(action)
        }
    }

    val motorBusy = paused || selected != null || playingPatternId != null || bloomPlaying

    Box(modifier = Modifier.fillMaxSize()) {
        // Page does not scroll: the dial must never fight a drag gesture. Only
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
                IconButton(onClick = { menuOpen = !menuOpen }) {
                    BurgerIcon(
                        open = menuOpen,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.semantics {
                            contentDescription = if (menuOpen) "Close menu" else "Open menu"
                        },
                    )
                }
            }

            if (profile != null && profile.isCatalog) {
                // Catalog devices: the Bloom dial on top, then the profile's
                // own board scrolling beneath it.
                BloomRoomCard(
                    levelActions = levelActions,
                    selected = selected,
                    rootModifier = Modifier.height(300.dp),
                    dialModifier = Modifier.fillMaxWidth().weight(1f),
                    onAction = ::play,
                    onOff = { vm.motorAction("off") },
                )
                Spacer(Modifier.height(12.dp))
                Column(
                    // Full height so the grid scrolls behind the floating pause;
                    // the bottom inset lets the last row clear the button.
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 84.dp),
                ) {
                    CatalogControls(profile = profile, selected = selected, onToggle = ::toggle)
                }
            } else if (deviceId == "lovespouse") {
                // LoveSpouse toys: the Bloom dial on top, mode grid beneath.
                BloomRoomCard(
                    levelActions = levelActions,
                    selected = selected,
                    rootModifier = Modifier.height(300.dp),
                    dialModifier = Modifier.fillMaxWidth().weight(1f),
                    onAction = ::play,
                    onOff = { vm.motorAction("off") },
                )
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 84.dp),
                ) {
                    LoveSpouseControls(selected = selected, onToggle = ::toggle)
                }
            } else {
                BloomRoomCard(
                    levelActions = levelActions,
                    selected = selected,
                    rootModifier = Modifier.weight(1f),
                    dialModifier = Modifier.fillMaxWidth().weight(1f),
                    onAction = ::play,
                    onOff = { vm.motorAction("off") },
                )

                Spacer(Modifier.height(14.dp))

                // --------------------------------------------- 3x3 command grid
                // Row 1: the three speeds (P1–P3). Rows 2–3: built-in programs P4–P9.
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
                // Clearance for the floating pause button.
                Spacer(Modifier.height(84.dp))
            }
        }

        // Floating pause/resume pill, centered above the page bottom.
        FloatingPauseButton(
            paused = paused,
            enabled = motorBusy,
            onClick = { vm.togglePause() },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
        )

        // Tap outside closes the menu; the scrim sits under the top bar so the
        // burger can also toggle it shut.
        AnimatedVisibility(
            visible = menuOpen,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(120)),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(top = 58.dp)
                    .background(Color.Black.copy(alpha = 0.35f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { menuOpen = false },
            )
        }
        AnimatedVisibility(
            visible = menuOpen,
            enter = fadeIn(tween(140)) +
                scaleIn(
                    initialScale = 0.92f,
                    transformOrigin = TransformOrigin(1f, 0f),
                    animationSpec = tween(190, easing = FastOutSlowInEasing),
                ) +
                slideInVertically(
                    initialOffsetY = { -it / 7 },
                    animationSpec = tween(190, easing = FastOutSlowInEasing),
                ),
            exit = fadeOut(tween(110)) +
                scaleOut(
                    targetScale = 0.95f,
                    transformOrigin = TransformOrigin(1f, 0f),
                    animationSpec = tween(140, easing = FastOutSlowInEasing),
                ),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 56.dp, end = 12.dp),
        ) {
            RoomMenuPanel(
                bleReady = bleReady,
                onDraw = { menuOpen = false; nav.navigate("draw") },
                onPatterns = { menuOpen = false; nav.navigate("patterns") },
                onLog = { menuOpen = false; nav.navigate("log") },
            )
        }
    }
}

/**
 * Compact centered pause/resume pill floating above the board. Shared by the
 * Room and the call's toy board so every device family gets the same control.
 */
@Composable
internal fun FloatingPauseButton(
    paused: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(26.dp)
    val fg = if (paused) {
        scheme.onPrimary
    } else {
        scheme.onSurface.copy(alpha = if (enabled) 1f else 0.55f)
    }
    val edge = when {
        paused -> scheme.primary
        enabled -> scheme.outlineVariant
        else -> scheme.outlineVariant.copy(alpha = 0.55f)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .width(184.dp)
            .height(52.dp)
            .shadow(10.dp, shape)
            .clip(shape)
            .background(if (paused) scheme.primary else scheme.surfaceContainerHigh)
            .border(1.dp, edge, shape)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Icon(
            if (paused) Lucide.Play else Lucide.Pause,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.size(8.dp))
        Text(
            if (paused) "RESUME" else "PAUSE",
            color = fg,
            fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = 1.sp,
        )
    }
}

/** Animated three-line burger that folds into an X. */
@Composable
private fun BurgerIcon(open: Boolean, tint: Color, modifier: Modifier = Modifier) {
    val p by animateFloatAsState(
        targetValue = if (open) 1f else 0f,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "burger",
    )
    Canvas(modifier = modifier.size(22.dp)) {
        val px = 1.dp.toPx()
        val stroke = 2f * px
        val cx = size.width / 2f
        val cy = size.height / 2f
        val half = size.width * 0.36f
        val gap = size.height * 0.27f
        val topY = cy - gap * (1f - p)
        val botY = cy + gap * (1f - p)
        val angle = (PI / 4.0 * p).toFloat()
        val c = cos(angle)
        val s = sin(angle)
        drawLine(
            tint,
            Offset(cx - c * half, topY - s * half),
            Offset(cx + c * half, topY + s * half),
            strokeWidth = stroke, cap = StrokeCap.Round,
        )
        drawLine(
            tint,
            Offset(cx - c * half, botY + s * half),
            Offset(cx + c * half, botY - s * half),
            strokeWidth = stroke, cap = StrokeCap.Round,
        )
        if (p < 0.98f) {
            drawLine(
                tint.copy(alpha = (1f - p).coerceIn(0f, 1f)),
                Offset(cx - half, cy), Offset(cx + half, cy),
                strokeWidth = stroke, cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun RoomMenuPanel(
    bleReady: Boolean,
    onDraw: () -> Unit,
    onPatterns: () -> Unit,
    onLog: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .width(232.dp)
            .clip(shape)
            .background(scheme.surfaceContainerHigh)
            .border(1.dp, scheme.outlineVariant, shape)
            .padding(vertical = 8.dp),
    ) {
        SectionLabel(
            "GAMES",
            modifier = Modifier.padding(start = 16.dp, top = 6.dp, bottom = 4.dp),
        )
        MenuRow(icon = Lucide.PenLine, label = "Draw", highlight = true, onClick = onDraw)
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .height(1.dp)
                .background(scheme.outlineVariant),
        )
        MenuRow(icon = Lucide.ListMusic, label = "Patterns", onClick = onPatterns)
        MenuRow(icon = Lucide.History, label = "Command log", onClick = onLog)
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .height(1.dp)
                .background(scheme.outlineVariant),
        )
        StatusChip(
            label = if (bleReady) "Connected" else "Server",
            color = if (bleReady) Yozakura.Jade else Yozakura.Lantern,
            icon = if (bleReady) Lucide.BluetoothConnected else Lucide.Radio,
            modifier = Modifier.padding(start = 14.dp, top = 2.dp, bottom = 6.dp),
        )
    }
}

@Composable
private fun MenuRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    highlight: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (highlight) scheme.primary else scheme.onSurfaceVariant,
            modifier = Modifier.size(17.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            color = scheme.onSurface,
            fontSize = 14.sp, lineHeight = 19.sp,
            fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

/**
 * The Room's inline Bloom card: readout, freehand speed dial and a hint. Drag
 * on the dial to pick levels live; release to stop.
 */
@Composable
internal fun BloomRoomCard(
    levelActions: List<String>,
    selected: String?,
    rootModifier: Modifier,
    dialModifier: Modifier,
    onAction: (String) -> Unit,
    onOff: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val draftRaw = remember { mutableStateListOf<Float>() }
    var drawing by remember { mutableStateOf(false) }
    var liveLevel by remember { mutableStateOf<Int?>(null) }
    val enabled = levelActions.isNotEmpty()

    val fromSelection = selected?.let { s ->
        levelActions.indexOf(s).takeIf { it >= 0 }?.plus(1)
    }
    val shownLevel = liveLevel ?: fromSelection

    Column(modifier = Modifier.fillMaxWidth().then(rootModifier)) {
        SectionLabel("BLOOM")
        BloomReadout(
            level = shownLevel,
            pill = shownLevel?.let { if (drawing) "running" else "last" },
        )
        Spacer(Modifier.height(6.dp))
        BloomCardBox(modifier = dialModifier) {
            BloomDial(
                pattern = null,
                draft = draftRaw,
                head = { 0f },
                activeLevel = liveLevel,
                showPlayhead = false,
                modifier = Modifier.fillMaxSize(),
                onStart = { x, y, radius ->
                    if (enabled) {
                        draftRaw.clear()
                        draftRaw.add(x)
                        draftRaw.add(y)
                        drawing = true
                        val lvl = bloomLevelFor(radius)
                        liveLevel = lvl
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAction(levelActions[(lvl - 1).coerceIn(0, levelActions.lastIndex)])
                    }
                },
                onMove = { x, y, radius ->
                    if (enabled && drawing) {
                        draftRaw.add(x)
                        draftRaw.add(y)
                        val lvl = bloomLevelFor(radius)
                        if (lvl != liveLevel) {
                            liveLevel = lvl
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onAction(levelActions[(lvl - 1).coerceIn(0, levelActions.lastIndex)])
                        }
                    }
                },
                onEnd = {
                    if (drawing) {
                        drawing = false
                        liveLevel = null
                        draftRaw.clear()
                        onOff()
                    }
                },
            )
        }
        if (!enabled) {
            // The drag hint is gone: the dial reads as a dial. The disabled
            // state keeps a line, otherwise a dead dial looks like a bug.
            Text(
                "No vibration modes to draw for this toy.",
                color = scheme.muted, fontSize = 12.sp, lineHeight = 16.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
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
        (1..5).chunked(3).forEach { trio ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                trio.forEach { n -> tile(Modifier.weight(1f), "s$n", "$n", scheme.secondary) }
            }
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
 * The shared catalog control board: the selected device's own control
 * groups, every tile showing the wave for its real command byte. Used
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
        profile.groups.forEach { group ->
            GroupLabel(group.title.uppercase())
            // Three across; a short last row stretches to fill the width
            // instead of leaving holes on the right.
            group.actions.chunked(3).forEach { row ->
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
