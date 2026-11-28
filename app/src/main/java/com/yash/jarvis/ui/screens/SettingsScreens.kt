package com.yash.jarvis.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yash.jarvis.AppContainer
import com.yash.jarvis.memory.MemoryEntity
import com.yash.jarvis.settings.VoiceLanguage
import com.yash.jarvis.ui.components.HudButton
import com.yash.jarvis.ui.components.HudPanel
import com.yash.jarvis.ui.components.ToggleRow
import com.yash.jarvis.ui.theme.J
import kotlinx.coroutines.launch

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(focusedBorderColor = J.Cyan, unfocusedBorderColor = J.Line)

// ======================= MEMORY CENTER =======================
@Composable
fun MemoryScreen(c: AppContainer) {
    val settings by c.engine.settings.collectAsStateWithLifecycle()
    val memories by c.memory.memories.collectAsStateWithLifecycle(emptyList())
    val history by c.memory.messages.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var newFact by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<MemoryEntity?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        HudPanel(title = "Controls") {
            ToggleRow("Memory", "Remember preferences you approve", settings.memoryEnabled) { v -> scope.launch { c.settings.setMemoryEnabled(v) } }
            ToggleRow("Conversation history", "Keep chats on this phone for context", settings.historyEnabled) { v -> scope.launch { c.settings.setHistoryEnabled(v) } }
            Text("Passwords, OTPs, PINs and card numbers are always blocked.", color = J.Muted, style = MaterialTheme.typography.bodyMedium)
        }
        HudPanel(title = "Add a memory") {
            OutlinedTextField(newFact, { newFact = it }, Modifier.fillMaxWidth(), placeholder = { Text("e.g. I prefer Hinglish replies") }, colors = fieldColors())
            Spacer(Modifier.height(8.dp))
            HudButton("SAVE MEMORY") {
                scope.launch {
                    feedback = if (c.memory.remember("preference", newFact)) { newFact = ""; "Saved." } else "Not saved — empty or looks like a secret."
                }
            }
            if (feedback.isNotEmpty()) Text(feedback, color = J.Muted)
        }
        HudPanel(title = "Memories (${memories.size})") {
            if (memories.isEmpty()) Text("No memories yet.", color = J.Muted)
            memories.forEach { m ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(m.content, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    IconButton(onClick = { editing = m }) { Icon(Icons.Filled.Edit, "Edit", tint = J.Cyan) }
                    IconButton(onClick = { scope.launch { c.memory.deleteMemory(m.id) } }) { Icon(Icons.Filled.Delete, "Delete", tint = J.Red) }
                }
            }
            if (memories.isNotEmpty()) HudButton("DELETE ALL MEMORIES", color = J.Red) { scope.launch { c.memory.clearMemories() } }
        }
        HudPanel(title = "Conversation history (${history.size} messages)") {
            history.takeLast(8).forEach {
                Text("${if (it.role == "user") "You" else "Jarvis"}: ${it.text}", style = MaterialTheme.typography.bodyMedium, maxLines = 2)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudButton("CLEAR HISTORY", color = J.Red) { scope.launch { c.memory.clearHistory(); c.engine.clearSession() } }
                HudButton("RESET COMMAND STATS") { scope.launch { c.memory.clearCommandStats() } }
            }
        }
    }

    editing?.let { m ->
        var text by remember(m.id) { mutableStateOf(m.content) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Edit memory") },
            text = { OutlinedTextField(text, { text = it }, colors = fieldColors()) },
            confirmButton = { TextButton(onClick = { scope.launch { c.memory.updateMemory(m, text); editing = null } }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
}

// ======================= AI BRAIN =======================
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrainScreen(c: AppContainer, onOpenUrl: (String) -> Unit) {
    val settings by c.engine.settings.collectAsStateWithLifecycle()
    val hasKey by c.keys.hasKey.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf("") }
    var model by remember(settings.model) { mutableStateOf(settings.model) }
    var test by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        HudPanel(title = "Provider") {
            Text("Google Gemini (REST, streaming, function calling)", style = MaterialTheme.typography.bodyLarge)
            Text("The brain only chooses from JARVIS's fixed list of phone tools. It can never run code on your phone.", color = J.Muted, style = MaterialTheme.typography.bodyMedium)
        }
        HudPanel(title = "API key") {
            Text(if (hasKey) "Saved: ${c.keys.maskedKey()} (encrypted on device)" else "No key saved", color = if (hasKey) J.Green else J.Amber)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                key, { key = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Paste Gemini API key") },
                visualTransformation = PasswordVisualTransformation(), colors = fieldColors()
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudButton("SAVE KEY") { if (key.isNotBlank()) { c.keys.setGeminiKey(key); key = ""; test = "Key saved." } }
                if (hasKey) HudButton("REMOVE", color = J.Red) { c.keys.clearGeminiKey(); test = "Key removed." }
                HudButton("GET FREE KEY") { onOpenUrl("https://aistudio.google.com/apikey") }
            }
        }
        HudPanel(title = "Model") {
            OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), singleLine = true, colors = fieldColors())
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.5-pro").forEach { m ->
                    FilterChip(
                        selected = settings.model == m, onClick = { model = m; scope.launch { c.settings.setModel(m) } },
                        label = { Text(m) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = J.Cyan.copy(alpha = 0.25f))
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudButton("SAVE MODEL") { scope.launch { c.settings.setModel(model) } }
                HudButton("TEST CONNECTION") { test = "Testing…"; scope.launch { test = c.engine.testBrain() } }
            }
            if (test.isNotEmpty()) Text(test, color = J.Muted, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

// ======================= VOICE =======================
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceScreen(c: AppContainer, onToggleWake: (Boolean) -> Unit) {
    val settings by c.engine.settings.collectAsStateWithLifecycle()
    val voices by c.speechOut.voices.collectAsStateWithLifecycle()
    val wake by c.engine.wakeMode.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var rate by remember(settings.speechRate) { mutableStateOf(settings.speechRate) }
    var pitch by remember(settings.pitch) { mutableStateOf(settings.pitch) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        HudPanel(title = "Recognition language") {
            VoiceLanguage.entries.forEach { l ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = settings.language == l, onClick = { scope.launch { c.settings.setLanguage(l) } })
                    Text("${l.label}  (${l.tag})")
                }
            }
            Text("Hinglish uses the en-IN recogniser, which handles mixed Hindi-English best. Hindi returns Devanagari.", color = J.Muted, style = MaterialTheme.typography.bodyMedium)
        }
        HudPanel(title = "Speaking") {
            Text("Speed ${"%.2f".format(rate)}x")
            Slider(rate, { rate = it }, valueRange = 0.5f..2f, onValueChangeFinished = { scope.launch { c.settings.setSpeechRate(rate) } })
            Text("Pitch ${"%.2f".format(pitch)}")
            Slider(pitch, { pitch = it }, valueRange = 0.5f..2f, onValueChangeFinished = { scope.launch { c.settings.setPitch(pitch) } })
            HudButton("TEST VOICE") { c.speechOut.speak("Hello Yash, JARVIS online. Main aapki kya madad kar sakta hoon?", rate, pitch, settings.voiceName) }
        }
        HudPanel(title = "Voice (${voices.size} available)") {
            if (voices.isEmpty()) Text("No voices found yet. Install voice data in Android's Text-to-speech settings.", color = J.Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = settings.voiceName.isBlank(), onClick = { scope.launch { c.settings.setVoice("") } }, label = { Text("Automatic") })
                voices.take(40).forEach { v ->
                    FilterChip(
                        selected = settings.voiceName == v.name,
                        onClick = { scope.launch { c.settings.setVoice(v.name) }; c.speechOut.speak("This is my voice.", rate, pitch, v.name) },
                        label = { Text(v.label) }
                    )
                }
            }
            HudButton("REFRESH VOICES") { c.speechOut.refreshVoices() }
        }
        HudPanel(title = "Hands-free") {
            ToggleRow("Hey Jarvis wake word", "Background listening with a persistent notification. Uses more battery.", wake) { onToggleWake(it) }
            ToggleRow("Keep listening after replies", "Continue the conversation without tapping", settings.autoListenAfterReply) { v -> scope.launch { c.settings.setAutoListen(v) } }
            Text(
                "Wake word uses Android's speech recogniser in a loop, so some phones play a short beep each cycle. Interrupt JARVIS any time by tapping the core or mic.",
                color = J.Muted, style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}
