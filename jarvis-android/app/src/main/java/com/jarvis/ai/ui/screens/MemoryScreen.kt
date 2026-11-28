package com.jarvis.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.ai.data.MemoryRepository
import com.jarvis.ai.data.db.MemoryEntity
import com.jarvis.ai.ui.HudPage
import com.jarvis.ai.ui.LocalContainer
import com.jarvis.ai.ui.components.GlassPanel
import com.jarvis.ai.ui.components.SettingSwitch
import com.jarvis.ai.ui.theme.Hud
import kotlinx.coroutines.launch

@Composable
fun MemoryScreen(onMenu: () -> Unit) {
    val c = LocalContainer.current
    val scope = rememberCoroutineScope()
    val settings by c.settings.collectAsStateWithLifecycle()
    val memories by c.memory.memories.collectAsStateWithLifecycle(emptyList())
    val commands by c.memory.topCommands(10).collectAsStateWithLifecycle(emptyList())
    var editing by remember { mutableStateOf<MemoryEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf<String?>(null) }

    HudPage("Memory Center", onMenu, actions = {
        IconButton(onClick = { adding = true }, enabled = settings.memoryEnabled) { Icon(Icons.Filled.Add, "Add memory", tint = Hud.Cyan) }
    }) {
        item {
            GlassPanel(Modifier.fillMaxWidth(), title = "You control what JARVIS remembers") {
                Text("Memories are stored only on this phone and shared with Gemini as context so answers fit you. " +
                    "Passwords, OTPs, PINs and card numbers are always refused.", style = MaterialTheme.typography.bodySmall, color = Hud.TextDim)
                SettingSwitch("Memory", "Remember preferences you ask JARVIS to keep.", settings.memoryEnabled,
                    { v -> scope.launch { c.settingsRepo.update { it.copy(memoryEnabled = v) } } })
                SettingSwitch("Conversation history", "Keep recent conversations so follow-ups work after restarting.", settings.historyEnabled,
                    { v -> scope.launch { c.settingsRepo.update { it.copy(historyEnabled = v) }; if (!v) c.memory.clearHistory() } })
                message?.let { Text(it, color = Hud.Warn, style = MaterialTheme.typography.bodySmall) }
            }
        }
        item { Text("MEMORIES (${memories.size})", style = MaterialTheme.typography.labelSmall, color = Hud.Cyan) }
        if (memories.isEmpty()) item {
            Text("Nothing saved yet. Say \"Remember that my favourite music is lo-fi\" or tap +.", color = Hud.TextDim)
        }
        items(memories, key = { it.id }) { m ->
            GlassPanel(Modifier.fillMaxWidth(), contentPadding = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.key, style = MaterialTheme.typography.labelMedium, color = Hud.Cyan)
                        Text(m.value, style = MaterialTheme.typography.bodyLarge)
                    }
                    IconButton(onClick = { editing = m }) { Icon(Icons.Filled.Edit, "Edit ${m.key}", tint = Hud.TextDim) }
                    IconButton(onClick = { scope.launch { c.memory.delete(m.id) } }) { Icon(Icons.Filled.Delete, "Delete ${m.key}", tint = Hud.Danger) }
                }
            }
        }
        item {
            GlassPanel(Modifier.fillMaxWidth(), title = "Frequently used commands") {
                if (commands.isEmpty()) Text("No commands yet.", color = Hud.TextDim)
                commands.forEach { cmd ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(cmd.command, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text("×${cmd.count}", style = MaterialTheme.typography.labelMedium, color = Hud.Cyan)
                        IconButton(onClick = { scope.launch { c.memory.deleteCommand(cmd.command) } }) {
                            Icon(Icons.Filled.Delete, "Remove ${cmd.command}", tint = Hud.TextDim)
                        }
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { confirmClear = "history" }, Modifier.weight(1f)) { Text("Clear history", color = Hud.Warn) }
                OutlinedButton(onClick = { confirmClear = "memories" }, Modifier.weight(1f)) { Text("Clear memories", color = Hud.Danger) }
            }
        }
    }

    if (adding || editing != null) {
        MemoryDialog(
            initial = editing,
            onDismiss = { adding = false; editing = null },
            onSave = { key, value ->
                scope.launch {
                    val r = editing?.let { c.memory.edit(it, key, value) } ?: c.memory.remember(key, value, "preference")
                    message = when (r) {
                        is MemoryRepository.SaveResult.Saved -> null
                        MemoryRepository.SaveResult.RejectedSensitive -> "Not saved: that looks like a password, PIN, OTP or card number."
                        MemoryRepository.SaveResult.Invalid -> "Not saved: both fields are needed."
                    }
                    adding = false; editing = null
                }
            },
        )
    }
    confirmClear?.let { what ->
        AlertDialog(
            onDismissRequest = { confirmClear = null },
            title = { Text("Clear $what?") },
            text = { Text("This permanently deletes all saved $what on this phone.") },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        if (what == "history") { c.memory.clearHistory(); c.engine.clearTranscript() } else c.memory.clearMemories()
                        confirmClear = null
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = Hud.Danger)) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = null }) { Text("Cancel") } },
            containerColor = Hud.Panel,
        )
    }
}

@Composable
private fun MemoryDialog(initial: MemoryEntity?, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var key by remember { mutableStateOf(initial?.key.orEmpty()) }
    var value by remember { mutableStateOf(initial?.value.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New memory" else "Edit memory") },
        text = {
            Column {
                OutlinedTextField(key, { key = it }, label = { Text("What (e.g. preferred language)") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value, { value = it }, label = { Text("Value") })
                Text("Never store passwords or codes here.", style = MaterialTheme.typography.bodySmall, color = Hud.TextDim,
                    modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = { Button(onClick = { onSave(key, value) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = Hud.Panel,
    )
}
