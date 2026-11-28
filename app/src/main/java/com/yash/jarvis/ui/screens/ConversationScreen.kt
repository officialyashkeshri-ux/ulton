package com.yash.jarvis.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yash.jarvis.core.AssistantEngine
import com.yash.jarvis.core.ChatMessage
import com.yash.jarvis.core.Role
import com.yash.jarvis.ui.components.HudButton
import com.yash.jarvis.ui.components.stateColor
import com.yash.jarvis.ui.theme.J

@Composable
fun ConversationScreen(engine: AssistantEngine, onMic: () -> Unit) {
    val messages by engine.messages.collectAsStateWithLifecycle()
    val streaming by engine.streamingReply.collectAsStateWithLifecycle()
    val partial by engine.partialTranscript.collectAsStateWithLifecycle()
    val state by engine.state.collectAsStateWithLifecycle()
    val list = rememberLazyListState()

    LaunchedEffect(messages.size, streaming.length, partial) {
        val n = messages.size + (if (streaming.isNotEmpty()) 1 else 0) + (if (partial.isNotEmpty()) 1 else 0)
        if (n > 0) list.animateScrollToItem(n - 1)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("SESSION · ${messages.count { it.role == Role.USER }} TURNS", style = MaterialTheme.typography.labelSmall, color = J.Muted, modifier = Modifier.weight(1f))
            HudButton("NEW CHAT") { engine.clearSession() }
        }
        LazyColumn(
            state = list,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages, key = { it.id }) { TranscriptLine(it) }
            if (streaming.isNotEmpty()) item { TranscriptLine(ChatMessage(-1, Role.JARVIS, streaming)) }
            if (partial.isNotEmpty()) item { TranscriptLine(ChatMessage(-2, Role.USER, "$partial…")) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
            QuickInput(engine, Modifier.weight(1f))
            IconButton(onClick = onMic) { Icon(Icons.Filled.Mic, "Talk", tint = stateColor(state)) }
        }
    }
}
