package com.jarvis.ai.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/** Result of one listening turn. */
sealed interface HeardResult {
    data class Text(val text: String, val alternatives: List<String>) : HeardResult
    data object NoSpeech : HeardResult
    data class Failure(val code: Int, val message: String, val permissionProblem: Boolean = false) : HeardResult
}

/**
 * Wraps Android's [SpeechRecognizer]. Must be driven from the main thread, which
 * [listenOnce] guarantees. Supports English, Hindi and mixed Hinglish recognition.
 */
class SpeechInput(private val context: Context) {

    private var recognizer: SpeechRecognizer? = null

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    /**
     * Listens for one utterance. [onPartial] streams the live transcript; [onLevel] gives a
     * 0..1 microphone level for the waveform. Cancelling the coroutine stops the microphone.
     */
    suspend fun listenOnce(
        locale: String,
        allowLanguageSwitch: Boolean,
        onPartial: (String) -> Unit = {},
        onLevel: (Float) -> Unit = {},
        onReady: () -> Unit = {},
        silenceMillis: Long = 1500,
    ): HeardResult = withContext<HeardResult>(Dispatchers.Main.immediate) {
        if (!isAvailable()) {
            return@withContext HeardResult.Failure(-1,
                "Speech recognition is not available on this phone. Install or enable the Google app's voice services.")
        }
        val sr = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also { recognizer = it }
        suspendCancellableCoroutine<HeardResult> { cont ->
            var finished = false
            fun finish(r: HeardResult) {
                if (finished) return
                finished = true
                if (cont.isActive) cont.resume(r)
            }
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = onReady()
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) = onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> finish(HeardResult.NoSpeech)
                        else -> finish(HeardResult.Failure(error, describe(error),
                            permissionProblem = error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS))
                    }
                }
                override fun onResults(results: Bundle?) {
                    val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }
                    finish(if (list.isEmpty()) HeardResult.NoSpeech else HeardResult.Text(list.first(), list.drop(1)))
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        ?.takeIf { it.isNotBlank() }?.let(onPartial)
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            sr.startListening(buildIntent(locale, allowLanguageSwitch, silenceMillis))
            cont.invokeOnCancellation {
                // Runs on the canceller's thread; post to main where the recogniser lives.
                android.os.Handler(android.os.Looper.getMainLooper()).post { runCatching { sr.cancel() } }
            }
        }
    }

    private fun buildIntent(locale: String, allowLanguageSwitch: Boolean, silenceMillis: Long) =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMillis)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMillis)
            if (allowLanguageSwitch) {
                // Android 14+ recognisers can switch between English and Hindi mid-session (Hinglish).
                putExtra("android.speech.extra.ENABLE_LANGUAGE_SWITCH", "balanced")
                putStringArrayListExtra("android.speech.extra.LANGUAGE_SWITCH_ALLOWED_LANGUAGES", arrayListOf("en-IN", "hi-IN"))
                putExtra("android.speech.extra.ENABLE_LANGUAGE_DETECTION", true)
                putStringArrayListExtra("android.speech.extra.LANGUAGE_DETECTION_ALLOWED_LANGUAGES", arrayListOf("en-IN", "hi-IN"))
            }
        }

    fun cancel() { runCatching { recognizer?.cancel() } }

    fun destroy() {
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    companion object {
        fun describe(error: Int): String = when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "The microphone could not be used. Another app may be recording."
            SpeechRecognizer.ERROR_CLIENT -> "Speech recognition was interrupted."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "I need microphone permission to hear you."
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                "Speech recognition needs a network connection, or an offline language pack for this language."
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "The speech recogniser is busy. Try again in a moment."
            SpeechRecognizer.ERROR_SERVER -> "The speech recognition server had a problem."
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "This language is not supported by the phone's speech recogniser."
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "This language's speech model is not downloaded yet."
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "Too many speech requests. Please wait a moment."
            else -> "Speech recognition failed (code $error)."
        }
    }
}
