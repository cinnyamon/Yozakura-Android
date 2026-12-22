package dev.toyai.yozakura.ui

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Yozakura palette - ink-plum night, blossom accent, lantern amber, moon violet, jade.
// This is the palette when Material You is off; dynamic color replaces the
// roles below (primary, surfaces, text, outlines) with wallpaper tones.
object Yozakura {
    val Ink = Color(0xFF16101C)
    val Panel = Color(0xFF221830)
    val Panel2 = Color(0xFF2A1E3A)
    val Line = Color(0xFF382A4A)
    val Paper = Color(0xFFF4EEE4)
    val Soft = Color(0xFFA393B4)
    val Dim = Color(0xFF6F5F82)
    val Blossom = Color(0xFFF584B0)
    val Lantern = Color(0xFFE9B44C)
    val Moon = Color(0xFF9D8CFF)
    val Jade = Color(0xFF6FD6A8)
    val Ember = Color(0xFFB3324F)
    val EmberHi = Color(0xFFD14C6B)
    val Blush = Color(0xFFF0A3B8)
    val Void = Color(0xFF0D0912)
    /// Deep moon-violet - the companion's message bubble.
    val Grape = Color(0xFF372A55)
}

internal val YozakuraColors = darkColorScheme(
    primary = Yozakura.Blossom,
    onPrimary = Color(0xFF2A0F1D),
    primaryContainer = Yozakura.Panel2,
    onPrimaryContainer = Yozakura.Paper,
    secondary = Yozakura.Moon,
    onSecondary = Color(0xFF1A1322),
    secondaryContainer = Yozakura.Grape,
    onSecondaryContainer = Yozakura.Paper,
    tertiary = Yozakura.Lantern,
    onTertiary = Color(0xFF2A1A05),
    tertiaryContainer = Yozakura.Panel2,
    onTertiaryContainer = Yozakura.Lantern,
    background = Yozakura.Void,
    onBackground = Yozakura.Paper,
    surface = Yozakura.Ink,
    onSurface = Yozakura.Paper,
    surfaceVariant = Yozakura.Panel,
    onSurfaceVariant = Yozakura.Soft,
    surfaceContainerLowest = Yozakura.Void,
    surfaceContainerLow = Yozakura.Ink,
    surfaceContainer = Yozakura.Panel,
    surfaceContainerHigh = Yozakura.Panel2,
    surfaceContainerHighest = Color(0xFF342644),
    outline = Yozakura.Line,
    outlineVariant = Yozakura.Line,
    error = Yozakura.EmberHi,
    onError = Color.White,
    errorContainer = Yozakura.Ember,
    onErrorContainer = Color.White,
    inverseSurface = Yozakura.Paper,
    inverseOnSurface = Yozakura.Ink,
    scrim = Color.Black,
)

/** Quiet tertiary text: matches the old Dim weight in either palette. */
val ColorScheme.muted: Color
    get() = onSurfaceVariant.copy(alpha = 0.64f)

// Serif = the character's voice; sans = the machinery around it.
// Colors are deliberately left unset so text follows the active scheme
// (and LocalContentColor inside surfaces, dialogs and buttons).
private val YozakuraType = Typography(
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontSize = 15.sp, lineHeight = 25.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 21.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium,
        fontSize = 20.sp, lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium,
        fontSize = 16.sp, lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium,
        fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
    ),
)

private val YozakuraShapes = Shapes(
    small = RoundedCornerShape(9.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
)

@Composable
fun YozakuraTheme(dynamicColors: Boolean = false, content: @Composable () -> Unit) {
    // Material You: on Android 12+ the scheme is derived from the phone's
    // wallpaper. The Yozakura palette stays as the fallback identity.
    val scheme = if (dynamicColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(LocalContext.current)
    } else {
        YozakuraColors
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = YozakuraType,
        shapes = YozakuraShapes,
        content = content,
    )
}
