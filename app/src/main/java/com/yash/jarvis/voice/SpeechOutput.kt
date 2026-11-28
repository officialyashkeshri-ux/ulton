package com.yash.jarvis.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import java.util.UUID

data class VoiceOption(val name: String, val locale: String, val quality: Int, val needsNetwork: Boolean) {
    val label: String get() = "$locale · ${name.substringAfterLast('#').take(28)}" + if (needsNetwork) " (online)" else ""
}

/** Android TextToSpeech with rate/pitch/voice control and per-utterance completion callbacks. */
class SpeechOutput(context: Context) {

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready
    private val _voices = MutableStateFlow<List<VoiceOption>>(emptyList())
    val voices: StateFlow<List<VoiceOption>> = _voices
    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking

    private val callbacks = mutableMapOf<String, () -> Unit>()
    private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) { _speaking.value = true }
                    override fun onDone(utteranceId: String?) = finish(utteranceId)
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = finish(utteranceId)
                    override fun onError(utteranceId: String?, errorCode: Int) = finish(utteranceId)
                    override fun onStop(utteranceId: String?, interrupted: Boolean) = finish(utteranceId)
                })
                refreshVoices()
                _ready.value = true
            }
        }
    }

    private fun finish(id: String?) {
        _speaking.value = false
        val cb = synchronized(callbacks) { id?.let { callbacks.remove(it) } }
        cb?.invoke()
    }

    fun refreshVoices() {
        val list = runCatching { tts?.voices?.toList() }.getOrNull().orEmpty()
            .filter { v ->
                val lang = v.locale.language
                (lang == "en" || lang == "hi") && !v.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
            }
            .map { VoiceOption(it.name, it.locale.toLanguageTag(), it.quality, it.isNetworkConnectionRequired) }
            .sortedWith(compareBy<VoiceOption>({ !it.locale.endsWith("IN") }, { it.locale }, { -it.quality }))
        _voices.value = list
    }

    /**
     * Speaks [text]; [onDone] runs when finished or interrupted.
     * Devanagari text automatically uses a Hindi voice unless a specific voice is chosen.
     */
    fun speak(text: String, rate: Float, pitch: Float, voiceName: String, onDone: () -> Unit = {}) {
        val engine = tts
        if (engine == null || !_ready.value || text.isBlank()) { onDone(); return }
        val hasDevanagari = text.any { it in 'ऀ'..'ॿ' }
        val chosen: Voice? = voiceName.takeIf { it.isNotBlank() }?.let { n -> engine.voices?.firstOrNull { it.name == n } }
        when {
            chosen != null && (!hasDevanagari || chosen.locale.language == "hi") -> engine.voice = chosen
            hasDevanagari -> engine.language = Locale("hi", "IN")
            else -> engine.language = Locale("en", "IN")
        }
        engine.setSpeechRate(rate.coerceIn(0.5f, 2.0f))
        engine.setPitch(pitch.coerceIn(0.5f, 2.0f))
        val id = UUID.randomUUID().toString()
        synchronized(callbacks) { callbacks[id] = onDone }
        _speaking.value = true
        val clean = text.replace(Regex("""[*_#`>]"""), "").take(TextToSpeech.getMaxSpeechInputLength() - 1)
        val res = engine.speak(clean, TextToSpeech.QUEUE_FLUSH, Bundle(), id)
        if (res != TextToSpeech.SUCCESS) finish(id)
    }

    /** Stops speech immediately. Pending completion callbacks are dropped (not run), so an
     *  interrupted or emergency-stopped reply never re-opens the microphone. */
    fun stop() {
        synchronized(callbacks) { callbacks.clear() }
        tts?.stop()
        _speaking.value = false
    }

    fun shutdown() { tts?.shutdown(); tts = null }
}
