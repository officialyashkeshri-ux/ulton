package com.jarvis.ai.voice

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.jarvis.core.safety.TextNormalizer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class VoiceInfo(val name: String, val locale: Locale, val quality: Int, val networkRequired: Boolean) {
    val label: String get() = buildString {
        append(locale.displayLanguage).append(" (").append(locale.displayCountry.ifBlank { locale.country }).append(") · ")
        append(name.substringAfterLast('#').substringAfterLast('-').ifBlank { name })
        if (quality >= Voice.QUALITY_HIGH) append(" · HD")
        if (networkRequired) append(" · online")
    }
}

/** Android TextToSpeech with sentence queueing, live speaking state and Hindi voice switching. */
class VoiceOutput(context: Context) : TextToSpeech.OnInitListener {

    private val ready = CompletableDeferred<Boolean>()
    private val tts = TextToSpeech(context.applicationContext, this)
    private val outstanding = ConcurrentHashMap.newKeySet<String>()
    private val ids = AtomicLong()
    private val queuedBeforeReady = mutableListOf<String>()

    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    /** 0..1 pulse that jumps on each spoken word; drives the speaking animation. */
    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level.asStateFlow()

    @Volatile private var preferredVoice: Voice? = null
    @Volatile var initError: String? = null
        private set

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            initError = "Text-to-speech is not available. Install a TTS engine such as Speech Services by Google."
            ready.complete(false)
            return
        }
        tts.setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
        )
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { _speaking.value = true; _level.value = 0.6f }
            override fun onDone(utteranceId: String?) = finished(utteranceId)
            @Deprecated("Deprecated in Java") override fun onError(utteranceId: String?) = finished(utteranceId)
            override fun onError(utteranceId: String?, errorCode: Int) = finished(utteranceId)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = finished(utteranceId)
            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                _level.value = (0.45f + ((end - start).coerceAtMost(10)) / 18f).coerceAtMost(1f)
            }
        })
        ready.complete(true)
        synchronized(queuedBeforeReady) {
            queuedBeforeReady.forEach { speak(it) }
            queuedBeforeReady.clear()
        }
    }

    private fun finished(id: String?) {
        id?.let(outstanding::remove)
        if (outstanding.isEmpty()) { _speaking.value = false; _level.value = 0f }
    }

    suspend fun awaitReady(): Boolean = withTimeoutOrNull(5000) { ready.await() } ?: false

    fun isReady(): Boolean = ready.isCompleted && runCatching { ready.getCompleted() }.getOrDefault(false)

    fun configure(voiceName: String, rate: Float, pitch: Float) {
        if (!isReady()) return
        tts.setSpeechRate(rate)
        tts.setPitch(pitch)
        val voice = runCatching { tts.voices }.getOrNull()?.firstOrNull { it.name == voiceName }
        preferredVoice = voice
        if (voice != null) tts.voice = voice
        else tts.language = Locale.forLanguageTag("en-IN").takeIf { tts.isLanguageAvailable(it) >= TextToSpeech.LANG_AVAILABLE } ?: Locale.US
    }

    fun voices(): List<VoiceInfo> = runCatching { tts.voices }.getOrNull().orEmpty()
        .filter { v -> v.locale.language in setOf("en", "hi") && !v.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
        .map { VoiceInfo(it.name, it.locale, it.quality, it.isNetworkConnectionRequired) }
        .sortedWith(compareBy<VoiceInfo>({ it.locale.language != "en" }, { it.locale.country != "IN" }, { -it.quality }, { it.name }))

    /** Queues a sentence. Hindi (Devanagari) text automatically uses a Hindi voice. */
    fun speak(text: String, flush: Boolean = false) {
        if (text.isBlank()) return
        if (!ready.isCompleted) { synchronized(queuedBeforeReady) { queuedBeforeReady += text }; return }
        if (!isReady()) return
        val id = "jarvis-${ids.incrementAndGet()}"
        outstanding += id
        _speaking.value = true
        applyVoiceFor(text)
        val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f) }
        val result = tts.speak(text, if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, params, id)
        if (result != TextToSpeech.SUCCESS) finished(id)
    }

    private fun applyVoiceFor(text: String) {
        val wantHindi = TextNormalizer.containsDevanagari(text)
        val current = preferredVoice
        if (wantHindi && current?.locale?.language != "hi") {
            val hindi = runCatching { tts.voices }.getOrNull()?.filter { it.locale.language == "hi" }?.maxByOrNull { it.quality }
            if (hindi != null) tts.voice = hindi else tts.language = Locale.forLanguageTag("hi-IN")
        } else if (!wantHindi && current != null && tts.voice?.name != current.name) {
            tts.voice = current
        }
    }

    suspend fun awaitIdle(timeoutMs: Long = 120_000) {
        withTimeoutOrNull(timeoutMs) { speaking.first { !it } }
    }

    fun stop() {
        synchronized(queuedBeforeReady) { queuedBeforeReady.clear() }
        runCatching { tts.stop() }
        outstanding.clear()
        _speaking.value = false
        _level.value = 0f
    }

    fun shutdown() { stop(); runCatching { tts.shutdown() } }
}
