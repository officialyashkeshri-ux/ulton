package com.jarvis.ai.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.ai.data.settings.JarvisSettings
import com.jarvis.ai.ui.HudPage
import com.jarvis.ai.ui.LocalContainer
import com.jarvis.ai.ui.Route
import com.jarvis.ai.ui.components.GlassPanel
import com.jarvis.ai.ui.components.KeyValueRow
import com.jarvis.ai.ui.components.SettingSlider
import com.jarvis.ai.ui.components.SettingSwitch
import com.jarvis.ai.voice.VoiceInfo
import com.jarvis.ai.ui.theme.Hud
import com.jarvis.brain.AiException
import com.jarvis.core.model.LanguageMode
import kotlinx.coroutines.launch

private val fieldColors @Composable get() = OutlinedTextFieldDefaults.colors(focusedBorderColor = Hud.Cyan, unfocusedBorderColor = Hud.Line, cursorColor = Hud.Cyan)

// =============================================================================== AI BRAIN
@Composable
fun BrainSettingsScreen(onMenu: () -> Unit) {
    val c = LocalContainer.current
    val scope = rememberCoroutineScope()
    val settings by c.settings.collectAsStateWithLifecycle()
    val key by c.geminiKey.collectAsStateWithLifecycle()
    var keyInput by remember { mutableStateOf("") }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var modelInput by remember(settings.geminiModel) { mutableStateOf(settings.geminiModel) }
    var temp by remember(settings.temperature) { mutableFloatStateOf(settings.temperature) }

    fun test() {
        testing = true
        scope.launch {
            testResult = try {
                val list = c.gemini.listModels()
                models = list
                if (list.isNotEmpty() && settings.geminiModel !in list) {
                    val pick = list.firstOrNull { it.contains("flash") && !it.contains("lite") && !it.contains("image") && !it.contains("tts") } ?: list.first()
                    c.settingsRepo.update { it.copy(geminiModel = pick) }
                    "Connected. Your key can use ${list.size} models; switched to $pick because ${settings.geminiModel} isn't available."
                } else "Connected. Gemini accepted the key (${list.size} models available)."
            } catch (e: AiException) {
                "Failed: ${e.userMessage()}."
            }
            testing = false
        }
    }

    HudPage("AI Brain Settings", onMenu) {
        item {
            GlassPanel(Modifier.fillMaxWidth(), title = "Google Gemini") {
                KeyValueRow("API key", if (key.isNullOrBlank()) "Not set" else "Saved (encrypted) ••••${key!!.takeLast(4)}",
                    if (key.isNullOrBlank()) Hud.Warn else Hud.Success)
                KeyValueRow("Model", settings.geminiModel)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(keyInput, { keyInput = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Paste Gemini API key") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), colors = fieldColors)
                Text("Get a free key at aistudio.google.com/apikey. It is encrypted with the Android Keystore, sent only to " +
                    "Google over HTTPS in a request header, and never logged.", style = MaterialTheme.typography.bodySmall, color = Hud.TextDim)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { scope.launch { c.settingsRepo.setGeminiKey(keyInput); keyInput = ""; test() } }, enabled = keyInput.length > 10,
                        colors = ButtonDefaults.buttonColors(containerColor = Hud.Cyan, contentColor = Hud.BgDeep)) { Text("Save & test") }
                    OutlinedButton(onClick = { test() }, enabled = !key.isNullOrBlank() && !testing) { Text(if (testing) "Testing…" else "Test", color = Hud.Cyan) }
                    OutlinedButton(onClick = { scope.launch { c.settingsRepo.setGeminiKey(null) } }, enabled = !key.isNullOrBlank()) { Text("Remove", color = Hud.Danger) }
                }
                testResult?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = if (it.startsWith("Connected")) Hud.Success else Hud.Warn,
                    modifier = Modifier.padding(top = 8.dp)) }
            }
        }
        item {
            GlassPanel(Modifier.fillMaxWidth(), title = "Model") {
                OutlinedTextField(modelInput, { modelInput = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Model name") }, singleLine = true, colors = fieldColors)
                OutlinedButton(onClick = { scope.launch { c.settingsRepo.update { it.copy(geminiModel = modelInput.ifBlank { it.geminiModel }) } } }) {
                    Text("Use this model", color = Hud.Cyan)
                }
                if (models.isEmpty()) Text("Tap Test to load the models your key can use.", style = MaterialTheme.typography.bodySmall, color = Hud.TextDim)
                models.take(14).forEach { m ->
                    Row(Modifier.fillMaxWidth().clickable { scope.launch { c.settingsRepo.update { it.copy(geminiModel = m) } } },
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = settings.geminiModel == m, onClick = { scope.launch { c.settingsRepo.update { it.copy(geminiModel = m) } } },
                            colors = RadioButtonDefaults.colors(selectedColor = Hud.Cyan))
                        Text(m, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        item {
            GlassPanel(Modifier.fillMaxWidth(), title = "Behaviour") {
                SettingSwitch("Instant local commands", "Recognise common phone commands on the device (faster, works offline). Questions still go to Gemini.",
                    settings.localFastPath, { v -> scope.launch { c.settingsRepo.update { it.copy(localFastPath = v) } } })
                SettingSlider("Creativity", temp, 0f..1.2f, "%.1f".format(temp), { temp = it },
                    onDone = { scope.launch { c.settingsRepo.update { it.copy(temperature = temp) } } })
                Text("JARVIS can only use its typed phone actions. It cannot run shell commands or scripts, delete files, install apps or pay for anything.",
                    style = MaterialTheme.typography.bodySmall, color = Hud.TextDim)
            }
        }
    }
}

// =============================================================================== VOICE
@Composable
fun VoiceSettingsScreen(onMenu: () -> Unit, go: (Route) -> Unit) {
    val c = LocalContainer.current
    val scope = rememberCoroutineScope()
    val settings by c.settings.collectAsStateWithLifecycle()
    val state by c.engine.state.collectAsStateWithLifecycle()
    val porcupineKey by c.porcupineKey.collectAsStateWithLifecycle()
    var voices by remember { mutableStateOf<List<VoiceInfo>>(emptyList()) }
    var rate by remember(settings.speechRate) { mutableFloatStateOf(settings.speechRate) }
    var pitch by remember(settings.pitch) { mutableFloatStateOf(settings.pitch) }
    var pvKey by remember { mutableStateOf("") }
    var showAllVoices by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (c.voice.awaitReady()) voices = c.voice.voices() }
    val update: ((JarvisSettings) -> JarvisSettings) -> Unit = { f -> scope.launch { c.settingsRepo.update(f) } }

    HudPage("Voice Settings", onMenu) {
        item {
            GlassPanel(Modifier.fillMaxWidth(), title = "Language") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LanguageMode.entries.forEach { mode ->
                        FilterChip(selected = settings.language == mode, onClick = { update { it.copy(language = mode) } },
                            label = { Text(mode.label.substringBefore(" (")) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Hud.Cyan.copy(alpha = 0.2f), selectedLabelColor = Hud.Cyan))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Recogniser: ${settings.effectiveRecognizerLocale()}" +
                    if (settings.language == LanguageMode.AUTO || settings.language == LanguageMode.HINGLISH) " with Hindi/English switching (Android 14+)" else "",
                    style = MaterialTheme.typography.bodySmall, color = Hud.TextDim)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("" to "Automatic", "en-IN" to "en-IN", "en-US" to "en-US", "hi-IN" to "hi-IN").forEach { (code, label) ->
                        FilterChip(selected = settings.recognizerLocale == code, onClick = { update { it.copy(recognizerLocale = code) } }, label = { Text(label) })
                    }
                }
            }
        }
        item {
            GlassPanel(Modifier.fillMaxWidth(), title = "JARVIS voice") {
                SettingSlider("Speaking speed", rate, 0.5f..2f, "%.2fx".format(rate), { rate = it }, onDone = { update { it.copy(speechRate = rate) } })
                SettingSlider("Pitch", pitch, 0.5f..2f, "%.2f".format(pitch), { pitch = it }, onDone = { update { it.copy(pitch = pitch) } })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { c.voice.configure(settings.voiceName, rate, pitch); c.voice.speak("Hello, I'm JARVIS. All systems are online.", flush = true) },
                        colors = ButtonDefaults.buttonColors(containerColor = Hud.Cyan, contentColor = Hud.BgDeep)) { Text("Test voice") }
                    OutlinedButton(onClick = { c.voice.speak("नमस्ते, मैं जार्विस हूँ। मैं आपकी कैसे मदद कर सकता हूँ?", flush = true) }) { Text("Test Hindi", color = Hud.Cyan) }
                }
                c.voice.initError?.let { Text(it, color = Hud.Warn, style = MaterialTheme.typography.bodySmall) }
                Spacer(Modifier.height(8.dp))
                Text("VOICES (${voices.size})", style = MaterialTheme.typography.labelSmall, color = Hud.Cyan)
                VoiceRow("System default", settings.voiceName.isBlank()) { update { it.copy(voiceName = "") } }
                (if (showAllVoices) voices else voices.take(8)).forEach { v ->
                    VoiceRow(v.label, settings.voiceName == v.name) {
                        update { it.copy(voiceName = v.name) }
                        c.voice.configure(v.name, rate, pitch)
                        c.voice.speak(if (v.locale.language == "hi") "नमस्ते, यह मेरी आवाज़ है।" else "This is how I sound.", flush = true)
                    }
                }
                if (voices.size > 8) OutlinedButton(onClick = { showAllVoices = !showAllVoices }) { Text(if (showAllVoices) "Show fewer" else "Show all voices", color = Hud.Cyan) }
            }
        }
        item {
            GlassPanel(Modifier.fillMaxWidth(), title = "Conversation") {
                SettingSwitch("Spoken acknowledgement", "Say \"Yes, I'm listening\" after the wake word.", settings.spokenAcknowledgement,
                    { v -> update { it.copy(spokenAcknowledgement = v) } })
                SettingSwitch("Continuous conversation", "Keep listening for a follow-up after each answer, so you don't repeat \"Hey Jarvis\".",
                    settings.continuousConversation, { v -> update { it.copy(continuousConversation = v) } })
            }
        }
        item {
            GlassPanel(Modifier.fillMaxWidth(), title = "Background wake word") {
                SettingSwitch("Listen for \"Hey Jarvis\"", "Runs as a foreground service with a permanent notification and Android's microphone indicator.",
                    state.backgroundListening, { v -> c.engine.setBackgroundListening(v) })
                state.wakeEngineLabel?.let { KeyValueRow("Engine in use", it, Hud.Cyan) }
                Text("ENGINE", style = MaterialTheme.typography.labelSmall, color = Hud.Cyan, modifier = Modifier.padding(top = 8.dp))
                EngineRow("Phone speech recogniser", "No key needed and understands \"Hey Jarvis, open YouTube\" in one go. Uses more battery; some phones beep when it restarts.",
                    settings.wakeEngine == JarvisSettings.WAKE_RECOGNIZER) { update { it.copy(wakeEngine = JarvisSettings.WAKE_RECOGNIZER) } }
                EngineRow("Porcupine (recommended for all-day use)", "On-device, low power, built-in \"Jarvis\" keyword. Needs a free AccessKey from console.picovoice.ai.",
                    settings.wakeEngine == JarvisSettings.WAKE_PORCUPINE) { update { it.copy(wakeEngine = JarvisSettings.WAKE_PORCUPINE) } }
                if (settings.wakeEngine == JarvisSettings.WAKE_PORCUPINE) {
                    KeyValueRow("AccessKey", if (porcupineKey.isNullOrBlank()) "Not set (using recogniser)" else "Saved (encrypted)",
                        if (porcupineKey.isNullOrBlank()) Hud.Warn else Hud.Success)
                    OutlinedTextField(pvKey, { pvKey = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Picovoice AccessKey") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), colors = fieldColors)
                    OutlinedButton(onClick = { scope.launch { c.settingsRepo.setPorcupineKey(pvKey); pvKey = "" } }, enabled = pvKey.length > 10) {
                        Text("Save AccessKey", color = Hud.Cyan)
                    }
                }
                Text("Android limits: background listening must be switched on while JARVIS is open, it can't start by itself after a reboot, " +
                    "and some phone makers stop background services to save battery. If it stops, exclude JARVIS from battery optimisation in Permissions.",
                    style = MaterialTheme.typography.bodySmall, color = Hud.TextDim, modifier = Modifier.padding(top = 8.dp))
                OutlinedButton(onClick = { go(Route.PERMISSIONS) }) { Text("Open Permissions", color = Hud.Cyan) }
            }
        }
    }
}

@Composable
private fun VoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick, colors = RadioButtonDefaults.colors(selectedColor = Hud.Cyan))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun EngineRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        RadioButton(selected = selected, onClick = onClick, colors = RadioButtonDefaults.colors(selectedColor = Hud.Cyan))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Hud.TextDim)
        }
    }
}
