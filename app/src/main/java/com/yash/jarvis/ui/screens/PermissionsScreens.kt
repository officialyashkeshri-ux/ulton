package com.yash.jarvis.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yash.jarvis.AppContainer
import com.yash.jarvis.automation.JarvisAccessibilityService
import com.yash.jarvis.screen.ScreenCaptureService
import com.yash.jarvis.voice.WakeWordService
import com.yash.jarvis.ui.components.HudButton
import com.yash.jarvis.ui.components.HudPanel
import com.yash.jarvis.ui.components.StatusDot
import com.yash.jarvis.ui.theme.J
import kotlinx.coroutines.launch

/** Actions the permission screen needs from the Activity. */
interface PermissionActions {
    fun requestRuntime(permission: String)
    fun openAccessibilitySettings()
    fun openNotificationAccess()
    fun requestBatteryExemption()
    fun openAppSettings()
}

private fun granted(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

@Composable
fun PermissionsScreen(c: AppContainer, actions: PermissionActions, refreshTick: Int) {
    val ctx = LocalContext.current
    val a11y by JarvisAccessibilityService.connected.collectAsStateWithLifecycle()
    val ttsReady by c.speechOut.ready.collectAsStateWithLifecycle()
    // refreshTick changes on every onResume so statuses re-read after returning from Settings
    @Suppress("UNUSED_VARIABLE") val tick = refreshTick
    val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PermRow("Microphone", "Voice commands and Hey Jarvis", granted(ctx, Manifest.permission.RECORD_AUDIO)) {
            actions.requestRuntime(Manifest.permission.RECORD_AUDIO)
        }
        PermRow("Contacts", "Find people for WhatsApp drafts", granted(ctx, Manifest.permission.READ_CONTACTS)) {
            actions.requestRuntime(Manifest.permission.READ_CONTACTS)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            PermRow("Notifications", "Show the listening / screen-sharing indicators", granted(ctx, Manifest.permission.POST_NOTIFICATIONS)) {
                actions.requestRuntime(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        PermRow("Phone Control (Accessibility)", "Home/back, notification panel, tap buttons, scroll, read screen, launch apps from background", a11y) {
            actions.openAccessibilitySettings()
        }
        PermRow("Media notification access", "See which app is playing to control it precisely", c.media.hasNotificationAccess()) {
            actions.openNotificationAccess()
        }
        PermRow("Battery optimisation exemption", "Keeps Hey Jarvis alive in the background", pm.isIgnoringBatteryOptimizations(ctx.packageName)) {
            actions.requestBatteryExemption()
        }
        PermRow("Speech recognition engine", "Provided by the Google app", c.speechIn.isAvailable(), actionLabel = "APP SETTINGS") {
            actions.openAppSettings()
        }
        PermRow("Text-to-speech engine", "Needed for JARVIS to talk", ttsReady, actionLabel = "APP SETTINGS") { actions.openAppSettings() }
        Text(
            "Alarms, timers, flashlight, volume and opening apps need no special permission. Screen capture asks for consent each session.",
            color = J.Muted, style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun PermRow(title: String, why: String, ok: Boolean, actionLabel: String = "GRANT", onFix: () -> Unit) {
    HudPanel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(ok)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(why, color = J.Muted, style = MaterialTheme.typography.bodyMedium)
            }
            if (!ok) HudButton(actionLabel) { onFix() } else Text("OK", color = J.Green, style = MaterialTheme.typography.labelSmall)
        }
    }
}

// ======================= PRIVACY CENTER =======================
@Composable
fun PrivacyScreen(c: AppContainer) {
    val wakeRunning by WakeWordService.running.collectAsStateWithLifecycle()
    val sharing by ScreenCaptureService.active.collectAsStateWithLifecycle()
    val a11y by JarvisAccessibilityService.connected.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        HudPanel(title = "Live status") {
            Row(verticalAlignment = Alignment.CenterVertically) { StatusDot(!wakeRunning); Spacer(Modifier.width(8.dp)); Text(if (wakeRunning) "Background microphone ON (Hey Jarvis)" else "Background microphone off") }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) { StatusDot(!sharing); Spacer(Modifier.width(8.dp)); Text(if (sharing) "Screen sharing ON" else "Screen sharing off") }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) { StatusDot(true); Spacer(Modifier.width(8.dp)); Text(if (a11y) "Phone Control enabled (acts only on your commands)" else "Phone Control disabled") }
            Spacer(Modifier.height(12.dp))
            HudButton("EMERGENCY STOP EVERYTHING", color = J.Red) { c.engine.emergencyStop() }
        }
        HudPanel(title = "What JARVIS does") {
            listOf(
                "Listens only when you tap the mic, or while Hey Jarvis mode shows its notification.",
                "Captures the screen only when you ask a screen question; refuses if a password field is visible.",
                "Sends text (and screenshots you request) to Google Gemini over HTTPS to understand you.",
                "Never sends messages on its own — WhatsApp opens with a draft and you tap Send.",
                "Never makes purchases, deletes files, or runs AI-generated code or shell commands.",
                "Never stores passwords, OTPs, PINs or card numbers.",
                "Your API key is encrypted with the Android Keystore.",
                "Memories and history stay in a private database on this phone.",
            ).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 2.dp)) }
        }
        HudPanel(title = "Erase data") {
            HudButton("DELETE ALL MEMORIES, HISTORY & STATS", color = J.Red) {
                scope.launch {
                    c.memory.clearMemories(); c.memory.clearHistory(); c.memory.clearCommandStats(); c.engine.clearSession()
                }
            }
            Spacer(Modifier.height(8.dp))
            HudButton("REMOVE GEMINI API KEY", color = J.Red) { c.keys.clearGeminiKey() }
        }
    }
}
