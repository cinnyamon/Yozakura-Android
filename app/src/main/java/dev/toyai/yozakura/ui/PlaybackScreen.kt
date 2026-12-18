package dev.toyai.yozakura.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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

    LaunchedEffect(Unit) { vm.refreshPatterns() }

    val p = list.firstOrNull { it.id == patternId }
    if (p == null) {
        Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
            Text("Pattern not found.", color = Yozakura.Dim, fontSize = 13.sp, lineHeight = 18.sp)
        }
        return
    }

    val playing = playingId == p.id
    var startFrac by remember { mutableStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var loop by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf(p.speed) }
    val segs = remember(p.id) {
        timelineFor(p.steps, p.intervalMs, p.durationMs)
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        // ---------------------------------------------------------------- header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp),
        ) {
            IconButton(onClick = { vm.stopPattern(); nav.popBackStack() }) {
                Icon(Lucide.ChevronLeft, contentDescription = "Back", tint = Yozakura.Soft)
            }
            Spacer(Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    p.name, color = Yozakura.Paper, fontSize = 20.sp, lineHeight = 26.sp,
                    fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Text(
                    "every ${fmtDur(p.intervalMs / 1000f)} · ${fmtDur(p.durationMs / 1000f)}" +
                        if (p.randomOrder) " · random order" else "",
                    color = Yozakura.Dim, fontSize = 11.sp, lineHeight = 15.sp,
                )
            }
        }

        // ------------------------------------------------- oscilloscope + head
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Yozakura.Panel)
                .border(
                    width = if (playing) 1.5.dp else 1.dp,
                    color = if (playing) Yozakura.Blossom.copy(alpha = 0.45f) else Yozakura.Line,
                    shape = RoundedCornerShape(24.dp),
                ),
        ) {
            WaveformView(
                segs = segs,
                progress = if (playing) head else startFrac,
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 14.dp),
                tint = Yozakura.Blossom,
            )
        }

        // ------------------------------------------------------------ scrubber
        Spacer(Modifier.height(10.dp))
        // Elapsed vs total, in real (speed-scaled) time, above the bar.
        val totalRealMs = (p.durationMs / speed).toLong().coerceAtLeast(1L)
        val elapsedMs = ((if (playing) head else startFrac) * totalRealMs).toLong()
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                fmtDur(elapsedMs / 1000f), color = Yozakura.Soft,
                fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.weight(1f))
            Text(
                fmtDur(totalRealMs / 1000f), color = Yozakura.Dim, fontSize = 11.sp, lineHeight = 15.sp,
            )
        }
        Spacer(Modifier.height(2.dp))
        MiniSlider(
            value = if (playing && !dragging) head else startFrac,
            range = 0f..1f,
            accent = Yozakura.Blossom,
            onChange = { dragging = true; startFrac = it },
            onDone = {
                dragging = false
                if (playing) vm.playPattern(p, startFrac, loop, speed)
            },
        )
        Text(
            if (playing) if (loop) "playing · looping" else "playing"
            else "drag to pick a start point",
            color = Yozakura.Dim, fontSize = 11.sp, lineHeight = 15.sp,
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
                    tint = if (loop) Yozakura.Lantern else Yozakura.Dim,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(28.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(
                        if (playing) Yozakura.Grape else Yozakura.Blossom,
                    )
                    .border(
                        width = if (playing) 1.5.dp else 0.dp,
                        color = Yozakura.Blossom.copy(alpha = 0.6f),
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
                    tint = if (playing) Yozakura.Blossom else Yozakura.Ink,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(Modifier.width(28.dp))
            Text(
                "${fmtSpeed(speed)}x",
                color = Yozakura.Dim, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold,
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
                .clip(RoundedCornerShape(20.dp))
                .background(Yozakura.Panel)
                .border(1.dp, Yozakura.Line, RoundedCornerShape(20.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "SPEED", color = Yozakura.Dim, fontSize = 10.sp, lineHeight = 14.sp,
                    fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "${fmtSpeed(speed)}x", color = Yozakura.Moon,
                    fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold,
                )
            }
            MiniSlider(
                value = speed,
                range = 0.25f..4f,
                accent = Yozakura.Moon,
                onChange = { speed = it },
                onDone = { if (playing) vm.playPattern(p, head, loop, speed) },
            )
        }

        Spacer(Modifier.height(18.dp))

        // ------------------------------------------------------- step sequence
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "SEQUENCE", color = Yozakura.Dim, fontSize = 10.sp, lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp,
            )
            Spacer(Modifier.weight(1f))
            Text(
                if (p.steps.size == 1) "1 step" else "${p.steps.size} steps",
                color = Yozakura.Dim, fontSize = 10.sp, lineHeight = 14.sp,
            )
        }
        Spacer(Modifier.height(8.dp))
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            p.steps.forEach { act -> StepTile(act) }
        }
    }
}

/** One step of the sequence: compact label plus its wave trace. */
@Composable
private fun StepTile(action: String) {
    val label = when {
        action.startsWith("speed") -> "S" + action.removePrefix("speed")
        action.startsWith("pattern") -> "P" + action.removePrefix("pattern")
        else -> action
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Yozakura.Panel)
            .border(1.dp, Yozakura.Line, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text(
            label, color = Yozakura.Paper.copy(alpha = 0.9f),
            fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.width(7.dp))
        WaveIcon(action, modifier = Modifier.width(30.dp).height(12.dp),
                 tint = Yozakura.Moon)
    }
}

/**
 * A slim custom slider: thin rounded track, soft progress fill, round thumb.
 * Drag or tap anywhere to set the value; `onDone` fires on release.
 */
@Composable
private fun MiniSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
) {
    val current by rememberUpdatedState(onChange)
    val end by rememberUpdatedState(onDone)
    fun Modifier.track(): Modifier = pointerInput(range) {
        val w = size.width.toFloat()
        fun toFrac(x: Float) =
            (range.start + (x / w) * (range.endInclusive - range.start))
                .coerceIn(range.start, range.endInclusive)
        detectDragGestures(
            onDragStart = { current(toFrac(it.x)) },
            onDrag = { change, _ -> change.consume(); current(toFrac(change.position.x)) },
            onDragEnd = { end() },
            onDragCancel = { end() },
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
            .track()
            .pointerInput(range) {
                val w = size.width.toFloat()
                fun toFrac(x: Float) =
                    (range.start + (x / w) * (range.endInclusive - range.start))
                        .coerceIn(range.start, range.endInclusive)
                detectTapGestures { current(toFrac(it.x)); end() }
            },
    ) {
        val frac = ((value - range.start) / (range.endInclusive - range.start))
            .coerceIn(0f, 1f)
        Canvas(Modifier.fillMaxSize()) {
            val cy = size.height / 2
            val h = 6.dp.toPx()
            val r = CornerRadius(h / 2, h / 2)
            drawRoundRect(
                color = Yozakura.Line.copy(alpha = 0.55f),
                topLeft = Offset(0f, cy - h / 2),
                size = Size(size.width, h),
                cornerRadius = r,
            )
            val tw = size.width * frac
            drawRoundRect(
                color = accent.copy(alpha = 0.5f),
                topLeft = Offset(0f, cy - h / 2),
                size = Size(tw, h),
                cornerRadius = r,
            )
            val tr = 8.dp.toPx()
            val tx = tw.coerceIn(tr, size.width - tr)
            drawCircle(color = accent, radius = tr, center = Offset(tx, cy))
            drawCircle(color = Yozakura.Ink, radius = tr * 0.38f, center = Offset(tx, cy))
        }
    }
}

private fun fmtSpeed(s: Float): String =
    if (s == s.toLong().toFloat()) "${s.toLong()}" else "${"%.2f".format(s).trimEnd('0').trimEnd('.')}"

private fun fmtDur(s: Float): String =
    if (s >= 60f) {
        val m = (s / 60f).toInt(); val r = (s % 60f).toInt()
        if (r == 0) "${m}m" else "${m}m ${r}s"
    } else if (s == s.toLong().toFloat()) "${s.toLong()}s" else "${"%.1f".format(s)}s"