package com.jarvis.ai.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.jarvis.ai.engine.Phase
import com.jarvis.ai.ui.theme.Hud
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The animated holographic JARVIS core. Each assistant phase has its own motion:
 * standby breathes, listening sends ripples driven by the microphone level, thinking spins
 * orbiting particles, speaking pulses radial bars with the voice.
 */
@Composable
fun JarvisCore(phase: Phase, level: Float, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "core")
    val slow by t.animateFloat(0f, 360f, infiniteRepeatable(tween(24_000, easing = LinearEasing)), label = "slow")
    val mid by t.animateFloat(360f, 0f, infiniteRepeatable(tween(11_000, easing = LinearEasing)), label = "mid")
    val fast by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1_400, easing = LinearEasing)), label = "fast")
    val breathe by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2_200), RepeatMode.Reverse), label = "breathe")
    val ripple by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1_800, easing = LinearEasing)), label = "ripple")

    val lvl by animateFloatAsState(level.coerceIn(0f, 1f), tween(90), label = "level")
    val accent by animateColorAsState(
        when (phase) {
            Phase.THINKING -> Hud.Violet
            Phase.SPEAKING -> Hud.CyanSoft
            Phase.LISTENING -> Hud.Cyan
            Phase.STANDBY -> Hud.Blue
            Phase.IDLE -> Hud.Cyan.copy(alpha = 0.85f)
        }, tween(500), label = "accent",
    )
    val label = when (phase) {
        Phase.IDLE -> "JARVIS core, idle. Tap to talk."
        Phase.STANDBY -> "JARVIS core, waiting for Hey Jarvis."
        Phase.LISTENING -> "JARVIS core, listening."
        Phase.THINKING -> "JARVIS core, thinking."
        Phase.SPEAKING -> "JARVIS core, speaking. Tap to interrupt."
    }

    Canvas(modifier.semantics { contentDescription = label }) {
        val c = center
        val r = min(size.width, size.height) / 2f

        // Ambient glow
        val glow = 0.55f + 0.2f * breathe + 0.25f * lvl
        drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.28f * glow), Color.Transparent), c, r), r, c)

        // Listening ripples
        if (phase == Phase.LISTENING) {
            for (i in 0 until 3) {
                val p = (ripple + i / 3f) % 1f
                drawCircle(accent.copy(alpha = (1f - p) * (0.35f + 0.4f * lvl)), r * (0.42f + 0.55f * p), c, style = Stroke(2f))
            }
        }

        // Outer tick ring
        rotate(slow, c) {
            drawCircle(Hud.Blue.copy(alpha = 0.55f), r * 0.93f, c,
                style = Stroke(r * 0.012f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(r * 0.012f, r * 0.03f))))
            arcs(c, r * 0.86f, accent.copy(alpha = 0.75f), r * 0.018f, listOf(10f to 70f, 130f to 40f, 200f to 95f, 315f to 25f))
        }
        // Middle counter-rotating ring
        rotate(mid, c) {
            arcs(c, r * 0.74f, Hud.Cyan.copy(alpha = 0.5f), r * 0.03f, listOf(0f to 110f, 180f to 110f))
            drawCircle(Hud.Cyan.copy(alpha = 0.18f), r * 0.66f, c, style = Stroke(1.5f))
        }

        // Thinking: orbiting particles
        if (phase == Phase.THINKING) {
            for (i in 0 until 8) {
                val a = Math.toRadians((fast + i * 45f).toDouble())
                val orbit = r * (0.58f + 0.04f * sin(i.toFloat()))
                val pos = Offset(c.x + cos(a).toFloat() * orbit, c.y + sin(a).toFloat() * orbit)
                drawCircle(accent.copy(alpha = 0.35f + 0.08f * i), r * (0.018f + 0.004f * i), pos)
            }
        }

        // Speaking: radial voice bars
        if (phase == Phase.SPEAKING) {
            val bars = 56
            for (i in 0 until bars) {
                val ang = (i * 360f / bars) + slow
                val wave = 0.5f + 0.5f * sin((i * 0.7f + fast / 18f).toDouble()).toFloat()
                val len = r * (0.05f + 0.16f * lvl * wave + 0.02f * breathe)
                val rad = Math.toRadians(ang.toDouble())
                val inner = r * 0.47f
                val start = Offset(c.x + cos(rad).toFloat() * inner, c.y + sin(rad).toFloat() * inner)
                val end = Offset(c.x + cos(rad).toFloat() * (inner + len), c.y + sin(rad).toFloat() * (inner + len))
                drawLine(accent.copy(alpha = 0.8f), start, end, r * 0.016f, StrokeCap.Round)
            }
        }

        // Inner ring + core
        rotate(-slow * 2, c) { arcs(c, r * 0.44f, accent, r * 0.035f, listOf(20f to 140f, 200f to 140f)) }
        val coreR = r * (0.28f + 0.03f * breathe + 0.07f * lvl)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.95f), accent, accent.copy(alpha = 0.15f), Color.Transparent), c, coreR * 1.25f), coreR * 1.25f, c)
        drawCircle(Hud.BgDeep.copy(alpha = 0.35f), coreR * 0.55f, c, style = Stroke(r * 0.01f))
        // HUD crosshair ticks
        for (k in 0 until 4) {
            val a = Math.toRadians((k * 90.0) + 45.0)
            val p1 = Offset(c.x + cos(a).toFloat() * r * 0.97f, c.y + sin(a).toFloat() * r * 0.97f)
            val p2 = Offset(c.x + cos(a).toFloat() * r * 1.0f, c.y + sin(a).toFloat() * r * 1.0f)
            drawLine(Hud.Cyan.copy(alpha = 0.6f), p1, p2, 3f)
        }
    }
}

private fun DrawScope.arcs(c: Offset, radius: Float, color: Color, width: Float, segments: List<Pair<Float, Float>>) {
    val topLeft = Offset(c.x - radius, c.y - radius)
    val sz = Size(radius * 2, radius * 2)
    segments.forEach { (start, sweep) -> drawArc(color, start, sweep, false, topLeft, sz, style = Stroke(width, cap = StrokeCap.Round)) }
}

/** Live audio waveform: microphone level while listening, voice pulses while speaking. */
@Composable
fun Waveform(phase: Phase, level: Float, modifier: Modifier = Modifier, bars: Int = 42) {
    val history = remember { mutableStateListOf<Float>().apply { repeat(bars) { add(0f) } } }
    LaunchedEffect(phase) {
        var tick = 0
        while (true) {
            tick++
            val base = when (phase) {
                Phase.LISTENING -> level
                Phase.SPEAKING -> level * (0.55f + 0.45f * sin(tick * 0.9).toFloat().let { it * it })
                Phase.THINKING -> 0.12f + 0.08f * sin(tick * 0.35).toFloat()
                else -> 0.04f + 0.02f * sin(tick * 0.2).toFloat()
            }
            history.removeAt(0)
            history.add(base.coerceIn(0.02f, 1f))
            delay(55)
        }
    }
    val currentLevel by animateFloatAsState(level, label = "wl")
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width / bars
            val mid = size.height / 2
            history.forEachIndexed { i, v ->
                val boost = if (phase == Phase.LISTENING) currentLevel * 0.15f else 0f
                val h = (v + boost).coerceAtMost(1f) * size.height * 0.48f
                val fade = 0.35f + 0.65f * (i.toFloat() / bars)
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(Hud.Cyan.copy(alpha = fade), Hud.Blue.copy(alpha = fade * 0.7f)), mid - h, mid + h),
                    topLeft = Offset(i * w + w * 0.25f, mid - h),
                    size = Size(w * 0.5f, h * 2),
                    cornerRadius = CornerRadius(w * 0.25f),
                )
            }
        }
    }
}

@Suppress("unused") private const val TAU = (2 * PI).toFloat()
