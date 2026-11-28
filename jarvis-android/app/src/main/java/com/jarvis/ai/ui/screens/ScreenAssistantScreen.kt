package com.jarvis.ai.ui.screens

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.ai.accessibility.JarvisAccessibilityService
import com.jarvis.ai.screen.ScreenCaptureManager
import com.jarvis.ai.ui.HudPage
import com.jarvis.ai.ui.LocalContainer
import com.jarvis.ai.ui.Route
import com.jarvis.ai.ui.components.GlassPanel
import com.jarvis.ai.ui.components.KeyValueRow
import com.jarvis.ai.ui.components.SettingSwitch
import com.jarvis.ai.ui.rememberResumeTick
import com.jarvis.ai.ui.theme.Hud
import com.jarvis.core.model.ToolCall
import com.jarvis.core.tools.ToolCatalog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ScreenAssistantScreen(onMenu: () -> Unit, go: (Route) -> Unit) {
    val c = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by c.settings.collectAsStateWithLifecycle()
    val state by c.engine.state.collectAsStateWithLifecycle()
    val projection by ScreenCaptureManager.active.collectAsStateWithLifecycle()
    val tick = rememberResumeTick()
    val a11y = remember(tick) { JarvisAccessibilityService.isConnected }
    val method = remember(tick, projection) { c.screen.availableMethod() }
    var question by rememberSaveable { mutableStateOf("What is on my screen? Explain it briefly.") }
    var countdown by remember { mutableStateOf<Int?>(null) }

    /** Leaves JARVIS, waits so the user can open the app they mean, then analyses that screen. */
    fun analyzeAfterDelay(call: ToolCall) {
        // App scope: keeps counting while JARVIS is in the background.
        c.appScope.launch {
            (context as? Activity)?.moveTaskToBack(true)
            for (s in 5 downTo 1) { countdown = s; delay(1000) }
            countdown = null
            c.engine.runTool(call)
        }
    }

    HudPage("Screen Assistant", onMenu) {
        item {
            GlassPanel(Modifier.fillMaxWidth(), title = "Screen intelligence") {
                Text("JARVIS looks at your screen only when you ask, for example \"What's on my screen?\", \"Explain this page\", " +
                    "\"Read this text\" or \"Find the settings button\". Password fields are blacked out before anything is sent, " +
                    "and screenshots are never saved.", style = MaterialTheme.typography.bodyMedium, color = Hud.TextDim)
                Spacer(Modifier.height(8.dp))
                SettingSwitch("Allow screen vision", "Lets JARVIS send a screenshot to Gemini when you ask about your screen.",
                    settings.screenVisionEnabled, { v -> scope.launch { c.settingsRepo.update { it.copy(screenVisionEnabled = v) } } })
                KeyValueRow("Capture method", method)
                KeyValueRow("Accessibility (instant screenshots, reading, tapping)", if (a11y) "On" else "Off", if (a11y) Hud.Success else Hud.Warn)
                KeyValueRow("Screen capture session", if (projection) "Active" else "Not running", if (projection) Hud.Warn else Hud.TextDim)
                if (!a11y) OutlinedButton(onClick = { go(Route.PERMISSIONS) }) { Text("Enable Accessibility", color = Hud.Cyan) }
            }
        }
        item {
            GlassPanel(Modifier.fillMaxWidth(), title = "Ask about a screen") {
                OutlinedTextField(question, { question = it }, Modifier.fillMaxWidth(), label = { Text("Question") },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Hud.Cyan, unfocusedBorderColor = Hud.Line))
                Spacer(Modifier.height(10.dp))
                Text("Tap a button, switch to the app you want help with, and JARVIS will answer out loud in 5 seconds.",
                    style = MaterialTheme.typography.bodySmall, color = Hud.TextDim)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { analyzeAfterDelay(ToolCall(ToolCatalog.ANALYZE_SCREEN, mapOf("question" to question))) },
                        enabled = settings.screenVisionEnabled && countdown == null,
                        colors = ButtonDefaults.buttonColors(containerColor = Hud.Cyan, contentColor = Hud.BgDeep),
                    ) { Text(countdown?.let { "Capturing in $it…" } ?: "Explain screen") }
                    OutlinedButton(onClick = { analyzeAfterDelay(ToolCall(ToolCatalog.READ_SCREEN)) }, enabled = a11y && countdown == null) {
                        Text("Read text", color = if (a11y) Hud.Cyan else Hud.TextDim)
                    }
                }
                if (projection) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { ScreenCaptureManager.release(c.app) }) { Text("End screen capture session", color = Hud.Warn) }
                }
            }
        }
        item {
            GlassPanel(Modifier.fillMaxWidth(), title = "Latest answer") {
                val last = state.transcript.lastOrNull { !it.fromUser }
                Text(last?.text ?: "Nothing yet.", style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
