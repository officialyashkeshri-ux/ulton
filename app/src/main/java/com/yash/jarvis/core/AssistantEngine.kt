package com.yash.jarvis.core

import android.content.Context
import com.yash.jarvis.automation.JarvisAccessibilityService
import com.yash.jarvis.brain.AiException
import com.yash.jarvis.brain.AiProvider
import com.yash.jarvis.brain.JarvisTools
import com.yash.jarvis.memory.MemoryRepository
import com.yash.jarvis.router.ActionResult
import com.yash.jarvis.router.Command
import com.yash.jarvis.router.CommandRouter
import com.yash.jarvis.router.LocalIntentParser
import com.yash.jarvis.router.ure
import com.yash.jarvis.screen.ScreenCaptureService
import com.yash.jarvis.settings.JarvisSettings
import com.yash.jarvis.settings.SecureKeyStore
import com.yash.jarvis.settings.SettingsRepository
import com.yash.jarvis.voice.SpeechInput
import com.yash.jarvis.voice.SpeechOutput
import com.yash.jarvis.voice.WakeWordService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class JarvisState { IDLE, LISTENING, THINKING, SPEAKING }
enum class Role { USER, JARVIS, ACTION, SYSTEM }

data class ChatMessage(val id: Long, val role: Role, val text: String, val success: Boolean = true)
data class PendingConfirmation(val command: Command, val prompt: String)

private enum class ListenMode { COMMAND, WAKE, CONFIRM }

/**
 * The JARVIS pipeline: listen → speech-to-text → understand → pick capability →
 * check permission → execute → verify → speak. The AI brain only ever *requests* typed
 * commands; this engine decides whether and how they run.
 */
class AssistantEngine(
    private val app: Context,
    private val settingsRepo: SettingsRepository,
    private val keys: SecureKeyStore,
    private val memory: MemoryRepository,
    private val router: CommandRouter,
    private val provider: AiProvider,
    private val speechIn: SpeechInput,
    val speechOut: SpeechOutput,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ids = AtomicLong(1)

    val settings: StateFlow<JarvisSettings> =
        settingsRepo.settings.stateIn(scope, SharingStarted.Eagerly, JarvisSettings())

    private val _state = MutableStateFlow(JarvisState.IDLE)
    val state: StateFlow<JarvisState> = _state
    private val _partial = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partial
    private val _streaming = MutableStateFlow("")
    val streamingReply: StateFlow<String> = _streaming
    private val _rms = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _rms
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages
    private val _pending = MutableStateFlow<PendingConfirmation?>(null)
    val pending: StateFlow<PendingConfirmation?> = _pending
    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status
    private val _wakeMode = MutableStateFlow(false)
    val wakeMode: StateFlow<Boolean> = _wakeMode
    val hasApiKey: StateFlow<Boolean> = keys.hasKey

    private val history = ArrayDeque<JSONObject>()
    private var lastApp: String? = null
    private var currentJob: Job? = null
    private var confirmDeferred: CompletableDeferred<Boolean>? = null
    private var listenMode = ListenMode.COMMAND

    private val wakeRegex = ure("""\b(hey|hi|ok|okay|hello|he)?\s*(jarvis|jarvas|jervis|javis|jarwis|जार्विस|जारविस|जरविस)\b""", RegexOption.IGNORE_CASE)

    init {
        scope.launch { seedHistory() }
    }

    // ===================== public API =====================

    /** Mic button: interrupts speech, toggles listening. */
    fun onMicPressed() {
        when (_state.value) {
            JarvisState.SPEAKING -> { speechOut.stop(); listen(ListenMode.COMMAND) }
            JarvisState.LISTENING -> speechIn.stop()
            JarvisState.THINKING -> { currentJob?.cancel(); _streaming.value = ""; listen(ListenMode.COMMAND) }
            JarvisState.IDLE -> { speechIn.cancel(); listen(ListenMode.COMMAND) }
        }
    }

    /** Typed input. [speak] = true makes JARVIS answer aloud (used by Screen Assistant shortcuts). */
    fun submitText(text: String, speak: Boolean = false) = handleInput(text, fromVoice = speak)

    /** Quick actions from the Automation Center run the typed command directly (no AI round trip). */
    fun execute(cmd: Command) {
        addMessage(Role.USER, label(cmd))
        currentJob?.cancel()
        currentJob = scope.launch { process(label(cmd), cmd, fromVoice = false) }
    }

    /** Lightweight Gemini connectivity check for the AI Brain screen. */
    suspend fun testBrain(): String = try {
        val t = provider.generate("Reply with exactly: JARVIS online.", JSONArray().put(provider.userText("ping")), null) {}
        "Connected to ${settings.value.model}: ${t.text.ifBlank { "(empty reply)" }}"
    } catch (e: AiException) {
        "Failed: ${e.message}"
    }

    fun confirm(yes: Boolean) {
        confirmDeferred?.complete(yes)
        _pending.value = null
        if (listenMode == ListenMode.CONFIRM) speechIn.cancel()
    }

    /** Soft stop: stop talking and cancel the current task. */
    fun stopCurrent() {
        currentJob?.cancel()
        speechOut.stop()
        confirmDeferred?.complete(false)
        _pending.value = null
        _streaming.value = ""
        _partial.value = ""
        _state.value = JarvisState.IDLE
        resumeWakeIfNeeded()
    }

    /** Emergency stop: halts everything — speech, listening, automation, background mic and screen sharing. */
    fun emergencyStop() {
        _wakeMode.value = false
        currentJob?.cancel()
        speechOut.stop()
        speechIn.cancel()
        confirmDeferred?.complete(false)
        _pending.value = null
        _streaming.value = ""
        _partial.value = ""
        _rms.value = 0f
        _state.value = JarvisState.IDLE
        WakeWordService.stop(app)
        ScreenCaptureService.stop(app)
        addMessage(Role.SYSTEM, "Emergency stop: listening, speaking, screen sharing and all automation halted.")
    }

    fun setWakeMode(on: Boolean) {
        if (_wakeMode.value == on) return
        _wakeMode.value = on
        if (on) resumeWakeIfNeeded()
        else if (listenMode == ListenMode.WAKE) { speechIn.cancel(); _rms.value = 0f }
    }

    fun reportStatus(msg: String) {
        _status.value = msg
        addMessage(Role.SYSTEM, msg)
    }

    fun clearSession() {
        _messages.value = emptyList()
        history.clear()
        lastApp = null
    }

    // ===================== listening =====================

    private fun listen(mode: ListenMode) {
        listenMode = mode
        if (mode != ListenMode.WAKE) _state.value = JarvisState.LISTENING
        _partial.value = ""
        val s = settings.value
        speechIn.start(s.language.tag, object : SpeechInput.Listener {
            override fun onPartial(text: String) { if (mode != ListenMode.WAKE) _partial.value = text }
            override fun onRms(level: Float) { _rms.value = level }
            override fun onFinal(text: String) {
                _rms.value = 0f
                _partial.value = ""
                if (mode == ListenMode.WAKE) onWakeResult(text) else {
                    _state.value = JarvisState.IDLE
                    handleInput(text, fromVoice = true)
                }
            }
            override fun onError(code: Int, message: String) {
                _rms.value = 0f
                _partial.value = ""
                when (mode) {
                    ListenMode.WAKE -> scope.launch {
                        delay(if (SpeechInput.isSilence(code)) 250 else 1500)
                        resumeWakeIfNeeded()
                    }
                    ListenMode.CONFIRM -> _state.value = JarvisState.IDLE // dialog stays open
                    ListenMode.COMMAND -> {
                        _state.value = JarvisState.IDLE
                        _status.value = message
                        if (!SpeechInput.isSilence(code)) addMessage(Role.SYSTEM, message, success = false)
                        resumeWakeIfNeeded()
                    }
                }
            }
        })
    }

    private fun onWakeResult(text: String) {
        val m = wakeRegex.find(text)
        if (m == null) { resumeWakeIfNeeded(); return }
        val rest = text.substring(m.range.last + 1).trim().trimStart(',', '.', ' ')
        if (rest.length > 1) {
            handleInput(rest, fromVoice = true)
        } else {
            addMessage(Role.USER, "Hey Jarvis")
            speak("Yes, I'm listening.") { listen(ListenMode.COMMAND) }
        }
    }

    private fun resumeWakeIfNeeded() {
        if (!_wakeMode.value) return
        scope.launch {
            delay(350)
            if (_wakeMode.value && _state.value == JarvisState.IDLE && !speechIn.isListening && _pending.value == null) {
                listen(ListenMode.WAKE)
            }
        }
    }

    // ===================== understanding & execution =====================

    private fun handleInput(raw: String, fromVoice: Boolean) {
        val text = raw.trim()
        if (text.isEmpty()) return

        _pending.value?.let {
            when {
                isYes(text) -> confirm(true)
                isNo(text) -> confirm(false)
                else -> if (fromVoice) speak("Please say yes or no.") { listen(ListenMode.CONFIRM) }
            }
            return
        }

        val local = LocalIntentParser.parse(text, LocalIntentParser.Context(lastApp))
        if (local == Command.Stop) {
            addMessage(Role.USER, text)
            stopCurrent()
            return
        }

        addMessage(Role.USER, text)
        currentJob?.cancel()
        currentJob = scope.launch { process(text, local, fromVoice) }
    }

    private suspend fun process(text: String, local: Command?, fromVoice: Boolean) {
        _state.value = JarvisState.THINKING
        val s = settings.value
        if (s.historyEnabled) memory.logMessage("user", text)

        val reply: String = try {
            if (local != null) {
                val r = runCommand(local, fromVoice)
                remember(text, r.message)
                r.message
            } else if (!keys.hasKey.value) {
                "My Gemini brain isn't connected yet, so I can only do direct phone commands like \"open YouTube\" or \"torch on\". Add your free API key in AI Brain settings to chat with me."
            } else {
                runAi(text, fromVoice)
            }
        } catch (e: CancellationException) {
            _streaming.value = ""
            throw e
        } catch (e: AiException) {
            e.message ?: "My AI brain had a problem."
        } catch (e: Exception) {
            "Something went wrong: ${e.message ?: e.javaClass.simpleName}. Please try again."
        }

        _streaming.value = ""
        addMessage(Role.JARVIS, reply)
        if (s.historyEnabled) memory.logMessage("jarvis", reply)
        respond(reply, fromVoice)
    }

    private suspend fun runCommand(cmd: Command, fromVoice: Boolean): ActionResult {
        if (cmd.requiresConfirmation) {
            val ok = askConfirmation(cmd, fromVoice)
            if (!ok) {
                addMessage(Role.ACTION, "Cancelled: ${label(cmd)}", success = false)
                return ActionResult(false, "Okay, cancelled. Nothing was sent.")
            }
            _state.value = JarvisState.THINKING
        }
        val result = try {
            router.execute(cmd)
        } catch (e: SecurityException) {
            ActionResult(false, "Android denied a permission for that action. Check the Permissions screen.")
        } catch (e: AiException) {
            ActionResult(false, e.message ?: "The AI couldn't analyse that.")
        }
        addMessage(Role.ACTION, label(cmd), success = result.success)
        (result.data["app"] as? String)?.let { lastApp = it.lowercase() }
        if (settings.value.memoryEnabled) memory.countCommand(cmd.id)
        return result
    }

    private suspend fun askConfirmation(cmd: Command, fromVoice: Boolean): Boolean {
        val prompt = when (cmd) {
            is Command.WhatsAppMessage -> "Shall I prepare this WhatsApp message to ${cmd.contact}: \"${cmd.message}\"? Say yes or no."
            else -> "Should I go ahead with ${label(cmd)}?"
        }
        val d = CompletableDeferred<Boolean>()
        confirmDeferred = d
        _pending.value = PendingConfirmation(cmd, prompt)
        addMessage(Role.JARVIS, prompt)
        if (fromVoice || _wakeMode.value) speak(prompt) { if (_pending.value != null) listen(ListenMode.CONFIRM) }
        else _state.value = JarvisState.IDLE
        val answer = withTimeoutOrNull(45_000) { d.await() } ?: false
        _pending.value = null
        confirmDeferred = null
        return answer
    }

    private suspend fun runAi(text: String, fromVoice: Boolean): String {
        val system = buildSystemPrompt()
        val contents = JSONArray()
        history.forEach { contents.put(it) }
        contents.put(provider.userText(text))

        var finalText = ""
        for (step in 0 until MAX_TOOL_STEPS) {
            val turn = provider.generate(system, contents, JarvisTools.declarations) { partial ->
                _streaming.value = partial
            }
            contents.put(turn.modelContent)
            if (turn.toolCalls.isEmpty()) { finalText = turn.text; break }

            val results = mutableListOf<Pair<String, JSONObject>>()
            for (call in turn.toolCalls) {
                val cmd = JarvisTools.toCommand(call)
                val res = if (cmd == null) ActionResult(false, "Tool '${call.name}' is not available or had invalid arguments.")
                else runCommand(cmd, fromVoice)
                val json = JSONObject().put("success", res.success).put("result", res.message)
                res.data.forEach { (k, v) -> json.put(k, JSONObject.wrap(v)) }
                results += call.name to json
            }
            contents.put(provider.toolResults(results))
            if (step == MAX_TOOL_STEPS - 1) finalText = results.lastOrNull()?.second?.optString("result").orEmpty()
            _state.value = JarvisState.THINKING
        }
        val answer = finalText.ifBlank { "Done." }
        remember(text, answer)
        return answer
    }

    private fun remember(userText: String, reply: String) {
        history.addLast(provider.userText(userText))
        history.addLast(provider.modelText(reply))
        while (history.size > MAX_HISTORY) { history.removeFirst(); history.removeFirst() }
    }

    private suspend fun seedHistory() {
        if (!settings.value.historyEnabled) return
        val past = runCatching { memory.recentMessages(12) }.getOrDefault(emptyList())
        var expectUser = true
        for (m in past) {
            val isUser = m.role == "user"
            if (isUser != expectUser) continue
            history.addLast(if (isUser) provider.userText(m.text) else provider.modelText(m.text))
            expectUser = !expectUser
        }
        if (!expectUser) history.removeLastOrNull() // must end on a model turn
    }

    private suspend fun buildSystemPrompt(): String {
        val s = settings.value
        val mems = if (s.memoryEnabled) runCatching { memory.recentMemories(25) }.getOrDefault(emptyList()) else emptyList()
        val now = SimpleDateFormat("EEEE d MMMM yyyy, h:mm a", Locale.ENGLISH).format(Date())
        return buildString {
            appendLine("You are ${s.assistantName}, the user's personal AI assistant living on their Android phone, inspired by J.A.R.V.I.S.")
            appendLine("Personality: intelligent, professional, warm, natural and fast. Talk like a capable human assistant, never like a robotic command system.")
            appendLine("Your replies are spoken aloud: usually 1-3 short sentences. No markdown, no emojis, no bullet lists unless asked.")
            appendLine("Language: mirror the user. Hindi in Devanagari -> reply in Hindi (Devanagari). Hinglish in Roman letters -> reply in natural Hinglish (Roman letters). English -> English.")
            appendLine("Phone control: use the provided tools for anything on the phone. Only say an action happened if its tool result has success=true. If it failed, explain simply and suggest a safe alternative.")
            appendLine("Understand follow-ups from context (e.g. after opening YouTube, 'find Minecraft survival videos' means a YouTube search; 'actually open Chrome instead' means open Chrome).")
            appendLine("You can only act through the listed tools. Never output code, scripts or shell commands for the phone to run.")
            appendLine("Messages are only drafted after the user confirms; the user taps Send. Never claim a message was sent.")
            appendLine("Never ask for, repeat, or remember passwords, OTPs, PINs or card numbers.")
            appendLine("Use the remember tool only when the user explicitly asks you to remember something.")
            appendLine()
            appendLine("Current time: $now")
            lastApp?.let { appendLine("Last app opened by you: $it") }
            appendLine("Phone Control (accessibility) enabled: ${JarvisAccessibilityService.instance != null}")
            appendLine("Screen sharing active: ${ScreenCaptureService.instance != null}")
            appendLine("Preferred language: ${s.language.label}")
            if (mems.isNotEmpty()) {
                appendLine("Things the user asked you to remember:")
                mems.forEach { appendLine("- ${it.content}") }
            }
        }
    }

    // ===================== speaking =====================

    private fun respond(reply: String, fromVoice: Boolean) {
        if (fromVoice || _wakeMode.value) {
            speak(reply) {
                if (settings.value.autoListenAfterReply && fromVoice && !_wakeMode.value) listen(ListenMode.COMMAND)
                else resumeWakeIfNeeded()
            }
        } else {
            _state.value = JarvisState.IDLE
        }
    }

    private fun speak(text: String, then: () -> Unit = {}) {
        val s = settings.value
        _state.value = JarvisState.SPEAKING
        speechOut.speak(text, s.speechRate, s.pitch, s.voiceName) {
            scope.launch {
                if (_state.value == JarvisState.SPEAKING) _state.value = JarvisState.IDLE
                then()
            }
        }
    }

    // ===================== helpers =====================

    private fun addMessage(role: Role, text: String, success: Boolean = true) {
        _messages.value = (_messages.value + ChatMessage(ids.getAndIncrement(), role, text, success)).takeLast(200)
    }

    private fun label(cmd: Command): String = when (cmd) {
        is Command.OpenApp -> "Open ${cmd.appName}"
        is Command.YouTubeSearch -> "YouTube search: ${cmd.query}"
        is Command.WebSearch -> "Web search: ${cmd.query}"
        is Command.OpenUrl -> "Open ${cmd.url}"
        is Command.Flashlight -> "Flashlight ${if (cmd.on) "on" else "off"}"
        is Command.Volume -> "Volume ${cmd.action.name.lowercase()}" + (cmd.percent?.let { " $it%" } ?: "")
        is Command.Media -> "Media ${cmd.action.name.lowercase()}"
        is Command.SetAlarm -> "Alarm %02d:%02d".format(cmd.hour, cmd.minute)
        is Command.SetTimer -> "Timer ${cmd.seconds}s"
        Command.Battery -> "Battery status"
        Command.Time -> "Current time"
        is Command.OpenSettings -> "${cmd.panel.name.lowercase()} settings"
        is Command.Navigate -> cmd.action.name.lowercase().replace('_', ' ')
        is Command.FindContact -> "Find contact ${cmd.name}"
        is Command.WhatsAppMessage -> "WhatsApp draft to ${cmd.contact}"
        is Command.DescribeScreen -> "Look at screen"
        Command.ReadScreenText -> "Read screen text"
        is Command.ClickText -> "Tap \"${cmd.text}\""
        is Command.Scroll -> if (cmd.forward) "Scroll down" else "Scroll up"
        is Command.Remember -> "Remember"
        Command.Stop -> "Stop"
    }

    companion object {
        private const val MAX_TOOL_STEPS = 5
        private const val MAX_HISTORY = 20

        private val yesRe = ure("""^(yes|yeah|yep|yup|sure|ok|okay|confirm|do it|go ahead|send|haan|haa|ha|han|ji|ji haan|bilkul|theek hai|thik hai|kar do|हाँ|हां|जी|ठीक है)\b.*""", RegexOption.IGNORE_CASE)
        private val noRe = ure("""^(no|nope|nah|cancel|don'?t|stop|nahi|nahin|mat|mat karo|रहने दो|नहीं|ना|rehne do)\b.*""", RegexOption.IGNORE_CASE)
        fun isYes(t: String) = yesRe.matches(t.trim().lowercase())
        fun isNo(t: String) = noRe.matches(t.trim().lowercase())
    }
}
