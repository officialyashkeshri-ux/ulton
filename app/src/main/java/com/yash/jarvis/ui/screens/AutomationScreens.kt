package com.yash.jarvis.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yash.jarvis.automation.JarvisAccessibilityService
import com.yash.jarvis.core.AssistantEngine
import com.yash.jarvis.memory.CommandStatEntity
import com.yash.jarvis.router.Command
import com.yash.jarvis.router.MediaAction
import com.yash.jarvis.router.NavAction
import com.yash.jarvis.router.SettingsPanel
import com.yash.jarvis.router.VolumeAction
import com.yash.jarvis.screen.ScreenCaptureService
import com.yash.jarvis.ui.components.ActionTile
import com.yash.jarvis.ui.components.HudButton
import com.yash.jarvis.ui.components.HudPanel
import com.yash.jarvis.ui.components.StatusDot
import com.yash.jarvis.ui.theme.J
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

private data class Tile(val icon: ImageVector, val label: String, val cmd: Command)

@Composable
fun AutomationScreen(engine: AssistantEngine, topCommands: Flow<List<CommandStatEntity>>) {
    val top by topCommands.collectAsStateWithLifecycle(emptyList())
    val tiles = listOf(
        Tile(Icons.Filled.FlashOn, "TORCH ON", Command.Flashlight(true)),
        Tile(Icons.Filled.FlashOff, "TORCH OFF", Command.Flashlight(false)),
        Tile(Icons.Filled.BatteryChargingFull, "BATTERY", Command.Battery),
        Tile(Icons.AutoMirrored.Filled.VolumeUp, "VOL +", Command.Volume(VolumeAction.UP)),
        Tile(Icons.AutoMirrored.Filled.VolumeDown, "VOL −", Command.Volume(VolumeAction.DOWN)),
        Tile(Icons.AutoMirrored.Filled.VolumeOff, "MUTE", Command.Volume(VolumeAction.MUTE)),
        Tile(Icons.Filled.SkipPrevious, "PREV", Command.Media(MediaAction.PREVIOUS)),
        Tile(Icons.Filled.PlayArrow, "PLAY", Command.Media(MediaAction.PLAY)),
        Tile(Icons.Filled.Pause, "PAUSE", Command.Media(MediaAction.PAUSE)),
        Tile(Icons.Filled.SkipNext, "NEXT", Command.Media(MediaAction.NEXT)),
        Tile(Icons.Filled.Timer, "TIMER 5M", Command.SetTimer(300, "JARVIS timer")),
        Tile(Icons.Filled.Alarm, "ALARM 7AM", Command.SetAlarm(7, 0, "JARVIS alarm")),
        Tile(Icons.Filled.Wifi, "WI-FI", Command.OpenSettings(SettingsPanel.WIFI)),
        Tile(Icons.Filled.Bluetooth, "BLUETOOTH", Command.OpenSettings(SettingsPanel.BLUETOOTH)),
        Tile(Icons.Filled.Home, "HOME", Command.Navigate(NavAction.HOME)),
        Tile(Icons.Filled.Notifications, "NOTIFS", Command.Navigate(NavAction.NOTIFICATIONS)),
        Tile(Icons.AutoMirrored.Filled.ArrowBack, "BACK", Command.Navigate(NavAction.BACK)),
        Tile(Icons.Filled.Apps, "RECENTS", Command.Navigate(NavAction.RECENTS)),
    )

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        HudPanel(title = "Quick actions") {
            tiles.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { t -> ActionTile(t.icon, t.label, Modifier.weight(1f)) { engine.execute(t.cmd) } }
                }
            }
        }
        HudPanel(title = "Apps") {
            listOf("YouTube", "WhatsApp", "Chrome", "Settings", "Camera", "Play Store").chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { name -> HudButton(name.uppercase(), Modifier.weight(1f)) { engine.execute(Command.OpenApp(name)) } }
                }
            }
        }
        HudPanel(title = "Most used commands") {
            if (top.isEmpty()) Text("Nothing yet — your frequent commands appear here.", color = J.Muted)
            top.forEach { Text("${it.command.replace('_', ' ')}  ×${it.count}", style = MaterialTheme.typography.bodyMedium) }
        }
        HudPanel(title = "Voice command examples") {
            listOf(
                "Open YouTube → Find Minecraft survival videos → Actually, open Chrome instead",
                "Torch jalao / टॉर्च बंद करो",
                "Set an alarm for 6:30 am · subah 6 baje ka alarm",
                "10 minute ka timer lagao",
                "Volume 40 percent · awaaz kam karo",
                "Next song · gaana roko",
                "Send WhatsApp message to Rahul saying I'll be late (asks to confirm)",
                "What's on my screen? · Tap on Subscribe · Scroll down",
                "Remember that I prefer Hinglish replies",
            ).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, color = J.Text, modifier = Modifier.padding(vertical = 2.dp)) }
        }
    }
}

@Composable
fun ScreenAssistantScreen(engine: AssistantEngine, onStartShare: () -> Unit, onStopShare: () -> Unit, onOpenAccessibility: () -> Unit) {
    val sharing by ScreenCaptureService.active.collectAsStateWithLifecycle()
    val a11y by JarvisAccessibilityService.connected.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        HudPanel(title = "Vision sources") {
            Row { StatusDot(sharing); Spacer(Modifier.padding(4.dp)); Text(if (sharing) "Screen sharing ACTIVE (notification shown)" else "Screen sharing off") }
            Spacer(Modifier.height(6.dp))
            Row { StatusDot(a11y); Spacer(Modifier.padding(4.dp)); Text(if (a11y) "Phone Control (accessibility) enabled" else "Phone Control disabled") }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (sharing) HudButton("STOP SHARING", color = J.Red) { onStopShare() }
                else HudButton("START SCREEN SHARING") { onStartShare() }
                if (!a11y) HudButton("ENABLE PHONE CONTROL") { onOpenAccessibility() }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "JARVIS only captures the screen when you ask a screen question. " +
                    (if (Build.VERSION.SDK_INT >= 30) "With Phone Control on, no screen sharing is needed. " else "On this Android version, start screen sharing first. ") +
                    "If a password field is visible, JARVIS refuses to capture.",
                color = J.Muted, style = MaterialTheme.typography.bodyMedium
            )
        }
        HudPanel(title = "Ask about another app") {
            Text("Tap a button, then switch to the app you want help with. JARVIS looks after 5 seconds and answers aloud.", color = J.Muted, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            listOf(
                "What is on my screen?",
                "Explain this page",
                "Read this text",
                "Find the button I need and tell me where it is",
                "Help me navigate this app",
            ).forEach { q ->
                HudButton(q.uppercase(), Modifier.fillMaxWidth()) {
                    scope.launch { delay(5000); engine.submitText(q, speak = true) }
                }
            }
        }
        HudPanel(title = "Ask about this screen now") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudButton("DESCRIBE NOW", Modifier.weight(1f)) { engine.submitText("What is on my screen?", speak = true) }
                HudButton("SCROLL ↓", Modifier.weight(1f)) { engine.execute(Command.Scroll(true)) }
            }
        }
    }
}
