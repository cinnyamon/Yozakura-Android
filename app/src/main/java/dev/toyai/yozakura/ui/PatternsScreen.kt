package dev.toyai.yozakura.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Square
import com.composables.icons.lucide.Star
import com.composables.icons.lucide.StarOff
import com.composables.icons.lucide.Trash2
import dev.toyai.yozakura.data.SavedPattern

/**
 * The pattern library: everything the AI created, plus duplicates collapsed.
 * Favorite, replay, adjust the speed, or delete. Playing a pattern runs it
 * on the phone's own Bluetooth.
 */
@Composable
fun PatternsScreen(nav: NavHostController, vm: ChatViewModel) {
    val list by vm.patternList.collectAsState()
    val playingId by vm.playingPatternId.collectAsState()
    val scheme = MaterialTheme.colorScheme

    LaunchedEffect(Unit) { vm.refreshPatterns() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        ) {
            IconButton(onClick = { nav.popBackStack() }) {
                Icon(Lucide.ChevronLeft, contentDescription = "Back",
                     tint = scheme.onSurfaceVariant)
            }
            Text("Patterns", style = MaterialTheme.typography.titleLarge,
                 modifier = Modifier.weight(1f))
        }

        if (list.isEmpty()) {
            Text("No saved patterns yet. Ask a companion to build one.",
                 color = scheme.muted, fontSize = 13.sp, lineHeight = 18.sp,
                 modifier = Modifier.padding(top = 12.dp))
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(list) { p ->
                PatternCard(
                    p = p,
                    playing = playingId == p.id,
                    onOpen = { nav.navigate("playback/${p.id}") },
                    onToggleFavorite = { vm.toggleFavorite(p.id) },
                    onPlay = { vm.playPattern(p) },
                    onStop = { vm.stopPattern() },
                    onSpeed = { vm.setPatternSpeed(p.id, it) },
                    onSpeedDone = { vm.restartPatternIfPlaying(p.id) },
                    onDelete = { vm.deletePattern(p.id) },
                )
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun PatternCard(
    p: SavedPattern,
    playing: Boolean,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onPlay: () -> Unit,
    onStop: () -> Unit,
    onSpeed: (Float) -> Unit,
    onSpeedDone: () -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable { onOpen() }
            .background(if (playing) scheme.primaryContainer else scheme.surfaceContainer)
            .padding(14.dp),
    ) {
        Column {
            // name row: star, name, delete
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onToggleFavorite, modifier = Modifier.size(32.dp)) {
                    Icon(
                        if (p.favorite) Lucide.Star else Lucide.StarOff,
                        contentDescription = "Favorite",
                        tint = if (p.favorite) scheme.tertiary else scheme.muted,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    p.name,
                    color = if (playing) scheme.onPrimaryContainer else scheme.onSurface,
                    fontSize = 14.sp, lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(Lucide.Trash2, contentDescription = "Delete",
                         tint = scheme.muted, modifier = Modifier.size(16.dp))
                }
            }

            // meta line: effective cadence and duration at the saved speed
            val sp = p.speed.coerceAtLeast(0.25f)
            val dur = p.durationMs / sp / 1000f
            val meta = buildString {
                val lo = fmtSec(p.intervalMs / 1000f / sp)
                val hi = fmtSec(p.maxIntervalMs / 1000f / sp)
                append(
                    if (p.maxIntervalMs > p.intervalMs) "every $lo-$hi"
                    else "every $lo"
                )
                append(" · ")
                append(
                    if (dur >= 60f) "${(dur / 60f).toInt()}m ${(dur % 60f).toInt()}s"
                    else fmtSec(dur)
                )
                if (sp != 1f) append(" · ${fmtSpeed(sp)}x")
                if (p.randomOrder) append(" · random")
                append(" · ")
                append("${p.steps.size} steps")
            }
            Text(
                meta,
                color = if (playing) scheme.onPrimaryContainer.copy(alpha = 0.72f)
                        else scheme.muted,
                fontSize = 12.sp, lineHeight = 16.sp,
            )

            Spacer(Modifier.height(8.dp))

            // play/stop + speed slider
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { if (playing) onStop() else onPlay() },
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        if (playing) Lucide.Square else Lucide.Play,
                        contentDescription = if (playing) "Stop" else "Play",
                        tint = if (playing) scheme.error else scheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    MiniSlider(
                        value = p.speed,
                        range = 0.25f..4f,
                        accent = if (playing) scheme.onPrimaryContainer else scheme.primary,
                        onChange = onSpeed,
                        onDone = onSpeedDone,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    "${fmtSpeed(p.speed)}x",
                    color = if (playing) scheme.onPrimaryContainer else scheme.onSurface,
                    fontSize = 12.sp, lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(38.dp),
                )
            }
        }
    }
}

private fun fmtSec(s: Float): String =
    if (s == s.toLong().toFloat()) "${s.toLong()}s" else "${"%.1f".format(s)}s"
