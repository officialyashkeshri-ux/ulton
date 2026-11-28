package com.jarvis.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Mic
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.ai.engine.ChatEntry
import com.jarvis.ai.engine.Phase
import com.jarvis.ai.ui.HudTopBar
import com.jarvis.ai.ui.LocalContainer
import com.jarvis.ai.ui.components.JarvisCore
import com.jarvis.ai.ui.theme.Hud
import java.text.DateFormat
import java.util.Date

@Composable
fun ConversationScreen(onMenu: () -> Unit) {
    val c = LocalContainer.current
    val state by c.engine.state.collectAsStateWithLifecycle()
    var input by rememberSaveable { mutableStateOf("") }
    val list = rememberLazyListState()
    LaunchedEffect(state.transcript.size) { if (state.transcript.isNotEmpty()) list.animateScrollToItem(state.transcript.size - 1) }
    val send = { if (input.isNotBlank()) { c.engine.submitText(input); input = "" } }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        HudTopBar("AI Conversation", onMenu) {
            Box(Modifier.size(34.dp)) { JarvisCore(state.displayPhase, state.level, Modifier.fillMaxSize()) }
            IconButton(onClick = { c.engine.clearTranscript() }) { Icon(Icons.Filled.DeleteSweep, "Clear conversation", tint = Hud.TextDim) }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), state = list,
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.transcript.isEmpty()) item {
                Text("Ask anything, or give a phone command. English, हिन्दी and Hinglish all work.\n\n" +
                    "• What's the weather like for a run today?\n• Open YouTube, then: find Minecraft survival videos\n" +
                    "• 10 minute ka timer lagao\n• What is on my screen?", color = Hud.TextDim, style = MaterialTheme.typography.bodyMedium)
            }
            items(state.transcript, key = { it.id }) { e -> Bubble(e) }
            if (state.partial.isNotBlank()) item { Text(state.partial, color = Hud.CyanSoft, style = MaterialTheme.typography.bodyMedium) }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f),
                placeholder = { Text("Message JARVIS…") }, maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() }),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Hud.Cyan, unfocusedBorderColor = Hud.Line, cursorColor = Hud.Cyan),
                shape = RoundedCornerShape(16.dp),
            )
            Spacer(Modifier.size(6.dp))
            if (input.isBlank()) {
                val listening = state.displayPhase == Phase.LISTENING
                IconButton(onClick = { if (listening) c.engine.cancelInteraction() else c.engine.startListening() }) {
                    Icon(if (listening) Icons.Filled.Stop else Icons.Filled.Mic, if (listening) "Stop listening" else "Speak", tint = Hud.Cyan)
                }
            } else {
                IconButton(onClick = send) { Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = Hud.Cyan) }
            }
        }
    }
}

@Composable
private fun Bubble(e: ChatEntry) {
    if (e.kind != ChatEntry.Kind.MESSAGE) {
        val color = when { e.kind == ChatEntry.Kind.NOTICE -> Hud.Warn; e.success == true -> Hud.Success; else -> Hud.Warn }
        Text((if (e.success == true) "✓ " else if (e.kind == ChatEntry.Kind.ACTION) "✗ " else "") + e.text,
            style = MaterialTheme.typography.labelMedium, color = color.copy(alpha = 0.85f), modifier = Modifier.padding(horizontal = 8.dp))
        return
    }
    val shape = RoundedCornerShape(18.dp, 18.dp, if (e.fromUser) 4.dp else 18.dp, if (e.fromUser) 18.dp else 4.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (e.fromUser) Arrangement.End else Arrangement.Start) {
        Column(
            Modifier.widthIn(max = 320.dp)
                .background(if (e.fromUser) Hud.Blue.copy(alpha = 0.22f) else Hud.PanelHi, shape)
                .border(1.dp, if (e.fromUser) Hud.Blue.copy(alpha = 0.5f) else Hud.Cyan.copy(alpha = 0.3f), shape)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(e.text, style = MaterialTheme.typography.bodyLarge, color = Hud.Text)
            Text(DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(e.time)), style = MaterialTheme.typography.labelSmall,
                color = Hud.TextDim, modifier = Modifier.align(Alignment.End))
        }
    }
}
