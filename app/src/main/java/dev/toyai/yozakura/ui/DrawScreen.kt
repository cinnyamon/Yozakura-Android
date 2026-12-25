package dev.toyai.yozakura.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Play
import dev.toyai.yozakura.data.BloomPattern
import dev.toyai.yozakura.data.BloomPresets
import dev.toyai.yozakura.data.Devices
import dev.toyai.yozakura.data.bloomBuildPattern
import dev.toyai.yozakura.data.bloomLevelFor
import dev.toyai.yozakura.data.bloomRadiusAt

/**
 * The full Draw screen: an empty Bloom dial you draw a freehand trail on, the
 * trail plays back on repeat until Stop, and every completed drawing is saved
 * under Recorded above the built-in presets.
 */
@Composable
fun DrawScreen(nav: NavHostController, vm: ChatViewModel) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val deviceId by vm.deviceId.collectAsState()
    val catalogReady by Devices.catalogReady.collectAsState()
    val profile = remember(deviceId, catalogReady) { Devices.profile(deviceId) }
    val levelActions = remember(deviceId, catalogReady, profile) {
        bloomLevelActions(deviceId, profile)
    }
    val recorded by vm.recordedBlooms.collectAsState()
    val playing by vm.bloomPlaying.collectAsState()
    // Read only in the dial's draw pass, so playhead ticks do not recompose
    // the whole screen.
    val headState = vm.bloomHead.collectAsState()
    val playLevel by vm.bloomLevel.collectAsState()
    val savedAccents = listOf(scheme.primary, scheme.secondary, scheme.tertiary)

    LaunchedEffect(Unit) { vm.refreshBlooms() }
    DisposableEffect(Unit) {
        onDispose { vm.stopBloom() }
    }

    var current by remember { mutableStateOf<BloomPattern?>(null) }
    var confirmDelete by remember { mutableStateOf<BloomPattern?>(null) }

    val draftRaw = remember { mutableStateListOf<Float>() }
    var drawing by remember { mutableStateOf(false) }
    var drawStartedAt by remember { mutableStateOf(0L) }
    var liveLevel by remember { mutableStateOf<Int?>(null) }

    val shownLevel = when {
        drawing -> liveLevel
        playing -> playLevel
        else -> current?.let { bloomLevelFor(bloomRadiusAt(it.points, 0f)) }
    }
    val pill = when {
        drawing -> "drawing"
        playing -> "playing"
        current != null -> "ready"
        else -> null
    }
    val canPlay = current != null && levelActions.isNotEmpty()

    fun startLoop(p: BloomPattern, fromT: Float = 0f) {
        if (levelActions.isEmpty()) return
        vm.cancelPatternSilently()
        vm.playBloom(p, levelActions, fromT = fromT)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        // --------------------------------------------------------------- header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp),
        ) {
            IconButton(
                onClick = { nav.popBackStack() },
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    Lucide.ChevronLeft,
                    contentDescription = "Back",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(26.dp),
                )
            }
            Text(
                "Draw a pattern",
                color = scheme.onSurface,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Medium,
                fontSize = 25.sp,
                lineHeight = 32.sp,
                letterSpacing = (-0.3).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 2.dp),
            )
        }

        Text(
            "Draw with your finger. Farther from the center is stronger.",
            color = scheme.onSurfaceVariant,
            fontSize = 12.5.sp,
            lineHeight = 19.sp,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 2.dp),
        )

        // -------------------------------------------------------------- readout
        BloomReadout(
            level = shownLevel,
            pill = pill,
            numeralSize = 54,
            modifier = Modifier.fillMaxWidth().padding(start = 2.dp, top = 2.dp, bottom = 4.dp),
        )

        // ----------------------------------------------------------------- dial
        BloomCardBox(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(360.dp),
        ) {
            BloomDial(
                pattern = if (drawing) null else current,
                draft = draftRaw,
                head = { headState.value },
                activeLevel = if (drawing) liveLevel else playLevel,
                showPlayhead = true,
                modifier = Modifier.fillMaxSize(),
                onStart = { x, y, radius ->
                    if (levelActions.isNotEmpty()) {
                        vm.cancelPatternSilently()
                        vm.stopBloom()
                        draftRaw.clear()
                        draftRaw.add(x)
                        draftRaw.add(y)
                        drawing = true
                        drawStartedAt = System.currentTimeMillis()
                        val lvl = bloomLevelFor(radius)
                        liveLevel = lvl
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        vm.motorAction(levelActions[(lvl - 1).coerceIn(0, levelActions.lastIndex)])
                    }
                },
                onMove = { x, y, radius ->
                    if (drawing) {
                        draftRaw.add(x)
                        draftRaw.add(y)
                        val lvl = bloomLevelFor(radius)
                        if (lvl != liveLevel) {
                            liveLevel = lvl
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            vm.motorAction(levelActions[(lvl - 1).coerceIn(0, levelActions.lastIndex)])
                        }
                    }
                },
                onEnd = {
                    if (drawing) {
                        drawing = false
                        val raw = draftRaw.toList()
                        val elapsed = (System.currentTimeMillis() - drawStartedAt)
                            .coerceIn(1500L, 30000L)
                        liveLevel = null
                        draftRaw.clear()
                        val now = System.currentTimeMillis()
                        val built = bloomBuildPattern(
                            raw = raw,
                            durationMs = elapsed,
                            id = "rec:$now",
                            name = vm.nextBloomName(),
                            createdAt = now,
                        )
                        if (built != null && levelActions.isNotEmpty()) {
                            vm.recordBloom(built)
                            current = built
                            vm.playBloom(built, levelActions)
                        } else {
                            vm.motorAction("off")
                        }
                    }
                },
            )
        }

        // ------------------------------------------------------------- buttons
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .border(1.dp, scheme.outlineVariant, RoundedCornerShape(26.dp))
                    .clickable {
                        vm.stopBloom()
                        current = null
                        drawing = false
                        liveLevel = null
                        draftRaw.clear()
                    },
            ) {
                Text(
                    "Clear",
                    color = scheme.onSurfaceVariant,
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .weight(2f)
                    .height(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(
                        if (playing || canPlay) scheme.primary
                        else scheme.surfaceContainerHigh
                    )
                    .clickable(enabled = playing || canPlay) {
                        if (playing) {
                            vm.stopBloom()
                        } else {
                            current?.let { startLoop(it) }
                        }
                    },
            ) {
                val fg = if (playing || canPlay) scheme.onPrimary else scheme.muted
                if (playing) {
                    androidx.compose.foundation.layout.Box(
                        Modifier
                            .size(12.dp)
                            .clip(RoundedCornerShape(2.5.dp))
                            .background(fg),
                    )
                } else {
                    Icon(
                        Lucide.Play,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    if (playing) "Stop" else "Play",
                    color = fg,
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // ------------------------------------------------------ saved patterns
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        ) {
            Text(
                "Saved patterns",
                color = scheme.onSurfaceVariant,
                fontSize = 12.sp, lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.4.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${recorded.size + BloomPresets.all.size}",
                color = scheme.muted,
                fontSize = 12.sp, lineHeight = 16.sp,
            )
        }

        if (recorded.isNotEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            ) {
                BloomCategoryLabel("RECORDED")
                Spacer(Modifier.weight(1f))
                Text(
                    "Hold to delete",
                    color = scheme.muted,
                    fontSize = 10.sp, lineHeight = 14.sp,
                )
            }
            BloomSavedRow(
                items = recorded,
                currentId = current?.id,
                accentAt = { i -> savedAccents[i % savedAccents.size] },
                onClick = { p ->
                    current = p
                    startLoop(p)
                },
                onLongClick = { p -> confirmDelete = p },
            )
        }

        BloomCategoryLabel("PRESETS", Modifier.padding(top = 10.dp))
        BloomSavedRow(
            items = BloomPresets.all,
            currentId = current?.id,
            accentAt = { i -> savedAccents[i % savedAccents.size] },
            onClick = { p ->
                current = p
                startLoop(p)
            },
        )

        Spacer(Modifier.height(18.dp))
    }

    // -------------------------------------------------------- delete confirm
    confirmDelete?.let { pattern ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            containerColor = scheme.surfaceContainer,
            title = { Text("Delete pattern?", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    pattern.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteBloom(pattern.id)
                    if (current?.id == pattern.id) {
                        current = null
                    }
                    confirmDelete = null
                }) {
                    Text("Delete", color = scheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Keep") }
            },
        )
    }
}

@Composable
private fun BloomCategoryLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = MaterialTheme.colorScheme.muted,
        fontSize = 10.sp, lineHeight = 14.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.6.sp,
        modifier = modifier,
    )
}

@Composable
private fun BloomSavedRow(
    items: List<BloomPattern>,
    currentId: String?,
    accentAt: (Int) -> Color,
    onClick: (BloomPattern) -> Unit,
    onLongClick: ((BloomPattern) -> Unit)? = null,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(0.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        itemsIndexed(items, key = { _, p -> p.id }) { i, p ->
            val accent = accentAt(i)
            BloomSavedCard(
                name = p.name,
                accent = accent,
                selected = currentId == p.id,
                onClick = { onClick(p) },
                onLongClick = onLongClick?.let { cb -> { cb(p) } },
            ) { m ->
                BloomMiniDial(pattern = p, accent = accent, modifier = m)
            }
        }
    }
}
