package dev.toyai.yozakura.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.toyai.yozakura.data.ActionKind
import dev.toyai.yozakura.data.BLOOM_R1
import dev.toyai.yozakura.data.BLOOM_R2
import dev.toyai.yozakura.data.BLOOM_R3
import dev.toyai.yozakura.data.BloomPattern
import dev.toyai.yozakura.data.DeviceProfile
import dev.toyai.yozakura.data.bloomLevelFor
import dev.toyai.yozakura.data.bloomPointAt
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** Level 1..3 colors: gentle amber, medium violet, strong blossom. */
@Composable
internal fun bloomLevelColors(): List<Color> {
    val scheme = MaterialTheme.colorScheme
    return remember(scheme.tertiary, scheme.secondary, scheme.primary) {
        listOf(scheme.tertiary, scheme.secondary, scheme.primary)
    }
}

/**
 * Actions for the dial's three speed levels (index 0 = gentle .. 2 = strong).
 * Classic uses its own speeds, LoveSpouse its first vibration modes, and every
 * catalog toy the first three vibration modes of its first vibration bank.
 */
internal fun bloomLevelActions(deviceId: String, profile: DeviceProfile?): List<String> {
    if (deviceId == "lovespouse") return listOf("v1", "v2", "v3")
    if (deviceId == "classic" || profile == null && !deviceId.startsWith("muse:")) {
        return listOf("speed1", "speed2", "speed3")
    }
    if (profile != null && profile.isCatalog) {
        val bank = profile.groups.firstOrNull { g ->
            g.actions.count { it.kind == ActionKind.VIBRATION } >= 3
        }
        val vib = bank?.actions?.filter { it.kind == ActionKind.VIBRATION }
            ?: profile.groups.flatMap { it.actions }.filter { it.kind == ActionKind.VIBRATION }
        return when {
            vib.size >= 3 -> vib.take(3).map { it.id }
            vib.size == 2 -> listOf(vib[0].id, vib[1].id, vib[1].id)
            vib.size == 1 -> List(3) { vib[0].id }
            else -> profile.groups.flatMap { it.actions }.take(3).map { it.id }
        }
    }
    return emptyList()
}

private data class DialGeom(val center: Offset, val rOut: Float)

private fun dialGeom(w: Float, h: Float): DialGeom {
    val rOut = min(w * 0.395f, h * 0.38f).coerceAtLeast(1f)
    return DialGeom(Offset(w / 2f, h / 2f), rOut)
}

/** Build a canvas path from normalized freehand points around [center]. */
private fun freehandPath(points: List<Float>, center: Offset, scale: Float): Path? {
    val n = points.size / 2
    if (n < 2) return null
    val path = Path()
    path.moveTo(center.x + points[0] * scale, center.y + points[1] * scale)
    for (i in 1 until n) {
        path.lineTo(center.x + points[i * 2] * scale, center.y + points[i * 2 + 1] * scale)
    }
    return path
}

/**
 * The Bloom dial: three strength rings, tick spokes, the freehand trail,
 * playhead, ring badges and pointer drawing. Used inline on The Room and on
 * the full Draw screen. Points are normalized to the outer ring, so the trail
 * always sits under the finger and can run past the dashed speed-3 ring.
 */
@Composable
internal fun BloomDial(
    pattern: BloomPattern?,
    draft: List<Float>,
    head: () -> Float,
    activeLevel: Int?,
    showPlayhead: Boolean,
    modifier: Modifier = Modifier,
    onStart: (x: Float, y: Float, radius: Float) -> Unit,
    onMove: (x: Float, y: Float, radius: Float) -> Unit,
    onEnd: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val levels = bloomLevelColors()
    val c1 = levels[0]
    val c2 = levels[1]
    val c3 = levels[2]
    val cardBg = scheme.surface
    val textMeasurer = rememberTextMeasurer()
    val badgeStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
    )
    val badges = remember(textMeasurer, c1, c2, c3) {
        listOf(1, 2, 3).map { n ->
            val c = if (n == 1) c1 else if (n == 2) c2 else c3
            textMeasurer.measure(AnnotatedString("$n"), badgeStyle.copy(color = c))
        }
    }
    val start by rememberUpdatedState(onStart)
    val move by rememberUpdatedState(onMove)
    val end by rememberUpdatedState(onEnd)

    Canvas(
        modifier = modifier
            .semantics { contentDescription = "Draw on the dial" }
            .pointerInput(Unit) {
                val w = size.width.toFloat()
                val h = size.height.toFloat()
                val g = dialGeom(w, h)
                fun norm(pos: Offset): Offset {
                    val x = (pos.x.coerceIn(0f, w) - g.center.x) / g.rOut
                    val y = (pos.y.coerceIn(0f, h) - g.center.y) / g.rOut
                    return Offset(x, y)
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val p0 = norm(down.position)
                    start(p0.x, p0.y, hypot(p0.x, p0.y))
                    var last = p0
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            val p = norm(change.position)
                            if (!change.pressed) {
                                if (hypot(p.x - last.x, p.y - last.y) >= 0.008f) {
                                    move(p.x, p.y, hypot(p.x, p.y))
                                }
                                break
                            }
                            if (hypot(p.x - last.x, p.y - last.y) >= 0.012f) {
                                last = p
                                move(p.x, p.y, hypot(p.x, p.y))
                            }
                        }
                    } finally {
                        end()
                    }
                }
            },
    ) {
        val g = dialGeom(size.width, size.height)
        val center = g.center
        val rOut = g.rOut
        val px = 1.dp.toPx()

        // faint bloom behind the rings
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c3.copy(alpha = 0.10f), Color.Transparent),
                center = center,
                radius = rOut * 1.18f,
            ),
            radius = rOut * 1.18f,
            center = center,
        )

        // tick spokes every 12 degrees (offset so 90 and 270 are the majors)
        val minorColor = scheme.outline
        for (i in 0 until 30) {
            val deg = 6f + i * 12f
            val major = (deg % 90f) == 0f
            val a = deg * PI.toFloat() / 180f - PI.toFloat() / 2f
            val ux = cos(a)
            val uy = sin(a)
            val r0 = rOut * 1.10f
            val r1 = rOut * if (major) 1.17f else 1.15f
            drawLine(
                color = minorColor.copy(alpha = if (major) 0.95f else 0.6f),
                start = Offset(center.x + ux * r0, center.y + uy * r0),
                end = Offset(center.x + ux * r1, center.y + uy * r1),
                strokeWidth = (if (major) 1.8f else 1.2f) * px,
                cap = StrokeCap.Round,
            )
        }

        // strength rings: outer one dashed because outside it is still level 3
        drawCircle(
            color = c3.copy(alpha = 0.42f),
            radius = rOut * BLOOM_R3,
            center = center,
            style = Stroke(
                width = 1.3f * px,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f * px, 5f * px)),
            ),
        )
        drawCircle(
            color = c2.copy(alpha = 0.32f),
            radius = rOut * BLOOM_R2,
            center = center,
            style = Stroke(width = 1.3f * px),
        )
        drawCircle(
            color = c1.copy(alpha = 0.32f),
            radius = rOut * BLOOM_R1,
            center = center,
            style = Stroke(width = 1.3f * px),
        )

        val trailBrush = Brush.linearGradient(
            colors = listOf(c1, c2, c3),
            start = Offset(center.x - rOut, center.y + rOut),
            end = Offset(center.x + rOut, center.y - rOut),
        )
        val drawing = draft.isNotEmpty()

        // saved / selected trail
        if (pattern != null && !drawing) {
            val path = freehandPath(pattern.points, center, rOut)
            if (path != null) {
                drawPath(
                    path, brush = trailBrush,
                    style = Stroke(width = 14f * px, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    alpha = 0.22f,
                )
                drawPath(
                    path, brush = trailBrush,
                    style = Stroke(width = 3.6f * px, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }

        // live freehand stroke
        if (draft.size >= 2) {
            val path = freehandPath(draft, center, rOut)
            if (path != null) {
                if (draft.size >= 6) {
                    drawPath(
                        path, brush = trailBrush,
                        style = Stroke(width = 11f * px, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        alpha = 0.20f,
                    )
                }
                drawPath(
                    path, brush = trailBrush,
                    style = Stroke(width = 3.6f * px, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
            val lx = draft[draft.size - 2]
            val ly = draft[draft.size - 1]
            val fp = Offset(center.x + lx * rOut, center.y + ly * rOut)
            val dotLevel = activeLevel ?: bloomLevelFor(hypot(lx, ly))
            val dotColor = levels[(dotLevel - 1).coerceIn(0, 2)]
            drawCircle(
                dotColor.copy(alpha = 0.24f),
                radius = (rOut * 0.12f).coerceAtLeast(10f * px),
                center = fp,
            )
            drawCircle(
                dotColor.copy(alpha = 0.92f),
                radius = (rOut * 0.062f).coerceAtLeast(5f * px),
                center = fp,
            )
            drawCircle(
                scheme.onSurface,
                radius = (rOut * 0.026f).coerceAtLeast(2.2f * px),
                center = fp,
            )
        }

        // playhead on the saved trail
        if (pattern != null && showPlayhead && !drawing) {
            val t = head().coerceIn(0f, 1f)
            val pt = bloomPointAt(pattern.points, t)
            val hp = Offset(center.x + pt.x * rOut, center.y + pt.y * rOut)
            val hr = hypot(pt.x, pt.y)
            val dotColor = levels[((activeLevel ?: bloomLevelFor(hr)) - 1).coerceIn(0, 2)]
            drawLine(
                color = scheme.onSurface.copy(alpha = 0.22f),
                start = center,
                end = hp,
                strokeWidth = 1f * px,
            )
            drawCircle(
                dotColor.copy(alpha = 0.24f),
                radius = (rOut * 0.12f).coerceAtLeast(10f * px),
                center = hp,
            )
            drawCircle(
                dotColor.copy(alpha = 0.90f),
                radius = (rOut * 0.062f).coerceAtLeast(5f * px),
                center = hp,
            )
            drawCircle(
                scheme.onSurface,
                radius = (rOut * 0.026f).coerceAtLeast(2.2f * px),
                center = hp,
            )
        }

        // center hub
        drawCircle(scheme.onSurfaceVariant.copy(alpha = 0.7f), radius = 3f * px, center = center)

        // ring badges 1 / 2 / 3 along the upper-right diagonal
        val badgeFrac = 35f / 360f
        val badgeRadius = 9f * px
        val badgeRads = listOf(BLOOM_R1, BLOOM_R2, BLOOM_R3)
        val badgeColors = listOf(c1, c2, c3)
        for (i in 0 until 3) {
            val a = badgeFrac * (2.0 * PI).toFloat()
            val bc = Offset(
                center.x + sin(a) * badgeRads[i] * rOut,
                center.y - cos(a) * badgeRads[i] * rOut,
            )
            drawCircle(cardBg, radius = badgeRadius, center = bc)
            drawCircle(badgeColors[i], radius = badgeRadius, center = bc, style = Stroke(width = 1.1f * px))
            val lay = badges[i]
            drawText(
                lay,
                topLeft = Offset(bc.x - lay.size.width / 2f, bc.y - lay.size.height / 2f),
            )
        }
    }
}

/** Small dial glyph on a saved-pattern card: rings plus its trail. */
@Composable
internal fun BloomMiniDial(
    pattern: BloomPattern,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Canvas(modifier = modifier) {
        if (pattern.points.size < 4) return@Canvas
        var extent = 1.12f
        for (i in pattern.points.indices step 2) {
            val d = hypot(pattern.points[i], pattern.points[i + 1])
            if (d > extent) extent = d
        }
        val center = Offset(size.width / 2f, size.height / 2f)
        val scale = (size.minDimension / 2f) * 0.92f / extent
        val px = 1.dp.toPx()
        drawCircle(scheme.outline, radius = scale * BLOOM_R3, center = center, style = Stroke(width = 1f * px))
        drawCircle(scheme.outline, radius = scale * BLOOM_R2, center = center, style = Stroke(width = 1f * px))
        drawCircle(scheme.outline, radius = scale * BLOOM_R1, center = center, style = Stroke(width = 1f * px))
        val path = freehandPath(pattern.points, center, scale)
        if (path != null) {
            drawPath(
                path,
                color = accent,
                style = Stroke(width = 2f * px, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

/** Readout row: big numeral plus a tinted status pill. */
@Composable
internal fun BloomReadout(
    level: Int?,
    pill: String?,
    modifier: Modifier = Modifier,
    numeralSize: Int = 52,
) {
    val scheme = MaterialTheme.colorScheme
    val levels = bloomLevelColors()
    val color = level?.let { levels[(it - 1).coerceIn(0, 2)] } ?: scheme.muted.copy(alpha = 0.45f)
    Row(
        verticalAlignment = Alignment.Bottom,
        modifier = modifier,
    ) {
        Text(
            level?.toString() ?: "–",
            color = color,
            fontSize = numeralSize.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = numeralSize.sp,
        )
        if (pill != null) {
            Spacer(Modifier.width(10.dp))
            Text(
                pill,
                color = if (level != null) color else scheme.muted,
                fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
                modifier = Modifier
                    .padding(bottom = (numeralSize * 0.23f).dp.coerceAtMost(12.dp))
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        (if (level != null) color else scheme.muted).copy(alpha = 0.14f)
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

/** Thin wall of the dial card, matching the mockup's rounded ink panel. */
@Composable
internal fun BloomCardBox(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(26.dp))
            .background(scheme.surface)
            .border(1.dp, scheme.outlineVariant, RoundedCornerShape(26.dp)),
    ) {
        content()
    }
}

/** A saved-pattern tile: mini dial glyph above the name. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BloomSavedCard(
    name: String,
    accent: Color,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    glyph: @Composable (Modifier) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .width(112.dp)
            .height(66.dp)
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.10f) else scheme.surfaceContainer)
            .border(
                width = if (selected) 1.2.dp else 1.dp,
                color = if (selected) accent.copy(alpha = 0.75f) else scheme.outlineVariant,
                shape = shape,
            )
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(
                        onClick = onClick,
                        onLongClickLabel = "Delete pattern",
                        onLongClick = onLongClick,
                    )
                } else Modifier.clickable(onClick = onClick)
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        glyph(Modifier.fillMaxWidth().weight(1f))
        Text(
            name,
            color = if (selected) scheme.onSurface else scheme.onSurfaceVariant,
            fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
