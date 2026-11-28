package com.yash.jarvis.router

import com.yash.jarvis.automation.AppLauncher
import com.yash.jarvis.automation.DeviceController
import com.yash.jarvis.automation.JarvisAccessibilityService
import com.yash.jarvis.automation.MediaControl
import com.yash.jarvis.automation.Messaging
import com.yash.jarvis.memory.MemoryRepository
import com.yash.jarvis.screen.ScreenCapture
import com.yash.jarvis.screen.ScreenIntelligence

/**
 * Executes typed commands against Android APIs. Checks the needed permission/service first
 * and returns an honest result (with a safe alternative) when something isn't possible.
 */
class CommandRouter(
    private val apps: AppLauncher,
    private val device: DeviceController,
    private val media: MediaControl,
    private val messaging: Messaging,
    private val screen: ScreenIntelligence,
    private val memory: MemoryRepository,
    private val memoryEnabled: suspend () -> Boolean,
    private val describeScreen: suspend (question: String, capture: ScreenCapture) -> String,
) {

    suspend fun execute(cmd: Command): ActionResult = when (cmd) {
        is Command.OpenApp -> apps.open(cmd.appName)
        is Command.YouTubeSearch -> apps.youtubeSearch(cmd.query)
        is Command.WebSearch -> apps.webSearch(cmd.query)
        is Command.OpenUrl -> apps.openUrl(cmd.url)
        is Command.Flashlight -> device.setFlashlight(cmd.on)
        is Command.Volume -> device.volume(cmd.action, cmd.percent)
        is Command.Media -> media.control(cmd.action)
        is Command.SetAlarm -> device.setAlarm(cmd.hour, cmd.minute, cmd.label)
        is Command.SetTimer -> device.setTimer(cmd.seconds, cmd.label)
        Command.Battery -> device.battery()
        Command.Time -> device.time()
        is Command.OpenSettings -> device.openSettings(cmd.panel)
        is Command.Navigate -> navigate(cmd.action)
        is Command.FindContact -> messaging.findContactResult(cmd.name)
        is Command.WhatsAppMessage -> whatsapp(cmd)
        is Command.DescribeScreen -> describe(cmd.question)
        Command.ReadScreenText -> readText()
        is Command.ClickText -> withA11y { it.clickByText(cmd.text) }
        is Command.Scroll -> withA11y { it.scroll(cmd.forward) }
        is Command.Remember -> remember(cmd.fact)
        Command.Stop -> ActionResult(true, "Stopped.")
    }

    private fun navigate(action: NavAction): ActionResult {
        val svc = JarvisAccessibilityService.instance
        if (svc != null) return svc.navigate(action)
        // Without accessibility, Home can still be reached with a normal intent.
        if (action == NavAction.HOME) {
            return apps.goHomeFallback()
        }
        return a11yMissing()
    }

    private inline fun withA11y(block: (JarvisAccessibilityService) -> ActionResult): ActionResult {
        val svc = JarvisAccessibilityService.instance ?: return a11yMissing()
        return block(svc)
    }

    private fun a11yMissing() = ActionResult(
        false,
        "For that I need JARVIS Phone Control. Turn it on in Settings, Accessibility, JARVIS Phone Control. You can open it from the Permissions screen."
    )

    private suspend fun whatsapp(cmd: Command.WhatsAppMessage): ActionResult {
        val (contact, error) = messaging.resolveForWhatsApp(cmd.contact)
        if (contact == null) return ActionResult(false, error ?: "I couldn't find ${cmd.contact}.")
        return messaging.openWhatsAppDraft(contact, cmd.message)
    }

    private suspend fun describe(question: String): ActionResult {
        return when (val cap = screen.capture()) {
            is ScreenCapture.Blocked -> ActionResult(false, cap.reason)
            else -> ActionResult(true, describeScreen(question, cap), mapOf("screen_answered" to true))
        }
    }

    private fun readText(): ActionResult {
        val svc = JarvisAccessibilityService.instance ?: return a11yMissing()
        val text = svc.screenText(1500)
        return if (text.isBlank()) ActionResult(false, "I can't find readable text on this screen.")
        else ActionResult(true, text, mapOf("screen_text" to text))
    }

    private suspend fun remember(fact: String): ActionResult {
        if (!memoryEnabled()) return ActionResult(false, "Memory is turned off. You can enable it in the Memory Center.")
        return if (memory.remember("preference", fact)) ActionResult(true, "Got it, I'll remember that.")
        else ActionResult(false, "That looks like a password, PIN or code, so I won't store it.")
    }
}
