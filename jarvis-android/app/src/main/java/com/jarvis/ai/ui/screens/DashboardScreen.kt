package com.jarvis.ai.ui.screens

import android.Manifest
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.HearingDisabled
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.ai.engine.BrainStatus
import com.jarvis.ai.engine.ChatEntry
import com.jarvis.ai.engine.Phase
import com.jarvis.ai.ui.LocalContainer
import com.jarvis.ai.ui.Route
import com.jarvis.ai.ui.components.GlassPanel
import com.jarvis.ai.ui.components.JarvisCore
import com.jarvis.ai.ui.components.NeonButton
import com.jarvis.ai.ui.components.StatusPill
import com.jarvis.ai.ui.components.Waveform
import com.jarvis.ai.ui.rememberPermissionRequester
import com.jarvis.ai.ui.rememberResumeTick
import com.jarvis.ai.ui.theme.Hud
import com.jarvis.core.model.ToolCall
import com.jarvis.core.tools.ToolCatalog

@Composable
fun DashboardScreen(onMenu: () -> Unit, go: (Route) -> Unit) {
    val c = LocalContainer.current
    val state by c.engine.state.collectAsStateWithLifecycle()
    val settings by c.settings.collectAsStateWithLifecycle()
    val tick = rememberResumeTick()
    val micGranted = remember(tick) { c.permissions.granted(Manifest.permission.RECORD_AUDIO) }
    val requestMic = rememberPermissionRequester { res -> if (res[Manifest.permission.RECORD_AUDIO] == true) c.engine.startListening() }
    val requestStartup = rememberPermissionRequester()
    val phase = state.displayPhase

    val talk: () -> Unit = {
        when {
            !micGranted -> requestMic.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            phase == Phase.SPEAKING -> c.engine.interrupt()
            phase == Phase.LISTENING || phase == Phase.THINKING -> c.engine.cancelInteraction()
            else -> c.engine.startListening()
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState())) {
        // ------------------------------------------------------------ header
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onMenu) { Icon(Icons.Filled.Menu, "Open menu", tint = Hud.Cyan) }
            Column(Modifier.weight(1f)) {
                Text("J.A.R.V.I.S", style = MaterialTheme.typography.headlineMedium, color = Hud.Text)
                Text("PERSONAL AI SYSTEM · ANDROID", style = MaterialTheme.typography.labelSmall, color = Hud.TextDim)
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (state.brain) {
                BrainStatus.READY -> StatusPill("Gemini online", Hud.Success)
                BrainStatus.OFFLINE -> StatusPill("Gemini offline", Hud.Warn)
                BrainStatus.NOT_CONFIGURED -> StatusPill("No AI key", Hud.Warn, Modifier.clickable { go(Route.BRAIN) })
            }
            StatusPill(if (state.backgroundListening) "Wake word on" else "Wake word off", if (state.backgroundListening) Hud.Cyan else Hud.TextDim)
            StatusPill(if (micGranted) "Mic ready" else "Mic blocked", if (micGranted) Hud.Success else Hud.Danger,
                Modifier.clickable { if (!micGranted) requestMic.launch(arrayOf(Manifest.permission.RECORD_AUDIO)) })
            StatusPill(settings.language.label, Hud.Blue, Modifier.clickable { go(Route.VOICE) })
        }

        // ------------------------------------------------------------ first-run setup
        if (!micGranted || state.brain == BrainStatus.NOT_CONFIGURED) {
            GlassPanel(Modifier.padding(16.dp).fillMaxWidth(), title = "Set up JARVIS", accent = Hud.Warn) {
                if (!micGranted) {
                    Text("1. Allow the microphone so JARVIS can hear you.", style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = {
                        val perms = buildList {
                            add(Manifest.permission.RECORD_AUDIO)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        requestStartup.launch(perms.toTypedArray())
                    }, colors = ButtonDefaults.buttonColors(containerColor = Hud.Cyan, contentColor = Hud.BgDeep)) { Text("Allow microphone") }
                    Spacer(Modifier.height(8.dp))
                }
                if (state.brain == BrainStatus.NOT_CONFIGURED) {
                    Text("2. Add your Gemini API key to enable the AI brain. Phone commands already work offline.",
                        style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = { go(Route.BRAIN) }) { Text("Add Gemini key", color = Hud.Cyan) }
                }
            }
        }

        // ------------------------------------------------------------ the core
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
            val side = (maxWidth * 0.82f).coerceAtMost(340.dp)
            Box(
                Modifier.size(side).clickable(
                    interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button,
                    onClickLabel = if (phase == Phase.SPEAKING) "Interrupt JARVIS" else "Talk to JARVIS", onClick = talk,
                ),
            ) { JarvisCore(phase, state.level, Modifier.fillMaxSize()) }
        }
        Text(
            when (phase) {
                Phase.IDLE -> "TAP THE CORE TO TALK"
                Phase.STANDBY -> "STANDBY · SAY \"HEY JARVIS\""
                Phase.LISTENING -> "LISTENING…"
                Phase.THINKING -> "THINKING…"
                Phase.SPEAKING -> "SPEAKING · TAP TO INTERRUPT"
            },
            style = MaterialTheme.typography.labelMedium, color = Hud.Cyan,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
        )
        Text(
            state.partial.ifBlank { state.transcript.lastOrNull { it.kind == ChatEntry.Kind.MESSAGE }?.text.orEmpty() },
            style = MaterialTheme.typography.bodyLarge, fontStyle = if (state.partial.isNotBlank()) FontStyle.Italic else FontStyle.Normal,
            color = if (state.partial.isNotBlank()) Hud.CyanSoft else Hud.Text, textAlign = TextAlign.Center, maxLines = 3,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
        )
        Waveform(phase, state.level, Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 32.dp))

        // ------------------------------------------------------------ confirmations & notices
        AnimatedVisibility(state.pendingConfirmation != null) {
            GlassPanel(Modifier.padding(16.dp).fillMaxWidth(), title = "Confirmation needed", accent = Hud.Warn) {
                Text(state.pendingConfirmation.orEmpty(), style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { c.engine.confirm(true) }, colors = ButtonDefaults.buttonColors(containerColor = Hud.Success, contentColor = Hud.BgDeep)) { Text("Yes, do it") }
                    OutlinedButton(onClick = { c.engine.confirm(false) }) { Text("Cancel", color = Hud.Text) }
                }
            }
        }
        AnimatedVisibility(state.notice != null) {
            GlassPanel(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth(), accent = Hud.Warn, contentPadding = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(state.notice.orEmpty(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { c.engine.dismissNotice() }) { Icon(Icons.Filled.Close, "Dismiss", tint = Hud.TextDim) }
                }
                if (state.permissionHint != null) {
                    OutlinedButton(onClick = { c.engine.dismissNotice(); go(Route.PERMISSIONS) }) { Text("Fix in Permissions", color = Hud.Cyan) }
                }
            }
        }

        // ------------------------------------------------------------ controls
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically) {
            NeonButton(Icons.Filled.Keyboard, "Type", { go(Route.CONVERSATION) }, size = 50.dp)
            NeonButton(
                if (state.backgroundListening) Icons.Filled.Hearing else Icons.Filled.HearingDisabled,
                if (state.backgroundListening) "Wake on" else "Wake off",
                { c.engine.setBackgroundListening(!state.backgroundListening) }, size = 50.dp,
                color = if (state.backgroundListening) Hud.Cyan else Hud.TextDim,
            )
            NeonButton(Icons.Filled.Mic, if (phase == Phase.LISTENING) "Listening" else "Talk", talk, size = 74.dp, filled = true)
            NeonButton(Icons.Filled.Stop, "Stop voice", { c.engine.stopSpeaking() }, size = 50.dp, color = Hud.Blue)
            NeonButton(Icons.Filled.PanTool, "E-Stop", { c.engine.emergencyStop() }, size = 50.dp, color = Hud.Danger)
        }

        // ------------------------------------------------------------ quick actions
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickChip("Flashlight", Icons.Filled.FlashlightOn) { c.engine.runTool(ToolCall(ToolCatalog.FLASHLIGHT, mapOf("state" to "toggle"))) }
            QuickChip("Battery", Icons.Filled.BatteryChargingFull) { c.engine.runTool(ToolCall(ToolCatalog.BATTERY)) }
            QuickChip("Volume +", Icons.Filled.VolumeUp) { c.engine.runTool(ToolCall(ToolCatalog.SET_VOLUME, mapOf("action" to "up"))) }
            QuickChip("My screen", Icons.Filled.Screenshot) { go(Route.SCREEN) }
        }

        // ------------------------------------------------------------ live transcript
        GlassPanel(Modifier.padding(16.dp).fillMaxWidth().clickable { go(Route.CONVERSATION) }, title = "Live transcript") {
            val recent = state.transcript.takeLast(6)
            if (recent.isEmpty()) {
                Text("Say \"Hey Jarvis\" or tap the core. Try: \"Open YouTube\", \"torch on karo\", \"पांच मिनट का टाइमर लगाओ\".",
                    style = MaterialTheme.typography.bodyMedium, color = Hud.TextDim)
            }
            recent.forEach { e -> TranscriptLine(e) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun QuickChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick, label = { Text(label) }, leadingIcon = { Icon(icon, null, Modifier.size(18.dp)) },
        colors = AssistChipDefaults.assistChipColors(labelColor = Hud.Text, leadingIconContentColor = Hud.Cyan, containerColor = Hud.Panel),
        border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = Hud.Line),
    )
}

@Composable
fun TranscriptLine(e: ChatEntry) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        val (who, color) = when {
            e.kind == ChatEntry.Kind.ACTION -> (if (e.success == true) "ACT ✓" else "ACT ✗") to (if (e.success == true) Hud.Success else Hud.Warn)
            e.kind == ChatEntry.Kind.NOTICE -> "SYS" to Hud.Warn
            e.fromUser -> "YOU" to Hud.Blue
            else -> "JRV" to Hud.Cyan
        }
        Text(who, style = MaterialTheme.typography.labelSmall, color = color, modifier = Modifier.width(48.dp).padding(top = 3.dp))
        Text(e.text, style = MaterialTheme.typography.bodyMedium, color = if (e.kind == ChatEntry.Kind.ACTION) Hud.TextDim else Hud.Text)
    }
}
