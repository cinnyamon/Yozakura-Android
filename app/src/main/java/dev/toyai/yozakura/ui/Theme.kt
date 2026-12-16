package dev.toyai.yozakura.ui

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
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

private val YozakuraColors = darkColorScheme(
    primary = Yozakura.Blossom,
    onPrimary = Color(0xFF2A0F1D),
    secondary = Yozakura.Moon,
    onSecondary = Color(0xFF1A1322),
    tertiary = Yozakura.Lantern,
    background = Yozakura.Void,
    onBackground = Yozakura.Paper,
    surface = Yozakura.Ink,
    onSurface = Yozakura.Paper,
    surfaceVariant = Yozakura.Panel,
    onSurfaceVariant = Yozakura.Soft,
    outline = Yozakura.Line,
    error = Yozakura.EmberHi,
    onError = Color.White,
)

// Serif = the character's voice; sans = the machinery around it.
private val YozakuraType = Typography(
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontSize = 15.sp,
        lineHeight = 25.sp, color = Yozakura.Paper,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontSize = 14.sp,
        lineHeight = 21.sp, color = Yozakura.Soft,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium,
        fontSize = 20.sp, lineHeight = 26.sp, color = Yozakura.Paper,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium,
        fontSize = 16.sp, lineHeight = 22.sp, color = Yozakura.Paper,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp, color = Yozakura.Paper,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp, color = Yozakura.Soft,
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