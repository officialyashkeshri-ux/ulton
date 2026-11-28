package com.yash.jarvis.automation

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.RequiresApi
import com.yash.jarvis.router.ActionResult
import com.yash.jarvis.router.NavAction
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.coroutines.resume

/**
 * User-enabled accessibility service. It only acts when JARVIS receives an explicit command:
 * it ignores incoming events and never records anything in the background.
 */
class JarvisAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
        _connected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally empty: JARVIS does not watch what you do.
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        _connected.value = false
        super.onDestroy()
    }

    fun navigate(action: NavAction): ActionResult {
        val (code, label) = when (action) {
            NavAction.HOME -> GLOBAL_ACTION_HOME to "Going home."
            NavAction.BACK -> GLOBAL_ACTION_BACK to "Going back."
            NavAction.RECENTS -> GLOBAL_ACTION_RECENTS to "Showing recent apps."
            NavAction.NOTIFICATIONS -> GLOBAL_ACTION_NOTIFICATIONS to "Opening the notification panel."
            NavAction.QUICK_SETTINGS -> GLOBAL_ACTION_QUICK_SETTINGS to "Opening quick settings."
        }
        return if (performGlobalAction(code)) ActionResult(true, label)
        else ActionResult(false, "Android refused that navigation action.")
    }

    fun clickByText(target: String): ActionResult {
        val root = rootInActiveWindow ?: return ActionResult(false, "I can't read the current screen.")
        val q = target.lowercase().trim()
        val candidates = mutableListOf<AccessibilityNodeInfo>()
        walk(root) { n ->
            val label = (n.text?.toString() ?: n.contentDescription?.toString() ?: "").lowercase()
            if (label.isNotEmpty() && (label == q || label.contains(q)) && n.isVisibleToUser && !n.isPassword) candidates += n
        }
        val best = candidates.minByOrNull {
            val l = (it.text ?: it.contentDescription).toString().length
            if ((it.text ?: it.contentDescription).toString().lowercase() == q) -1 else l
        } ?: return ActionResult(false, "I couldn't find \"$target\" on the screen.")
        var node: AccessibilityNodeInfo? = best
        while (node != null && !node.isClickable) node = node.parent
        val ok = node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
        return if (ok) ActionResult(true, "Tapped $target.") else ActionResult(false, "I found \"$target\" but it isn't tappable.")
    }

    fun scroll(forward: Boolean): ActionResult {
        val root = rootInActiveWindow ?: return ActionResult(false, "I can't read the current screen.")
        var scrollable: AccessibilityNodeInfo? = null
        var bestArea = 0
        walk(root) { n ->
            if (n.isScrollable && n.isVisibleToUser) {
                val r = Rect(); n.getBoundsInScreen(r)
                val area = r.width() * r.height()
                if (area > bestArea) { bestArea = area; scrollable = n }
            }
        }
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        val ok = scrollable?.performAction(action) ?: false
        return if (ok) ActionResult(true, if (forward) "Scrolled down." else "Scrolled up.")
        else ActionResult(false, "Nothing on this screen can scroll that way.")
    }

    /** Visible text on screen, excluding password fields. */
    fun screenText(maxChars: Int = 4000): String {
        val root = rootInActiveWindow ?: return ""
        val sb = StringBuilder()
        sb.append("App: ").append(root.packageName ?: "unknown").append('\n')
        walk(root) { n ->
            if (!n.isVisibleToUser || n.isPassword) return@walk
            val t = n.text?.toString()?.trim().orEmpty()
            val d = n.contentDescription?.toString()?.trim().orEmpty()
            val label = if (t.isNotEmpty()) t else d
            if (label.isNotEmpty()) {
                if (n.isClickable) sb.append("[button] ")
                sb.append(label.take(200)).append('\n')
            }
        }
        return sb.toString().take(maxChars)
    }

    fun hasPasswordFieldVisible(): Boolean {
        val root = rootInActiveWindow ?: return false
        var found = false
        walk(root) { n -> if (n.isPassword && n.isVisibleToUser) found = true }
        return found
    }

    @RequiresApi(Build.VERSION_CODES.R)
    suspend fun screenshot(): Bitmap? = suspendCancellableCoroutine { cont ->
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(result: ScreenshotResult) {
                val hw = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                val soft = hw?.copy(Bitmap.Config.ARGB_8888, false)
                result.hardwareBuffer.close()
                if (cont.isActive) cont.resume(soft)
            }

            override fun onFailure(errorCode: Int) {
                if (cont.isActive) cont.resume(null)
            }
        })
    }

    private fun walk(node: AccessibilityNodeInfo?, depth: Int = 0, visit: (AccessibilityNodeInfo) -> Unit) {
        if (node == null || depth > 40) return
        visit(node)
        for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1, visit)
    }

    companion object {
        @Volatile var instance: JarvisAccessibilityService? = null
            private set
        private val _connected = MutableStateFlow(false)
        val connected: StateFlow<Boolean> = _connected
    }
}
