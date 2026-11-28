package com.jarvis.ai.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object Hud {
    val Bg = Color(0xFF02060C)
    val BgDeep = Color(0xFF010307)
    val Panel = Color(0xFF07121E)
    val PanelHi = Color(0xFF0B1B2B)
    val Cyan = Color(0xFF00E5FF)
    val CyanSoft = Color(0xFF7BF3FF)
    val Blue = Color(0xFF2979FF)
    val Violet = Color(0xFF7C4DFF)
    val Text = Color(0xFFD8F6FF)
    val TextDim = Color(0xFF7D9AAD)
    val Line = Color(0x3300E5FF)
    val Success = Color(0xFF00E676)
    val Warn = Color(0xFFFFB300)
    val Danger = Color(0xFFFF3D5A)
}

val Mono = FontFamily.Monospace

private val colors = darkColorScheme(
    primary = Hud.Cyan,
    onPrimary = Hud.BgDeep,
    secondary = Hud.Blue,
    onSecondary = Color.White,
    tertiary = Hud.Violet,
    background = Hud.Bg,
    onBackground = Hud.Text,
    surface = Hud.Panel,
    onSurface = Hud.Text,
    surfaceVariant = Hud.PanelHi,
    onSurfaceVariant = Hud.TextDim,
    surfaceContainer = Hud.Panel,
    surfaceContainerHigh = Hud.PanelHi,
    surfaceContainerHighest = Hud.PanelHi,
    outline = Hud.Line,
    error = Hud.Danger,
)

private val type = Typography(
    headlineMedium = TextStyle(fontWeight = FontWeight.Light, fontSize = 26.sp, letterSpacing = 6.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 20.sp, letterSpacing = 1.5.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 16.sp, letterSpacing = 0.5.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelSmall = TextStyle(fontFamily = Mono, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontFamily = Mono, fontSize = 12.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = type) {
        // Text drawn directly on HUD panels (outside a Surface) must default to the light HUD colour.
        CompositionLocalProvider(LocalContentColor provides Hud.Text, content = content)
    }
}
