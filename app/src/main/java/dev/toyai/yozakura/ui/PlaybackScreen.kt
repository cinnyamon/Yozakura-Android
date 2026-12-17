package dev.toyai.yozakura.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
            Text("Pattern not found.", color = Yozakura.Dim, fontSize = 13.sp)
        }
        return
    }

    val playing = playingId == p.id
    var startFrac by remember { mutableStateOf(0f) }
    var loop by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf(p.speed) }
    val segs = remember(p.id) {
        timelineFor(p.steps, p.intervalMs, p.durationMs)
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        ) {
            IconButton(onClick = { vm.stopPattern(); nav.popBackStack() }) {
                Icon(Lucide.ChevronLeft, contentDescription = "Back", tint = Yozakura.Soft)
            }
            Text(p.name, style = MaterialTheme.typography.titleMedium,
                 maxLines = 1,
                 overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                 modifier = Modifier.weight(1f))
        }

        // ------------------------------------------------- oscilloscope + head
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
        ) {
            WaveformView(
                segs = segs,
                progress = if (playing) head else startFrac,
                modifier = Modifier.fillMaxSize().padding(10.dp),
                tint = Yozakura.Blossom,
            )
        }

        // ------------------------------------------------------------ scrubber
        Slider(
            value = startFrac,
            onValueChange = { startFrac = it },
            onValueChangeFinished = {
                if (playing) vm.playPattern(p, startFrac, loop, speed)
            },
            colors = SliderDefaults.colors(
                thumbColor = Yozakura.Blossom,
                activeTrackColor = Yozakura.Blossom,
                inactiveTrackColor = Yozakura.Line,
            ),
        )
        Text(
            if (playing) "playing" else "drag to pick a start point",
            color = Yozakura.Dim, fontSize = 11.sp,
        )

        Spacer(Modifier.height(6.dp))

        // -------------------------------------------------------- transport row
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = {
                    if (playing) vm.stopPattern()
                    else vm.playPattern(p, startFrac, loop, speed)
                },
                modifier = Modifier.size(52.dp),
            ) {
                Icon(
                    if (playing) Lucide.Pause else Lucide.Play,
                    contentDescription = if (playing) "Stop" else "Play",
                    tint = if (playing) Yozakura.EmberHi else Yozakura.Jade,
                    modifier = Modifier.size(26.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            IconButton(onClick = {
                loop = !loop
                if (playing) vm.playPattern(p, head, loop, speed)
            }) {
                Icon(Lucide.Repeat, contentDescription = "Loop",
                     tint = if (loop) Yozakura.Lantern else Yozakura.Dim,
                     modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.weight(1f))
            Text(
                "${fmtSpeed(speed)}x",
                color = Yozakura.Paper, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            )
        }

        Slider(
            value = speed,
            onValueChange = { speed = it },
            onValueChangeFinished = {
                if (playing) vm.playPattern(p, head, loop, speed)
            },
            valueRange = 0.25f..4f,
            colors = SliderDefaults.colors(
                thumbColor = Yozakura.Moon,
                activeTrackColor = Yozakura.Moon,
                inactiveTrackColor = Yozakura.Line,
            ),
        )
        Text(
            "speed · ${fmtSpeed(speed)}x" + if (loop) " · looping" else "",
            color = Yozakura.Dim, fontSize = 11.sp,
        )

        Spacer(Modifier.height(14.dp))

        // ------------------------------------------------------------- meta
        val dur = p.durationMs / 1000
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            p.steps.forEach { Text(
                it, color = Yozakura.Soft, fontSize = 11.sp,
                modifier = Modifier
                    .clip(MaterialTheme.shapes.small)
                    .background(Yozakura.Panel)
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            ) }
        }
        Text(
            "every ${p.intervalMs / 1000f}s · " +
                (if (dur >= 60) "${dur / 60}m ${dur % 60}s" else "${dur}s") +
                if (p.randomOrder) " · random order" else "",
            color = Yozakura.Dim, fontSize = 12.sp,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

private fun fmtSpeed(s: Float): String =
    if (s == s.toLong().toFloat()) "${s.toLong()}" else "${"%.2f".format(s).trimEnd('0').trimEnd('.')}"