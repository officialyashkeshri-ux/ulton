package com.jarvis.ai.voice

import ai.picovoice.porcupine.Porcupine
import ai.picovoice.porcupine.PorcupineException
import ai.picovoice.porcupine.PorcupineManager
import android.content.Context
import com.jarvis.core.intent.WakePhrase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Listens for "Hey Jarvis". Only runs while the user has enabled background listening. */
interface WakeWordEngine {
    val label: String
    /** [onWake] receives any command spoken right after the wake word ("Hey Jarvis, open YouTube"). */
    fun start(onWake: (command: String?) -> Unit, onError: (String) -> Unit)
    fun stop()
    fun release()
}

/**
 * Wake word using the phone's own speech recogniser in a loop. Needs no extra key and
 * understands "Hey Jarvis, <command>" in one breath, but uses more battery than Porcupine,
 * and on some phones the recogniser plays a short beep each time it restarts.
 */
class RecognizerWakeWordEngine(
    private val speech: SpeechInput,
    private val scope: CoroutineScope,
    private val locale: () -> String,
) : WakeWordEngine {
    override val label = "Phone speech recogniser"
    private var job: Job? = null

    override fun start(onWake: (String?) -> Unit, onError: (String) -> Unit) {
        if (job?.isActive == true) return
        job = scope.launch {
            var failures = 0
            while (isActive) {
                var woke: String? = null
                val result = speech.listenOnce(
                    locale = locale(), allowLanguageSwitch = true, silenceMillis = 900,
                    onPartial = { partial -> if (woke == null) woke = WakePhrase.detect(partial) },
                )
                when (result) {
                    is HeardResult.Text -> {
                        val command = WakePhrase.detect(result.text) ?: result.alternatives.firstNotNullOfOrNull(WakePhrase::detect) ?: woke
                        if (command != null) { onWake(command.ifBlank { null }); return@launch }
                        failures = 0
                    }
                    HeardResult.NoSpeech -> failures = 0
                    is HeardResult.Failure -> {
                        if (result.permissionProblem) { onError(result.message); return@launch }
                        failures++
                        if (failures >= 8) { onError(result.message); return@launch }
                        delay(600L * failures)
                    }
                }
                delay(150)
            }
        }
    }

    override fun stop() { job?.cancel(); job = null; speech.cancel() }
    override fun release() = stop()
}

/**
 * Low-power on-device wake word by Picovoice Porcupine using its built-in "Jarvis" keyword.
 * Requires a free AccessKey from console.picovoice.ai (entered in Voice settings).
 */
class PorcupineWakeWordEngine(private val context: Context, private val accessKey: String) : WakeWordEngine {
    override val label = "Porcupine (on-device, low power)"
    private var manager: PorcupineManager? = null

    override fun start(onWake: (String?) -> Unit, onError: (String) -> Unit) {
        try {
            val m = manager ?: PorcupineManager.Builder()
                .setAccessKey(accessKey)
                .setKeyword(Porcupine.BuiltInKeyword.JARVIS)
                .setSensitivity(0.65f)
                .setErrorCallback { e -> onError("Wake word engine error: ${e.message}") }
                .build(context.applicationContext) { onWake(null) }
                .also { manager = it }
            m.start()
        } catch (e: PorcupineException) {
            onError("Porcupine could not start: ${e.message}. Check the AccessKey in Voice settings.")
        }
    }

    override fun stop() { runCatching { manager?.stop() } }

    override fun release() {
        stop()
        runCatching { manager?.delete() }
        manager = null
    }
}
