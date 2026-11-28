package com.yash.jarvis.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yash.jarvis.core.JarvisState
import com.yash.jarvis.ui.theme.J
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

fun stateColor(state: JarvisState): Color = when (state) {
    JarvisState.IDLE -> J.Cyan
    JarvisState.LISTENING -> J.Green
    JarvisState.THINKING -> J.Violet
    JarvisState.SPEAKING -> J.Electric
}

/** The animated holographic reactor core. Reacts to state and live microphone level. */
@Composable
fun JarvisCore(state: JarvisState, level: Float, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "core")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(if (state == JarvisState.THINKING) 2200 else 9000, easing = LinearEasing)), label = "spin")
    val spinBack by t.animateFloat(360f, 0f, infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "spinBack")
    val breathe by t.animateFloat(0.92f, 1.06f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "breathe")
    val speakPulse by t.animateFloat(0f, 1f, infiniteRepeatable(tween(380), RepeatMode.Reverse), label = "speak")
    val color by animateColorAsState(stateColor(state), tween(500), label = "color")
    val lvl by animateFloatAsState(level, tween(90), label = "lvl")

    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = size.minDimension / 2 * 0.92f
        val energy = when (state) {
            JarvisState.LISTENING -> 0.15f + lvl * 0.85f
            JarvisState.SPEAKING -> 0.3f + speakPulse * 0.5f
            JarvisState.THINKING -> 0.35f
            JarvisState.IDLE -> 0.1f
        }

        // Outer glow
        drawCircle(
            Brush.radialGradient(listOf(color.copy(alpha = 0.28f + energy * 0.25f), Color.Transparent), c, r * 1.05f),
            r * 1.05f, c
        )
        // Tick ring
        rotate(spinBack, c) {
            for (i in 0 until 72) {
                val a = (i / 72f) * 2 * PI
                val long = i % 6 == 0
                val r1 = r * (if (long) 0.86f else 0.9f)
                val r2 = r * 0.95f
                drawLine(
                    color.copy(alpha = if (long) 0.9f else 0.35f),
                    Offset(c.x + cos(a).toFloat() * r1, c.y + sin(a).toFloat() * r1),
                    Offset(c.x + cos(a).toFloat() * r2, c.y + sin(a).toFloat() * r2),
                    strokeWidth = if (long) 3f else 1.5f
                )
            }
        }
        // Segmented arcs
        rotate(spin, c) {
            val rr = r * 0.78f
            for (k in 0 until 3) {
                drawArc(
                    color.copy(alpha = 0.85f), startAngle = k * 120f, sweepAngle = 70f, useCenter = false,
                    topLeft = Offset(c.x - rr, c.y - rr), size = Size(rr * 2, rr * 2),
                    style = Stroke(width = 6f, cap = StrokeCap.Round)
                )
            }
        }
        rotate(-spin * 1.4f, c) {
            val rr = r * 0.66f
            for (k in 0 until 4) {
                drawArc(
                    J.Blue.copy(alpha = 0.8f), startAngle = k * 90f + 20f, sweepAngle = 40f, useCenter = false,
                    topLeft = Offset(c.x - rr, c.y - rr), size = Size(rr * 2, rr * 2),
                    style = Stroke(width = 3f, cap = StrokeCap.Round)
                )
            }
        }
        // Audio-reactive spikes
        val spikes = 48
        val base = r * 0.5f
        for (i in 0 until spikes) {
            val a = (i / spikes.toFloat()) * 2 * PI + Math.toRadians(spin.toDouble() / 3)
            val wobble = (sin(i * 1.7 + spin / 18.0) * 0.5 + 0.5).toFloat()
            val len = r * (0.04f + energy * 0.16f * (0.4f + wobble))
            drawLine(
                color.copy(alpha = 0.75f),
                Offset(c.x + cos(a).toFloat() * base, c.y + sin(a).toFloat() * base),
                Offset(c.x + cos(a).toFloat() * (base + len), c.y + sin(a).toFloat() * (base + len)),
                strokeWidth = 2.5f, cap = StrokeCap.Round
            )
        }
        // Inner rings + reactor
        drawCircle(color.copy(alpha = 0.6f), r * 0.48f, c, style = Stroke(2f))
        drawCircle(color.copy(alpha = 0.25f), r * 0.42f, c, style = Stroke(10f))
        val coreR = r * 0.3f * breathe * (1f + energy * 0.25f)
        drawCircle(
            Brush.radialGradient(listOf(Color.White, color, color.copy(alpha = 0.2f), Color.Transparent), c, coreR),
            coreR, c
        )
        drawCircle(Color.White.copy(alpha = 0.85f), coreR * 0.28f, c)
    }
}

/** Scrolling bar waveform fed by the live microphone level (or a synthetic wave while speaking). */
@Composable
fun Waveform(state: JarvisState, level: Float, modifier: Modifier = Modifier, height: Dp = 56.dp) {
    val bars = remember { mutableStateListOf<Float>().apply { repeat(48) { add(0.05f) } } }
    val t = rememberInfiniteTransition(label = "wave")
    val phase by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(900, easing = LinearEasing)), label = "phase")
    val color = stateColor(state)

    LaunchedEffect(level, phase, state) {
        val v = when (state) {
            JarvisState.LISTENING -> 0.08f + level * 0.92f
            JarvisState.SPEAKING -> (0.35f + 0.45f * ((sin(phase * 3.0) * 0.5 + 0.5).toFloat()))
            JarvisState.THINKING -> 0.18f + 0.1f * ((sin(phase.toDouble()) * 0.5 + 0.5).toFloat())
            JarvisState.IDLE -> 0.05f
        }
        bars.removeAt(0); bars.add(v)
    }

    Box(modifier.fillMaxWidth().height(height)) {
        Canvas(Modifier.fillMaxWidth().height(height)) {
            val w = size.width / bars.size
            val mid = size.height / 2
            bars.forEachIndexed { i, v ->
                val h = (v * size.height * 0.9f).coerceAtLeast(2f)
                drawLine(
                    color.copy(alpha = 0.35f + v * 0.65f),
                    Offset(i * w + w / 2, mid - h / 2),
                    Offset(i * w + w / 2, mid + h / 2),
                    strokeWidth = w * 0.55f, cap = StrokeCap.Round
                )
            }
        }
    }
}
