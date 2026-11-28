package com.jarvis.ai.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.RequiresApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * JARVIS's hands on the screen. It only acts when the user asks for something; it does not
 * record or store screen content, and password fields are always skipped.
 */
class JarvisAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: JarvisAccessibilityService? = null
            private set
        val isConnected: Boolean get() = instance != null
    }

    @Volatile var foregroundPackage: String? = null
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            event.packageName?.toString()?.let { pkg ->
                if (pkg != "com.android.systemui") foregroundPackage = pkg
            }
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    // ------------------------------------------------------------ global actions
    fun global(action: String): Boolean {
        val id = when (action) {
            "home" -> GLOBAL_ACTION_HOME
            "back" -> GLOBAL_ACTION_BACK
            "recents" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
            "power_dialog" -> GLOBAL_ACTION_POWER_DIALOG
            "lock_screen" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) GLOBAL_ACTION_LOCK_SCREEN else return false
            "screenshot" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) GLOBAL_ACTION_TAKE_SCREENSHOT else return false
            else -> return false
        }
        return performGlobalAction(id)
    }

    // ------------------------------------------------------------ reading
    data class ScreenText(val packageName: String?, val text: String, val skippedPasswordFields: Int)

    fun readScreen(maxChars: Int = 4000): ScreenText {
        val root = rootInActiveWindow ?: return ScreenText(null, "", 0)
        val sb = StringBuilder()
        var skipped = 0
        walk(root) { node ->
            if (node.isPassword) { skipped++; return@walk }
            if (!node.isVisibleToUser) return@walk
            val t = node.text?.toString()?.trim().orEmpty()
            val d = node.contentDescription?.toString()?.trim().orEmpty()
            val piece = when {
                t.isNotEmpty() -> t
                d.isNotEmpty() && (node.isClickable || node.className?.contains("Image") == true) -> d
                else -> ""
            }
            if (piece.isNotEmpty() && sb.length < maxChars && !sb.endsWith(piece)) sb.append(piece).append('\n')
        }
        return ScreenText(root.packageName?.toString(), sb.toString().trim().take(maxChars), skipped)
    }

    /** Screen rectangles of password fields, so screenshots can be blacked out before analysis. */
    fun passwordFieldBounds(): List<Rect> {
        val out = mutableListOf<Rect>()
        val root = rootInActiveWindow ?: return out
        walk(root) { if (it.isPassword) out += Rect().also { r -> it.getBoundsInScreen(r) } }
        return out
    }

    private fun walk(node: AccessibilityNodeInfo, depth: Int = 0, visit: (AccessibilityNodeInfo) -> Unit) {
        if (depth > 40) return
        visit(node)
        for (i in 0 until node.childCount) node.getChild(i)?.let { walk(it, depth + 1, visit) }
    }

    // ------------------------------------------------------------ acting
    /** Taps the element whose text or label best matches [target]. Returns the label tapped. */
    suspend fun clickByText(target: String): String? {
        val root = rootInActiveWindow ?: return null
        val wanted = target.trim().lowercase()
        val candidates = mutableListOf<Pair<AccessibilityNodeInfo, Int>>()
        walk(root) { node ->
            if (!node.isVisibleToUser || node.isPassword) return@walk
            val label = (node.text ?: node.contentDescription)?.toString()?.trim()?.lowercase() ?: return@walk
            if (label.isEmpty()) return@walk
            val score = when {
                label == wanted -> 3
                label.startsWith(wanted) -> 2
                label.contains(wanted) -> 1
                else -> 0
            }
            if (score > 0) candidates += node to score
        }
        val best = candidates.maxByOrNull { it.second }?.first ?: return null
        val label = (best.text ?: best.contentDescription).toString()
        var clickable: AccessibilityNodeInfo? = best
        while (clickable != null && !clickable.isClickable) clickable = clickable.parent
        if (clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return label
        val r = Rect().also { best.getBoundsInScreen(it) }
        return if (tap(r.exactCenterX(), r.exactCenterY())) label else null
    }

    suspend fun tap(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 60)).build()
        return dispatch(gesture)
    }

    suspend fun scroll(direction: String): Boolean {
        val root = rootInActiveWindow
        var best: AccessibilityNodeInfo? = null
        var bestArea = 0
        if (root != null) walk(root) { n ->
            if (n.isScrollable && n.isVisibleToUser) {
                val r = Rect().also { n.getBoundsInScreen(it) }
                val area = r.width() * r.height()
                if (area > bestArea) { best = n; bestArea = area }
            }
        }
        val action = if (direction == "down" || direction == "right") AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        if (best?.performAction(action) == true) return true
        // Fallback: a swipe gesture across the middle of the screen.
        val dm = resources.displayMetrics
        val cx = dm.widthPixels / 2f; val cy = dm.heightPixels / 2f
        val dy = dm.heightPixels * 0.3f; val dx = dm.widthPixels * 0.3f
        val path = Path().apply {
            when (direction) {
                "down" -> { moveTo(cx, cy + dy); lineTo(cx, cy - dy) }
                "up" -> { moveTo(cx, cy - dy); lineTo(cx, cy + dy) }
                "left" -> { moveTo(cx - dx, cy); lineTo(cx + dx, cy) }
                else -> { moveTo(cx + dx, cy); lineTo(cx - dx, cy) }
            }
        }
        return dispatch(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 300)).build())
    }

    fun typeIntoFocused(text: String): Boolean {
        val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (focused.isPassword) return false
        val existing = focused.text?.toString().orEmpty().takeUnless { focused.isShowingHintText }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, if (existing.isNullOrEmpty()) text else "$existing $text")
        }
        return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private suspend fun dispatch(gesture: GestureDescription): Boolean = suspendCancellableCoroutine { cont ->
        val ok = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { if (cont.isActive) cont.resume(true) }
            override fun onCancelled(gestureDescription: GestureDescription?) { if (cont.isActive) cont.resume(false) }
        }, null)
        if (!ok && cont.isActive) cont.resume(false)
    }

    /**
     * After the user confirmed a WhatsApp message, waits for WhatsApp's chat screen and presses
     * its Send button. Returns true only when the send button was found and pressed.
     */
    suspend fun pressWhatsAppSend(timeoutMs: Long = 8000): Boolean = withTimeoutOrNull(timeoutMs) {
        while (true) {
            val root = rootInActiveWindow
            if (root != null && root.packageName?.toString()?.startsWith("com.whatsapp") == true) {
                val byId = root.findAccessibilityNodeInfosByViewId("${root.packageName}:id/send").firstOrNull()
                val node = byId ?: findByDescription(root, setOf("send", "भेजें"))
                if (node != null && node.isEnabled) {
                    var c: AccessibilityNodeInfo? = node
                    while (c != null && !c.isClickable) c = c.parent
                    if (c?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return@withTimeoutOrNull true
                }
            }
            delay(400)
        }
        @Suppress("UNREACHABLE_CODE") false
    } ?: false

    private fun findByDescription(root: AccessibilityNodeInfo, labels: Set<String>): AccessibilityNodeInfo? {
        var found: AccessibilityNodeInfo? = null
        walk(root) { n ->
            if (found == null && n.contentDescription?.toString()?.trim()?.lowercase() in labels) found = n
        }
        return found
    }

    // ------------------------------------------------------------ screenshots (Android 11+)
    @RequiresApi(Build.VERSION_CODES.R)
    suspend fun screenshot(): Bitmap? = suspendCancellableCoroutine { cont ->
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                val hw = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                val copy = hw?.copy(Bitmap.Config.ARGB_8888, false)
                result.hardwareBuffer.close()
                if (cont.isActive) cont.resume(copy)
            }
            override fun onFailure(errorCode: Int) { if (cont.isActive) cont.resume(null) }
        })
    }
}
