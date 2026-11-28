package com.jarvis.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.ai.accessibility.JarvisAccessibilityService
import com.jarvis.ai.notifications.JarvisNotificationListener
import com.jarvis.ai.ui.HudPage
import com.jarvis.ai.ui.LocalContainer
import com.jarvis.ai.ui.Route
import com.jarvis.ai.ui.components.ActionTile
import com.jarvis.ai.ui.components.GlassPanel
import com.jarvis.ai.ui.components.KeyValueRow
import com.jarvis.ai.ui.rememberResumeTick
import com.jarvis.ai.ui.theme.Hud
import com.jarvis.core.model.ToolCall
import com.jarvis.core.tools.ToolCatalog as T
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

private data class Tile(val icon: ImageVector, val title: String, val subtitle: String, val call: ToolCall, val needsA11y: Boolean = false)

@Composable
fun AutomationScreen(onMenu: () -> Unit, go: (Route) -> Unit) {
    val c = LocalContainer.current
    val tick = rememberResumeTick()
    val a11y = remember(tick) { JarvisAccessibilityService.isConnected }
    val listener = remember(tick) { JarvisNotificationListener.isEnabled(c.app) }
    val actions by c.memory.recentActions(40).collectAsStateWithLifecycle(emptyList())
    val nextMinute = remember { Calendar.getInstance().apply { add(Calendar.MINUTE, 2) } }

    val tiles = listOf(
        Tile(Icons.Filled.FlashlightOn, "Flashlight", "Toggle torch", ToolCall(T.FLASHLIGHT, mapOf("state" to "toggle"))),
        Tile(Icons.Filled.BatteryChargingFull, "Battery", "Read level", ToolCall(T.BATTERY)),
        Tile(Icons.Filled.VolumeUp, "Volume up", "Media volume", ToolCall(T.SET_VOLUME, mapOf("action" to "up"))),
        Tile(Icons.Filled.VolumeDown, "Volume down", "Media volume", ToolCall(T.SET_VOLUME, mapOf("action" to "down"))),
        Tile(Icons.Filled.MusicNote, "Play / pause", "Current media", ToolCall(T.MEDIA_CONTROL, mapOf("action" to "toggle"))),
        Tile(Icons.Filled.SkipNext, "Next track", "Current media", ToolCall(T.MEDIA_CONTROL, mapOf("action" to "next"))),
        Tile(Icons.Filled.Timer, "1-minute timer", "Clock app", ToolCall(T.SET_TIMER, mapOf("seconds" to 60, "label" to "JARVIS test"))),
        Tile(Icons.Filled.Alarm, "Test alarm", "In 2 minutes", ToolCall(T.SET_ALARM, mapOf(
            "hour" to nextMinute.get(Calendar.HOUR_OF_DAY), "minute" to nextMinute.get(Calendar.MINUTE), "label" to "JARVIS test"))),
        Tile(Icons.Filled.OndemandVideo, "YouTube", "Open app", ToolCall(T.OPEN_APP, mapOf("app_name" to "YouTube"))),
        Tile(Icons.Filled.Chat, "WhatsApp", "Open app", ToolCall(T.OPEN_APP, mapOf("app_name" to "WhatsApp"))),
        Tile(Icons.Filled.Public, "Chrome", "Open app", ToolCall(T.OPEN_APP, mapOf("app_name" to "Chrome"))),
        Tile(Icons.Filled.Wifi, "Wi-Fi", "Settings page", ToolCall(T.OPEN_SETTINGS, mapOf("page" to "wifi"))),
        Tile(Icons.Filled.Bluetooth, "Bluetooth", "Settings page", ToolCall(T.OPEN_SETTINGS, mapOf("page" to "bluetooth"))),
        Tile(Icons.Filled.Home, "Home screen", "System", ToolCall(T.SYSTEM_ACTION, mapOf("action" to "home"))),
        Tile(Icons.AutoMirrored.Filled.ArrowBack, "Back", "Accessibility", ToolCall(T.SYSTEM_ACTION, mapOf("action" to "back")), needsA11y = true),
        Tile(Icons.Filled.Notifications, "Notification panel", "Accessibility", ToolCall(T.SYSTEM_ACTION, mapOf("action" to "notifications")), needsA11y = true),
    )

    HudPage("Automation Center", onMenu) {
        item {
            GlassPanel(Modifier.fillMaxWidth(), title = "Automation engine") {
                KeyValueRow("Accessibility control", if (a11y) "Connected" else "Off", if (a11y) Hud.Success else Hud.Warn)
                KeyValueRow("Media & notification access", if (listener) "Connected" else "Off", if (listener) Hud.Success else Hud.Warn)
                KeyValueRow("Available actions", "${T.all.size} typed tools")
                Text("Every action below runs through the same safety checks as voice commands, and is written to the log.",
                    style = MaterialTheme.typography.bodySmall, color = Hud.TextDim, modifier = Modifier.padding(top = 6.dp))
                if (!a11y || !listener) {
                    Text("Open Permissions to enable the missing services.", color = Hud.Cyan,
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        items(tiles.chunked(2)) { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { t ->
                    ActionTile(t.icon, t.title, t.subtitle, onClick = { if (t.needsA11y && !a11y) go(Route.PERMISSIONS) else c.engine.runTool(t.call) },
                        modifier = Modifier.weight(1f), enabled = true, color = if (t.needsA11y && !a11y) Hud.TextDim else Hud.Cyan)
                }
                if (row.size == 1) Column(Modifier.weight(1f)) {}
            }
        }
        item {
            GlassPanel(Modifier.fillMaxWidth(), title = "Recent actions") {
                if (actions.isEmpty()) Text("No actions yet.", color = Hud.TextDim)
                actions.forEach { a ->
                    Column(Modifier.padding(vertical = 5.dp)) {
                        Text((if (a.success) "✓ " else "✗ ") + a.tool.replace('_', ' ') + (if (a.verified) " · verified" else ""),
                            style = MaterialTheme.typography.labelMedium, color = if (a.success) Hud.Success else Hud.Warn)
                        Text(a.message, style = MaterialTheme.typography.bodySmall, color = Hud.Text)
                        Text("${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(a.timestamp))} · ${a.source.lowercase().replace('_', ' ')}",
                            style = MaterialTheme.typography.labelSmall, color = Hud.TextDim)
                    }
                }
            }
        }
    }
}
