package dev.toyai.yozakura.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Keyboard visibility as delivered by the activity's inset listener. */
internal object ImeState {
    val open = mutableStateOf(false)
}

/** Screen-level title used by the four tabs: serif, paper, same rhythm. */
@Composable
internal fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        color = MaterialTheme.colorScheme.onSurface,
        fontSize = 26.sp, lineHeight = 34.sp,
        fontFamily = FontFamily.Serif,
    )
}

/** Quiet tracked label above a section or list. */
@Composable
internal fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.muted,
) {
    Text(
        text,
        color = color,
        fontSize = 11.sp, lineHeight = 15.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 2.sp,
        modifier = modifier,
    )
}

/** Small status pill: a dot (or icon) and a word on a tinted capsule. */
@Composable
internal fun StatusChip(
    label: String,
    color: Color,
    icon: ImageVector? = null,
    showDot: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(6.dp))
        } else if (showDot) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label, color = color,
            fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Filled action: the wallpaper's primary accent. */
@Composable
internal fun primaryButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = MaterialTheme.colorScheme.primary,
    contentColor = MaterialTheme.colorScheme.onPrimary,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
)

/** Quiet action: a raised surface instead of an accent fill. */
@Composable
internal fun secondaryButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor = MaterialTheme.colorScheme.onSurface,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f),
    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
)

/** Text field colours for fields placed on the theme surface. */
@Composable
internal fun surfaceFieldColors(): TextFieldColors = TextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    focusedIndicatorColor = MaterialTheme.colorScheme.primary,
    unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant,
    disabledIndicatorColor = MaterialTheme.colorScheme.outlineVariant,
    cursorColor = MaterialTheme.colorScheme.primary,
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
    disabledTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
    focusedLabelColor = MaterialTheme.colorScheme.primary,
    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    disabledLabelColor = MaterialTheme.colorScheme.muted,
    focusedPlaceholderColor = MaterialTheme.colorScheme.muted,
    unfocusedPlaceholderColor = MaterialTheme.colorScheme.muted,
)

@Composable
internal fun yozakuraSwitchColors(): SwitchColors = SwitchDefaults.colors(
    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
    checkedTrackColor = MaterialTheme.colorScheme.primary,
    uncheckedThumbColor = MaterialTheme.colorScheme.outline,
    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    uncheckedBorderColor = MaterialTheme.colorScheme.outlineVariant,
)

/**
 * A slim custom slider: thin rounded track, soft progress fill, round thumb.
 * Drag or tap anywhere to set the value; `onDone` fires on release.
 */
@Composable
internal fun MiniSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val center = MaterialTheme.colorScheme.surface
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
        Canvas(Modifier.fillMaxWidth().height(30.dp)) {
            val cy = size.height / 2
            val h = 6.dp.toPx()
            val r = CornerRadius(h / 2, h / 2)
            drawRoundRect(
                color = track,
                topLeft = Offset(0f, cy - h / 2),
                size = Size(size.width, h),
                cornerRadius = r,
            )
            val tw = size.width * frac
            drawRoundRect(
                color = accent.copy(alpha = 0.55f),
                topLeft = Offset(0f, cy - h / 2),
                size = Size(tw, h),
                cornerRadius = r,
            )
            val tr = 8.dp.toPx()
            val tx = tw.coerceIn(tr, size.width - tr)
            drawCircle(color = accent, radius = tr, center = Offset(tx, cy))
            drawCircle(color = center, radius = tr * 0.38f, center = Offset(tx, cy))
        }
    }
}

internal fun fmtSpeed(s: Float): String =
    if (s == s.toLong().toFloat()) "${s.toLong()}" else "${"%.2f".format(s).trimEnd('0').trimEnd('.')}"
