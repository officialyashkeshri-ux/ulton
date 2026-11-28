package com.jarvis.ai.screen

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import com.jarvis.ai.accessibility.JarvisAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Captures the screen only when the user asked a question about it, hides password fields,
 * and hands a compressed JPEG to the vision model. Nothing is saved to storage.
 */
class ScreenIntelligence(private val context: Context) {

    sealed interface Capture {
        data class Ok(val jpeg: ByteArray, val method: String, val redactedFields: Int) : Capture
        data class Failed(val reason: String, val needsSetup: Boolean = false) : Capture
    }

    fun availableMethod(): String = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && JarvisAccessibilityService.isConnected -> "Accessibility screenshot"
        ScreenCaptureManager.active.value -> "Screen capture session"
        else -> "Screen capture (asks permission)"
    }

    suspend fun capture(allowConsentDialog: Boolean = true): Capture {
        val a11y = JarvisAccessibilityService.instance
        var bitmap: Bitmap? = null
        var method = ""
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && a11y != null) {
            bitmap = runCatching { a11y.screenshot() }.getOrNull()
            method = "accessibility"
        }
        if (bitmap == null) {
            if (!ScreenCaptureManager.active.value) {
                if (!allowConsentDialog) return Capture.Failed("Screen capture is not running.", needsSetup = true)
                val ok = ScreenCaptureManager.ensureSession(context)
                if (!ok) return Capture.Failed("Screen capture permission was not given, so I can't see the screen.", needsSetup = true)
                delay(700) // let the consent dialog disappear and a fresh frame arrive
            }
            for (attempt in 0 until 5) {
                bitmap = ScreenCaptureManager.capture()
                if (bitmap != null) break
                delay(200)
            }
            method = "media projection"
        }
        val bmp = bitmap ?: return Capture.Failed("I couldn't get a picture of the screen. The app on screen may block screenshots.")
        if (isAllBlack(bmp)) {
            return Capture.Failed("The app on screen blocks screenshots for privacy (it is marked secure), so I can't see it.")
        }
        val boxes = a11y?.passwordFieldBounds().orEmpty()
        val jpeg = withContext(Dispatchers.Default) { encode(redact(bmp, boxes)) }
        return Capture.Ok(jpeg, method, boxes.size)
    }

    private fun redact(src: Bitmap, boxes: List<Rect>): Bitmap {
        if (boxes.isEmpty()) return src
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val dm = context.resources.displayMetrics
        val sx = out.width.toFloat() / dm.widthPixels
        val sy = out.height.toFloat() / dm.heightPixels
        val paint = Paint().apply { color = Color.BLACK }
        val canvas = Canvas(out)
        boxes.forEach { r -> canvas.drawRect(r.left * sx, r.top * sy, r.right * sx, r.bottom * sy, paint) }
        return out
    }

    private fun encode(bmp: Bitmap): ByteArray {
        val maxSide = 1280f
        val scale = minOf(1f, maxSide / maxOf(bmp.width, bmp.height))
        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        return ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 80, out)
            out.toByteArray()
        }
    }

    private fun isAllBlack(bmp: Bitmap): Boolean {
        val stepX = maxOf(1, bmp.width / 12); val stepY = maxOf(1, bmp.height / 12)
        for (x in 0 until bmp.width step stepX) for (y in 0 until bmp.height step stepY) {
            val p = bmp.getPixel(x, y)
            if (Color.red(p) > 12 || Color.green(p) > 12 || Color.blue(p) > 12) return false
        }
        return true
    }
}
