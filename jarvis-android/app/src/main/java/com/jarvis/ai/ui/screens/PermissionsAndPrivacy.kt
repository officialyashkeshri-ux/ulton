package com.jarvis.ai.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.ai.permissions.PermissionStatus
import com.jarvis.ai.ui.HudPage
import com.jarvis.ai.ui.LocalContainer
import com.jarvis.ai.ui.Route
import com.jarvis.ai.ui.components.GlassPanel
import com.jarvis.ai.ui.components.SettingSwitch
import com.jarvis.ai.ui.rememberPermissionRequester
import com.jarvis.ai.ui.rememberResumeTick
import com.jarvis.ai.ui.theme.Hud
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

// =============================================================================== PERMISSIONS
@Composable
fun PermissionsScreen(onMenu: () -> Unit) {
    val c = LocalContainer.current
    val context = LocalContext.current
    var refresh by remember { mutableStateOf(0) }
    val tick = rememberResumeTick()
    val statuses = remember(tick, refresh) { c.permissions.statuses() }
    val requester = rememberPermissionRequester { refresh++ }
    var deniedOnce by remember { mutableStateOf(false) }

    HudPage("Permissions", onMenu) {
        item {
            GlassPanel(Modifier.fillMaxWidth(), title = "Your control") {
                val ok = statuses.count { it.granted }
                Text("$ok of ${statuses.size} enabled. JARVIS only uses what you grant here, through Android's own permission system. " +
                    "Nothing is bypassed; you can revoke anything at any time.", style = MaterialTheme.typography.bodyMedium, color = Hud.TextDim)
            }
        }
        items(statuses, key = { it.id }) { p ->
            PermissionCard(p) {
                when {
                    p.runtime != null -> { deniedOnce = true; requester.launch(p.runtime.toTypedArray()) }
                    p.settingsIntent != null -> runCatching { context.startActivity(p.settingsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    p.id == "projection" -> c.appScope.launch { c.screen.capture() }
                }
            }
        }
        if (deniedOnce) item {
            OutlinedButton(onClick = { context.startActivity(c.permissions.appDetailsIntent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) {
                Text("Permission dialog not showing? Open app settings", color = Hud.Cyan)
            }
        }
    }
}

@Composable
private fun PermissionCard(p: PermissionStatus, onGrant: () -> Unit) {
    GlassPanel(Modifier.fillMaxWidth(), accent = if (p.granted) Hud.Success else if (p.essential) Hud.Warn else Hud.Blue, contentPadding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (p.granted) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline, null,
                tint = if (p.granted) Hud.Success else if (p.essential) Hud.Warn else Hud.TextDim, modifier = Modifier.size(22.dp))
            Spacer(Modifier.size(10.dp))
            Column(Modifier.weight(1f)) {
                Text(p.title + if (p.essential) "  · essential" else "", style = MaterialTheme.typography.titleMedium)
                Text(p.why, style = MaterialTheme.typography.bodySmall, color = Hud.TextDim)
            }
        }
        if (!p.granted || p.settingsIntent != null) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onGrant) {
                Text(when {
                    p.granted -> "Manage"
                    p.runtime != null -> "Allow"
                    p.id == "projection" -> "Ask when needed (test now)"
                    else -> "Open settings"
                }, color = Hud.Cyan)
            }
        }
    }
}

// =============================================================================== PRIVACY
@Composable
fun PrivacyScreen(onMenu: () -> Unit, go: (Route) -> Unit) {
    val c = LocalContainer.current
    val scope = rememberCoroutineScope()
    val settings by c.settings.collectAsStateWithLifecycle()
    val actions by c.memory.recentActions(25).collectAsStateWithLifecycle(emptyList())
    var wipe by remember { mutableStateOf(false) }
    val set: ((com.jarvis.ai.data.settings.JarvisSettings) -> com.jarvis.ai.data.settings.JarvisSettings) -> Unit =
        { f -> scope.launch { c.settingsRepo.update(f) } }

    HudPage("Privacy Center", onMenu) {
        item {
            GlassPanel(Modifier.fillMaxWidth(), title = "What leaves your phone") {
                Text("• Your words (after speech-to-text) and the results of actions go to Google Gemini to produce answers.\n" +
                    "• Screenshots go to Gemini only when you ask about your screen and Screen vision is on. Password fields are blacked out.\n" +
                    "• Memories you approved are sent as context. Secrets are never stored.\n" +
                    "• Speech recognition is done by your phone's recogniser (usually Google), which may process audio online.\n" +
                    "• Nothing is sold, shared with other parties or included in backups.",
                    style = MaterialTheme.typography.bodyMedium, color = Hud.TextDim)
            }
        }
        item {
            GlassPanel(Modifier.fillMaxWidth(), title = "Controls") {
                SettingSwitch("Screen vision", "Allow screenshots to be analysed when you ask about the screen.", settings.screenVisionEnabled,
                    { v -> set { it.copy(screenVisionEnabled = v) } })
                SettingSwitch("Read notifications aloud", "Allow \"read my notifications\". One-time codes are always hidden.", settings.notificationReadingEnabled,
                    { v -> set { it.copy(notificationReadingEnabled = v) } })
                SettingSwitch("Press WhatsApp send after I confirm", "After you say yes, JARVIS taps WhatsApp's Send button. Off: you tap send yourself.",
                    settings.autoPressWhatsAppSend, { v -> set { it.copy(autoPressWhatsAppSend = v) } })
                SettingSwitch("Memory", null, settings.memoryEnabled, { v -> set { it.copy(memoryEnabled = v) } })
                SettingSwitch("Conversation history", null, settings.historyEnabled, { v -> set { it.copy(historyEnabled = v) } })
                Text("KEEP HISTORY FOR", style = MaterialTheme.typography.labelSmall, color = Hud.Cyan, modifier = Modifier.padding(top = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 7, 30, 90).forEach { d ->
                        FilterChip(selected = settings.historyRetentionDays == d, onClick = { set { it.copy(historyRetentionDays = d) } },
                            label = { Text(if (d == 1) "1 day" else "$d days") })
                    }
                }
            }
        }
        item {
            GlassPanel(Modifier.fillMaxWidth(), title = "Safety guarantees") {
                Text("• Messages are never sent without your spoken or tapped \"yes\".\n" +
                    "• Taps on buttons like Buy, Pay, Delete, Send or Install need confirmation.\n" +
                    "• The AI can only request ${com.jarvis.core.tools.ToolCatalog.all.size} named actions. No shell commands, scripts, file deletion or payments exist.\n" +
                    "• The microphone is used only while JARVIS shows Listening, or while background listening is on with its notification visible.\n" +
                    "• E-Stop on the dashboard halts everything instantly.", style = MaterialTheme.typography.bodyMedium, color = Hud.TextDim)
                OutlinedButton(onClick = { go(Route.PERMISSIONS) }) { Text("Review permissions", color = Hud.Cyan) }
            }
        }
        item {
            GlassPanel(Modifier.fillMaxWidth(), title = "Activity log") {
                if (actions.isEmpty()) Text("JARVIS hasn't performed any actions yet.", color = Hud.TextDim)
                actions.forEach { a ->
                    Text("${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(a.timestamp))} · " +
                        "${if (a.success) "✓" else "✗"} ${a.tool.replace('_', ' ')} (${a.source.lowercase().replace('_', ' ')})",
                        style = MaterialTheme.typography.bodySmall, color = if (a.success) Hud.Text else Hud.Warn, modifier = Modifier.padding(vertical = 2.dp))
                }
                OutlinedButton(onClick = { scope.launch { c.memory.clearActionLog() } }) { Text("Clear log", color = Hud.Warn) }
            }
        }
        item {
            Button(onClick = { wipe = true }, Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Hud.Danger)) {
                Text("Delete all JARVIS data")
            }
        }
    }

    if (wipe) AlertDialog(
        onDismissRequest = { wipe = false },
        title = { Text("Delete everything?") },
        text = { Text("Deletes memories, conversation history, activity log, command stats, saved API keys and settings. This cannot be undone.") },
        confirmButton = {
            Button(onClick = {
                scope.launch {
                    c.engine.emergencyStop()
                    c.memory.wipeEverything()
                    c.settingsRepo.clearAll()
                    c.engine.clearTranscript()
                    wipe = false
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = Hud.Danger)) { Text("Delete") }
        },
        dismissButton = { TextButton(onClick = { wipe = false }) { Text("Cancel") } },
        containerColor = Hud.Panel,
    )
}
