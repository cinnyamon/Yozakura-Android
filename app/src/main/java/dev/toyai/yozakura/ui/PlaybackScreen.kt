package dev.toyai.yozakura.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Repeat

/**
 * Custom playback for one saved pattern: an oscilloscope trace of the whole
 * timeline with a playhead, a song-bar scrubber to start anywhere, loop, and
 * a 0.25x to 4x speed. Everything runs on the phone's own Bluetooth.
 */
@Composable
fun PlaybackScreen(nav: NavHostController, vm: ChatViewModel, patternId: String) {
    val list by vm.patternList.collectAsState()
    val playingId by vm.playingPatternId.collectAsState()
    val head by vm.patternHead.collectAsState()
    val activeSchedule by vm.patternSchedule.collectAsState()
    val deviceId by vm.deviceId.collectAsState()
    val catalogReady by dev.toyai.yozakura.data.Devices.catalogReady.collectAsState()
    val deviceProfile = remember(deviceId, catalogReady) {
        dev.toyai.yozakura.data.Devices.profile(deviceId)
    }

    LaunchedEffect(Unit) { vm.refreshPatterns() }

    val p = list.firstOrNull { it.id == patternId }
    if (p == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(20.dp),
        ) {
            Text(
                "Pattern not found.",
                color = MaterialTheme.colorScheme.muted,
                fontSize = 13.sp, lineHeight = 18.sp,
            )
        }
        return
    }

    val playing = playingId == p.id
    var startFrac by remember { mutableStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var loop by remember { mutableStateOf(false) }
    var speed by remember(p.id) { mutableStateOf(p.speed) }
    // While idle, show a stable preview schedule; while playing, follow the
    // exact schedule the toy is running (including random picks and waits).
    val previewSlots = remember(
        p.id, p.steps, p.intervalMs, p.durationMs, p.randomOrder, p.maxIntervalMs,
    ) {
        dev.toyai.yozakura.data.buildPatternSchedule(
            p.steps, p.intervalMs, p.durationMs, p.randomOrder, p.maxIntervalMs,
            seed = p.id.hashCode().toLong(),
        )
    }
    val schedule = activeSchedule?.takeIf { playing && it.patternId == p.id }?.slots
        ?: previewSlots
    val segs = remember(schedule, p.durationMs, deviceProfile) {
        timelineFor(schedule, p.durationMs, profile = deviceProfile)
    }
    val scheme = MaterialTheme.colorScheme

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        // ---------------------------------------------------------------- header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        ) {
            IconButton(onClick = { vm.stopPattern(); nav.popBackStack() }) {
                Icon(Lucide.ChevronLeft, contentDescription = "Back", tint = scheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    p.name, color = scheme.onSurface,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                val sp = speed.coerceAtLeast(0.25f)
                val lo = fmtDur(p.intervalMs / 1000f / sp)
                val hi = fmtDur(p.maxIntervalMs / 1000f / sp)
                Text(
                    (if (p.maxIntervalMs > p.intervalMs) "every $lo-$hi" else "every $lo") +
                        " · ${fmtDur(p.durationMs / 1000f / sp)}" +
                        if (p.randomOrder) " · random order" else "",
                    color = scheme.muted, fontSize = 11.sp, lineHeight = 15.sp,
                )
            }
        }

        // ------------------------------------------------- oscilloscope + head
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(scheme.surfaceContainer)
                .border(
                    width = if (playing) 1.5.dp else 1.dp,
                    color = if (playing) scheme.primary.copy(alpha = 0.55f) else scheme.outlineVariant,
                    shape = RoundedCornerShape(20.dp),
                ),
        ) {
            WaveformView(
                segs = segs,
                progress = if (playing) head else startFrac,
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 14.dp),
                tint = scheme.primary,
            )
        }

        // ------------------------------------------------------------ scrubber
        Spacer(Modifier.height(10.dp))
        // Elapsed vs total, in real (speed-scaled) time, above the bar.
        val totalRealMs = (p.durationMs / speed).toLong().coerceAtLeast(1L)
        val elapsedMs = ((if (playing) head else startFrac) * totalRealMs).toLong()
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                fmtDur(elapsedMs / 1000f), color = scheme.onSurfaceVariant,
                fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.weight(1f))
            Text(
                fmtDur(totalRealMs / 1000f), color = scheme.muted,
                fontSize = 11.sp, lineHeight = 15.sp,
            )
        }
        Spacer(Modifier.height(2.dp))
        MiniSlider(
            value = if (playing && !dragging) head else startFrac,
            range = 0f..1f,
            accent = scheme.primary,
            onChange = { dragging = true; startFrac = it },
            onDone = {
                dragging = false
                if (playing) vm.playPattern(p, startFrac, loop, speed)
            },
        )
        Text(
            if (playing) if (loop) "playing · looping" else "playing"
            else "drag to pick a start point",
            color = scheme.muted, fontSize = 11.sp, lineHeight = 15.sp,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(14.dp))

        // -------------------------------------------------------- transport row
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = {
                loop = !loop
                if (playing) vm.playPattern(p, head, loop, speed)
            }) {
                Icon(
                    Lucide.Repeat, contentDescription = "Loop",
                    tint = if (loop) scheme.tertiary else scheme.muted,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(28.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(if (playing) scheme.primaryContainer else scheme.primary)
                    .border(
                        width = if (playing) 1.5.dp else 0.dp,
                        color = scheme.primary.copy(alpha = 0.6f),
                        shape = CircleShape,
                    )
                    .clickable {
                        if (playing) vm.stopPattern()
                        else vm.playPattern(p, startFrac, loop, speed)
                    },
            ) {
                Icon(
                    if (playing) Lucide.Pause else Lucide.Play,
                    contentDescription = if (playing) "Stop" else "Play",
                    tint = if (playing) scheme.onPrimaryContainer else scheme.onPrimary,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(Modifier.width(28.dp))
            Text(
                "${fmtSpeed(speed)}x",
                color = scheme.muted, fontSize = 13.sp, lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(44.dp),
            )
            Spacer(Modifier.weight(1f))
        }

        Spacer(Modifier.height(18.dp))

        // ---------------------------------------------------------- speed card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(scheme.surfaceContainer)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("SPEED")
                Spacer(Modifier.weight(1f))
                Text(
                    "${fmtSpeed(speed)}x", color = scheme.secondary,
                    fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold,
                )
            }
            MiniSlider(
                value = speed,
                range = 0.25f..4f,
                accent = scheme.secondary,
                onChange = { speed = it },
                onDone = { if (playing) vm.playPattern(p, head, loop, speed) },
            )
        }

        Spacer(Modifier.height(18.dp))

        // ------------------------------------------------------- step sequence
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("SEQUENCE")
            Spacer(Modifier.weight(1f))
            Text(
                if (p.steps.size == 1) "1 step" else "${p.steps.size} steps",
                color = scheme.muted, fontSize = 10.sp, lineHeight = 14.sp,
            )
        }
        Spacer(Modifier.height(8.dp))
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            p.steps.forEach { act -> StepTile(act, deviceProfile) }
        }
    }
}

/** One step of the sequence: compact label plus its wave trace. */
@Composable
private fun StepTile(
    action: String,
    profile: dev.toyai.yozakura.data.DeviceProfile? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val label = profile?.actionById(action)?.label ?: when {
        action.startsWith("speed") -> "S" + action.removePrefix("speed")
        action.startsWith("pattern") -> "P" + action.removePrefix("pattern")
        else -> action
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(scheme.surfaceContainer)
            .border(1.dp, scheme.outlineVariant, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text(
            label, color = scheme.onSurface.copy(alpha = 0.9f),
            fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.width(7.dp))
        ActionViz(action, modifier = Modifier.width(30.dp).height(12.dp),
                  tint = scheme.secondary, profile = profile)
    }
}

private fun fmtDur(s: Float): String =
    if (s >= 60f) {
        val m = (s / 60f).toInt(); val r = (s % 60f).toInt()
        if (r == 0) "${m}m" else "${m}m ${r}s"
    } else if (s == s.toLong().toFloat()) "${s.toLong()}s" else "${"%.1f".format(s)}s"
