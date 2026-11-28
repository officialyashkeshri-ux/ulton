package com.yash.jarvis.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yash.jarvis.core.AssistantEngine
import com.yash.jarvis.core.ChatMessage
import com.yash.jarvis.core.JarvisState
import com.yash.jarvis.core.Role
import com.yash.jarvis.ui.components.JarvisCore
import com.yash.jarvis.ui.components.StatusChip
import com.yash.jarvis.ui.components.Waveform
import com.yash.jarvis.ui.components.stateColor
import com.yash.jarvis.ui.theme.J

@Composable
fun DashboardScreen(
    engine: AssistantEngine,
    online: Boolean,
    onMic: () -> Unit,
    onToggleWake: (Boolean) -> Unit,
) {
    val state by engine.state.collectAsStateWithLifecycle()
    val level by engine.audioLevel.collectAsStateWithLifecycle()
    val partial by engine.partialTranscript.collectAsStateWithLifecycle()
    val streaming by engine.streamingReply.collectAsStateWithLifecycle()
    val messages by engine.messages.collectAsStateWithLifecycle()
    val hasKey by engine.hasApiKey.collectAsStateWithLifecycle()
    val wake by engine.wakeMode.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            StatusChip(if (online) "NETWORK" else "OFFLINE", online)
            StatusChip(if (hasKey) "GEMINI LINKED" else "NO AI KEY", hasKey && online)
            StatusChip(if (wake) "HEY JARVIS ON" else "PUSH TO TALK", true)
        }

        Box(Modifier.fillMaxWidth(0.82f).aspectRatio(1f).padding(top = 8.dp), contentAlignment = Alignment.Center) {
            JarvisCore(state, level, Modifier.fillMaxSize().clickable { onMic() })
        }

        Text(
            when (state) {
                JarvisState.IDLE -> if (wake) "SAY \"HEY JARVIS\"" else "TAP THE CORE OR MIC"
                JarvisState.LISTENING -> "LISTENING"
                JarvisState.THINKING -> "THINKING"
                JarvisState.SPEAKING -> "SPEAKING"
            },
            style = MaterialTheme.typography.headlineSmall,
            color = stateColor(state)
        )
        Waveform(state, level, Modifier.padding(vertical = 6.dp))

        // Live transcript
        val listState = rememberLazyListState()
        val recent = messages.takeLast(6)
        LaunchedEffect(recent.size, streaming, partial) {
            val count = recent.size + (if (streaming.isNotEmpty()) 1 else 0) + (if (partial.isNotEmpty()) 1 else 0)
            if (count > 0) listState.animateScrollToItem(count - 1)
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(J.Panel.copy(alpha = 0.6f))
                .border(1.dp, J.Line, RoundedCornerShape(14.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (recent.isEmpty() && partial.isEmpty()) {
                item {
                    Text(
                        "Try: \"Open YouTube\", \"Torch jalao\", \"Set a timer for 5 minutes\", \"Screen pe kya hai?\"",
                        color = J.Muted, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            items(recent, key = { it.id }) { TranscriptLine(it) }
            if (streaming.isNotEmpty()) item { TranscriptLine(ChatMessage(-1, Role.JARVIS, streaming)) }
            if (partial.isNotEmpty()) item { TranscriptLine(ChatMessage(-2, Role.USER, "$partial…")) }
        }

        QuickInput(engine, Modifier.padding(top = 8.dp))

        Row(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RoundControl(Icons.Filled.PanTool, "EMERGENCY\nSTOP", J.Red, 58) { engine.emergencyStop() }
            RoundControl(
                if (state == JarvisState.SPEAKING) Icons.Filled.Stop else Icons.Filled.Mic,
                if (state == JarvisState.LISTENING) "STOP" else "TALK", stateColor(state), 78
            ) { onMic() }
            RoundControl(Icons.Filled.Hearing, if (wake) "WAKE ON" else "WAKE OFF", if (wake) J.Green else J.Muted, 58) {
                onToggleWake(!wake)
            }
        }
    }
}

@Composable
private fun RoundControl(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, color: Color, sizeDp: Int, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(sizeDp.dp).clip(CircleShape)
                .background(Brush.radialGradient(listOf(color.copy(alpha = 0.45f), J.Panel)))
                .border(2.dp, color, CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) { Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size((sizeDp * 0.45f).dp)) }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = J.Muted, textAlign = TextAlign.Center)
    }
}

@Composable
fun TranscriptLine(m: ChatMessage) {
    when (m.role) {
        Role.USER -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Text(
                m.text,
                Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(12.dp)).background(J.Blue.copy(alpha = 0.25f)).padding(10.dp),
                color = J.Text, style = MaterialTheme.typography.bodyMedium
            )
        }
        Role.JARVIS -> Row(Modifier.fillMaxWidth()) {
            Text(
                m.text,
                Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(12.dp))
                    .border(1.dp, J.Cyan.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .background(J.PanelHi).padding(10.dp),
                color = J.Text, style = MaterialTheme.typography.bodyMedium
            )
        }
        Role.ACTION -> Text(
            (if (m.success) "▸ ✓ " else "▸ ✗ ") + m.text.uppercase(),
            color = if (m.success) J.Green else J.Amber, style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(start = 4.dp)
        )
        Role.SYSTEM -> Text(
            m.text, color = if (m.success) J.Muted else J.Amber, style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun QuickInput(engine: AssistantEngine, modifier: Modifier = Modifier) {
    var text by remember { mutableStateOf("") }
    Row(modifier.fillMaxWidth().imePadding(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text, onValueChange = { text = it },
            modifier = Modifier.weight(1f),
            placeholder = { Text("Type a command or question…", color = J.Muted) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = J.Cyan, unfocusedBorderColor = J.Line),
        )
        IconButton(onClick = {
            if (text.isNotBlank()) { engine.submitText(text); text = "" }
        }) { Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = J.Cyan) }
    }
}
