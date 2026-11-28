package com.yash.jarvis.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object J {
    val Bg = Color(0xFF02060D)
    val Panel = Color(0xFF07131F)
    val PanelHi = Color(0xFF0B1C2C)
    val Cyan = Color(0xFF00E5FF)
    val Blue = Color(0xFF2979FF)
    val Electric = Color(0xFF00B0FF)
    val Violet = Color(0xFF7C4DFF)
    val Amber = Color(0xFFFFC400)
    val Red = Color(0xFFFF1744)
    val Green = Color(0xFF00E676)
    val Text = Color(0xFFE3F6FF)
    val Muted = Color(0xFF7FA3B8)
    val Line = Color(0x3300E5FF)
}

private val scheme = darkColorScheme(
    primary = J.Cyan,
    onPrimary = Color.Black,
    secondary = J.Blue,
    tertiary = J.Violet,
    background = J.Bg,
    surface = J.Panel,
    surfaceVariant = J.PanelHi,
    onBackground = J.Text,
    onSurface = J.Text,
    onSurfaceVariant = J.Muted,
    error = J.Red,
    outline = J.Line,
)

private val mono = FontFamily.Monospace

private val typography = Typography(
    headlineLarge = TextStyle(fontFamily = mono, fontWeight = FontWeight.Bold, fontSize = 28.sp, letterSpacing = 6.sp),
    headlineSmall = TextStyle(fontFamily = mono, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, letterSpacing = 3.sp),
    titleMedium = TextStyle(fontFamily = mono, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, letterSpacing = 1.5.sp),
    labelSmall = TextStyle(fontFamily = mono, fontSize = 11.sp, letterSpacing = 2.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
)

@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
