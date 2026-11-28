package com.yash.jarvis.screen

import android.graphics.Bitmap
import android.os.Build
import android.util.Base64
import com.yash.jarvis.automation.JarvisAccessibilityService
import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream

sealed class ScreenCapture {
    data class Image(val jpegBase64: String, val source: String, val screenText: String) : ScreenCapture()
    data class TextOnly(val screenText: String) : ScreenCapture()
    data class Blocked(val reason: String) : ScreenCapture()
}

/**
 * Captures the screen ONLY when the user asks, using either:
 *  1. an active MediaProjection session the user started in Screen Assistant, or
 *  2. the JARVIS accessibility service screenshot API (Android 11+), which the user enabled.
 * Refuses when a password field is visible.
 */
class ScreenIntelligence {

    suspend fun capture(): ScreenCapture {
        val a11y = JarvisAccessibilityService.instance
        if (a11y?.hasPasswordFieldVisible() == true) {
            return ScreenCapture.Blocked("A password field is on screen, so I won't capture it.")
        }
        val text = a11y?.screenText().orEmpty()

        ScreenCaptureService.instance?.let { svc ->
            var frame: Bitmap? = null
            repeat(10) {
                if (frame == null) { frame = svc.latestFrame(); if (frame == null) delay(80) }
            }
            frame?.let { return ScreenCapture.Image(encode(it), "screen-share", text) }
        }

        if (a11y != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            a11y.screenshot()?.let { return ScreenCapture.Image(encode(it), "accessibility", text) }
        }

        if (text.isNotBlank()) return ScreenCapture.TextOnly(text)
        return ScreenCapture.Blocked(
            "I can't see the screen yet. Start screen sharing in Screen Assistant, or enable JARVIS Phone Control in Accessibility settings."
        )
    }

    private fun encode(src: Bitmap): String {
        val maxSide = 1280
        val scale = minOf(1f, maxSide.toFloat() / maxOf(src.width, src.height))
        val bmp = if (scale < 1f) Bitmap.createScaledBitmap(src, (src.width * scale).toInt(), (src.height * scale).toInt(), true) else src
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 70, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }
}
