package com.jarvis.ai.engine

import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.jarvis.ai.AppContainer
import com.jarvis.ai.data.settings.JarvisSettings
import com.jarvis.ai.screen.ScreenCaptureManager
import com.jarvis.ai.service.JarvisListeningService
import com.jarvis.ai.voice.HeardResult
import com.jarvis.ai.voice.PorcupineWakeWordEngine
import com.jarvis.ai.voice.RecognizerWakeWordEngine
import com.jarvis.ai.voice.WakeWordEngine
import com.jarvis.brain.AgentEvent
import com.jarvis.brain.AgentOutcome
import com.jarvis.core.intent.LocalIntentParser
import com.jarvis.core.model.Capability
import com.jarvis.core.model.LanguageMode
import com.jarvis.core.model.ToolCall
import com.jarvis.core.safety.LanguageDetector
import com.jarvis.core.safety.Phrases
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

enum class Phase { IDLE, STANDBY, LISTENING, THINKING, SPEAKING }

enum class BrainStatus { NOT_CONFIGURED, READY, OFFLINE }

data class ChatEntry(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val kind: Kind = Kind.MESSAGE,
    val success: Boolean? = null,
    val time: Long = System.currentTimeMillis(),
) {
    enum class Kind { MESSAGE, ACTION, NOTICE }
}

data class EngineState(
    val phase: Phase = Phase.IDLE,
    val speaking: Boolean = false,
    val partial: String = "",
    val micLevel: Float = 0f,
    val speechLevel: Float = 0f,
    val transcript: List<ChatEntry> = emptyList(),
    val pendingConfirmation: String? = null,
    val permissionHint: Capability? = null,
    val notice: String? = null,
    val brain: BrainStatus = BrainStatus.NOT_CONFIGURED,
    val brainNote: String? = null,
    val backgroundListening: Boolean = false,
    val wakeEngineLabel: String? = null,
    val lastAction: String? = null,
) {
    val displayPhase: Phase get() = if (speaking) Phase.SPEAKING else phase
    val level: Float get() = if (speaking) speechLevel else micLevel
}

/**
 * Drives one conversation turn at a time: listen -> transcribe -> orchestrate -> speak,
 * then optionally keeps listening for a follow-up. Also owns the wake-word standby and the
 * emergency stop.
 */
class JarvisEngine(private val c: AppContainer) {
    private val scope = c.appScope
    private val _state = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private var interaction: Job? = null
    private var wake: WakeWordEngine? = null
    private var wakeKind: String? = null
    @Volatile private var serviceRunning = false
    private val ids = AtomicLong()

    init {
        scope.launch {
            c.geminiKey.collect { key ->
                _state.update { it.copy(brain = if (key.isNullOrBlank()) BrainStatus.NOT_CONFIGURED else BrainStatus.READY, brainNote = null) }
            }
        }
        scope.launch { c.voice.speaking.collect { v -> _state.update { it.copy(speaking = v) } } }
        scope.launch { c.voice.level.collect { v -> _state.update { it.copy(speechLevel = v) } } }
        scope.launch {
            c.settings.collect { s ->
                if (c.voice.awaitReady()) c.voice.configure(s.voiceName, s.speechRate, s.pitch)
                if (!s.wakeWordEnabled && serviceRunning) JarvisListeningService.stop(c.app)
            }
        }
        scope.launch {
            // Restore recent conversation so follow-ups still make sense after a restart.
            val s = c.settingsRepo.current()
            if (s.historyEnabled) {
                val recent = withContext(Dispatchers.IO) { c.memory.recentForContext(12) }
                c.orchestrator.restore(recent.map { (it.role == "user") to it.text })
                _state.update { st -> st.copy(transcript = recent.map { ChatEntry(ids.incrementAndGet(), it.role == "user", it.text, time = it.timestamp) }) }
            }
        }
    }

    private val settings: JarvisSettings get() = c.settings.value

    private fun micGranted() = ContextCompat.checkSelfPermission(c.app, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    // ------------------------------------------------------------------ public controls
    /** Tap on the core / mic button, "Talk now" in the notification, or the wake word. */
    fun startListening(fromWake: Boolean = false, command: String? = null) {
        c.voice.stop()
        launchInteraction { voiceTurn(fromWake, command) }
    }

    /**
     * Only one interaction runs at a time. Cleanup (idle state, resuming the wake word) runs only
     * for the interaction that is still current, so a cancelled turn never restarts the microphone
     * underneath a new one.
     */
    private fun launchInteraction(block: suspend () -> Unit) {
        interaction?.cancel()
        lateinit var job: Job
        job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                block()
            } finally {
                if (interaction === job) {
                    interaction = null
                    _state.update { it.copy(phase = Phase.IDLE, partial = "", micLevel = 0f) }
                    resumeStandby()
                }
            }
        }
        interaction = job
        job.start()
    }

    /** Typed message from the conversation screen. */
    fun submitText(text: String) {
        if (text.isBlank()) return
        c.voice.stop()
        launchInteraction {
            pauseWake()
            process(text.trim())
            c.voice.awaitIdle()
        }
    }

    /** Runs a tool from a UI button (Automation Center). Same safety checks as voice. */
    fun runTool(call: ToolCall) {
        launchInteraction {
            pauseWake()
            _state.update { it.copy(phase = Phase.THINKING) }
            val outcome = c.orchestrator.runDirect(call.copy(source = ToolCall.Source.USER_UI)) { handleEvent(it) }
            addEntry(false, outcome.reply)
            _state.update { it.copy(pendingConfirmation = c.orchestrator.pending?.prompt) }
            c.voice.awaitIdle()
        }
    }

    fun confirm(yes: Boolean) = submitText(if (yes) "yes" else "no")

    /** Stops JARVIS mid-sentence and listens again (voice interruption). */
    fun interrupt() {
        c.voice.stop()
        startListening()
    }

    fun stopSpeaking() {
        c.voice.stop()
    }

    /** Cancels the current listen/think turn (tap the core again). */
    fun cancelInteraction() {
        c.voice.stop()
        c.speech.cancel()
        interaction?.cancel()
    }

    /** EMERGENCY STOP: halts speech, listening, pending actions, background listening and screen capture. */
    fun emergencyStop() {
        val running = interaction
        interaction = null
        running?.cancel()
        c.voice.stop()
        c.speech.cancel()
        c.orchestrator.cancelPending()
        stopWake()
        if (serviceRunning || settings.wakeWordEnabled) setBackgroundListening(false)
        ScreenCaptureManager.release(c.app)
        _state.update {
            it.copy(phase = Phase.IDLE, partial = "", micLevel = 0f, pendingConfirmation = null,
                notice = "Emergency stop: JARVIS stopped listening, speaking, background listening, screen capture and all pending actions.")
        }
        addEntry(false, "Emergency stop activated. Everything is stopped.", ChatEntry.Kind.NOTICE)
    }

    fun clearTranscript() {
        c.orchestrator.resetConversation()
        _state.update { it.copy(transcript = emptyList(), pendingConfirmation = null) }
    }

    fun dismissNotice() = _state.update { it.copy(notice = null, permissionHint = null) }

    // ------------------------------------------------------------------ background mode
    /** Must be called from the visible app: Android only allows starting a microphone service from the foreground. */
    fun setBackgroundListening(enabled: Boolean, fromService: Boolean = false) {
        scope.launch { c.settingsRepo.update { it.copy(wakeWordEnabled = enabled) } }
        if (enabled) {
            if (!micGranted()) {
                _state.update { it.copy(permissionHint = Capability.MICROPHONE, notice = "Allow the microphone first so JARVIS can hear \"Hey Jarvis\".") }
                return
            }
            runCatching { JarvisListeningService.start(c.app) }.onFailure { reportBackgroundRestriction(it.message) }
        } else {
            stopWake()
            if (!fromService) JarvisListeningService.stop(c.app)
        }
    }

    fun onServiceRunning(running: Boolean) {
        serviceRunning = running
        _state.update { it.copy(backgroundListening = running) }
        if (running) resumeStandby() else { stopWake(); if (_state.value.phase == Phase.STANDBY) _state.update { it.copy(phase = Phase.IDLE) } }
    }

    fun reportBackgroundRestriction(detail: String?) {
        _state.update {
            it.copy(notice = "Android blocked background listening from starting (${detail ?: "background start not allowed"}). " +
                "Open JARVIS and turn background listening on again while the app is on screen.")
        }
    }

    private fun stopWake() {
        wake?.release(); wake = null; wakeKind = null
        _state.update { it.copy(wakeEngineLabel = null) }
    }

    private fun pauseWake() { wake?.stop() }

    private fun resumeStandby() {
        if (!serviceRunning || !settings.wakeWordEnabled || interaction != null) {
            if (!serviceRunning && _state.value.phase == Phase.STANDBY) _state.update { it.copy(phase = Phase.IDLE) }
            return
        }
        val porcupineKey = c.porcupineKey.value
        val kind = if (settings.wakeEngine == JarvisSettings.WAKE_PORCUPINE && !porcupineKey.isNullOrBlank()) JarvisSettings.WAKE_PORCUPINE
        else JarvisSettings.WAKE_RECOGNIZER
        if (wake == null || wakeKind != kind) {
            wake?.release()
            wake = if (kind == JarvisSettings.WAKE_PORCUPINE) PorcupineWakeWordEngine(c.app, porcupineKey!!)
            else RecognizerWakeWordEngine(c.wakeSpeech, scope) { settings.effectiveRecognizerLocale() }
            wakeKind = kind
        }
        val engine = wake ?: return
        _state.update { it.copy(phase = Phase.STANDBY, wakeEngineLabel = engine.label, partial = "") }
        engine.start(
            onWake = { command -> scope.launch { startListening(fromWake = true, command = command) } },
            onError = { msg -> scope.launch { _state.update { it.copy(notice = msg) } } },
        )
    }

    // ------------------------------------------------------------------ the voice turn
    private suspend fun voiceTurn(fromWake: Boolean, initialCommand: String?) {
        try {
            pauseWake()
            delay(120) // let the wake engine release the microphone
            if (!micGranted()) {
                val msg = "I need microphone permission to hear you. Open Permissions to allow it."
                _state.update { it.copy(permissionHint = Capability.MICROPHONE, notice = msg) }
                c.voice.speak(msg)
                return
            }
            val lang = uiLanguage()
            if (fromWake && initialCommand == null && settings.spokenAcknowledgement) {
                c.voice.speak(Phrases.listening(lang))
                c.voice.awaitIdle(6000)
            }
            var text: String? = initialCommand
            var followUps = 0
            while (true) {
                if (text == null) {
                    _state.update { it.copy(phase = Phase.LISTENING, partial = "", micLevel = 0f) }
                    val s = settings
                    val heard = c.speech.listenOnce(
                        locale = s.effectiveRecognizerLocale(),
                        allowLanguageSwitch = s.language == LanguageMode.AUTO || s.language == LanguageMode.HINGLISH,
                        onPartial = { p -> _state.update { it.copy(partial = p) } },
                        onLevel = { l -> _state.update { it.copy(micLevel = l) } },
                    )
                    _state.update { it.copy(micLevel = 0f) }
                    when (heard) {
                        is HeardResult.Text -> text = heard.text
                        HeardResult.NoSpeech -> {
                            if (followUps == 0 && !fromWake) _state.update { it.copy(notice = Phrases.didntCatch(lang)) }
                            break
                        }
                        is HeardResult.Failure -> {
                            _state.update {
                                it.copy(notice = heard.message, permissionHint = if (heard.permissionProblem) Capability.MICROPHONE else it.permissionHint)
                            }
                            if (followUps == 0) c.voice.speak(heard.message)
                            break
                        }
                    }
                }
                val outcome = process(text!!) ?: break
                c.voice.awaitIdle()
                val listenAgain = outcome.awaitingConfirmation || (settings.continuousConversation && followUps < 5)
                if (!listenAgain) break
                followUps++
                text = null
            }
        } finally {
            c.speech.cancel()
        }
    }

    private fun uiLanguage(): LanguageMode = settings.language.let { if (it == LanguageMode.AUTO) LanguageMode.ENGLISH else it }

    /** Runs one utterance through the AI/automation pipeline. Returns null if the user said "stop". */
    private suspend fun process(text: String): AgentOutcome? {
        addEntry(true, text)
        _state.update { it.copy(partial = "", notice = null) }
        if (LocalIntentParser.isStopCommand(text)) {
            c.voice.stop()
            c.orchestrator.cancelPending()
            _state.update { it.copy(pendingConfirmation = null) }
            addEntry(false, Phrases.stopped(LanguageDetector.resolve(settings.language, text)))
            return null
        }
        val s = settings
        if (s.historyEnabled) scope.launch(Dispatchers.IO) { c.memory.addMessage("user", text) }
        if (s.memoryEnabled) scope.launch(Dispatchers.IO) { c.memory.recordCommand(text) }
        _state.update { it.copy(phase = Phase.THINKING) }

        val outcome = try {
            c.orchestrator.handle(text) { handleEvent(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = "Something went wrong: ${e.message ?: e.javaClass.simpleName}."
            c.voice.speak(msg)
            AgentOutcome(msg, usedAi = false)
        }
        addEntry(false, outcome.reply)
        if (s.historyEnabled) scope.launch(Dispatchers.IO) { c.memory.addMessage("jarvis", outcome.reply) }
        _state.update {
            it.copy(
                pendingConfirmation = c.orchestrator.pending?.prompt,
                brain = if (outcome.usedAi && it.brain == BrainStatus.OFFLINE) BrainStatus.READY else it.brain,
            )
        }
        return outcome
    }

    private fun handleEvent(e: AgentEvent) {
        when (e) {
            AgentEvent.Thinking -> _state.update { it.copy(phase = Phase.THINKING) }
            is AgentEvent.Speak -> c.voice.speak(e.text)
            is AgentEvent.ToolStarted -> _state.update { it.copy(lastAction = e.call.name) }
            is AgentEvent.ToolFinished -> {
                val label = e.call.name.replace('_', ' ')
                addEntry(false, "$label · ${e.result.message}", ChatEntry.Kind.ACTION, e.result.success)
                scope.launch(Dispatchers.IO) { c.memory.logAction(e.call, e.result) }
                e.result.missing?.let { m -> _state.update { it.copy(permissionHint = m) } }
            }
            is AgentEvent.ConfirmationRequested -> _state.update { it.copy(pendingConfirmation = e.prompt) }
            is AgentEvent.PermissionNeeded -> _state.update { it.copy(permissionHint = e.capability, notice = e.explanation) }
            is AgentEvent.BrainUnavailable -> _state.update { it.copy(brain = BrainStatus.OFFLINE, brainNote = e.reason) }
        }
    }

    private fun addEntry(fromUser: Boolean, text: String, kind: ChatEntry.Kind = ChatEntry.Kind.MESSAGE, success: Boolean? = null) {
        if (text.isBlank()) return
        _state.update { st ->
            st.copy(transcript = (st.transcript + ChatEntry(ids.incrementAndGet(), fromUser, text, kind, success)).takeLast(200))
        }
    }
}
