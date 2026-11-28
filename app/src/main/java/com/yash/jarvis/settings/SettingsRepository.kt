package com.yash.jarvis.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "jarvis_settings")

/** Speech language used for recognition. Hinglish works best through en-IN. */
enum class VoiceLanguage(val tag: String, val label: String) {
    ENGLISH("en-IN", "English (India)"),
    HINDI("hi-IN", "Hindi"),
    HINGLISH("en-IN", "Hinglish"),
    ENGLISH_US("en-US", "English (US)");
}

data class JarvisSettings(
    val language: VoiceLanguage = VoiceLanguage.HINGLISH,
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val voiceName: String = "",
    val model: String = DEFAULT_MODEL,
    val memoryEnabled: Boolean = true,
    val historyEnabled: Boolean = true,
    val wakeWordEnabled: Boolean = false,
    val autoListenAfterReply: Boolean = false,
    val assistantName: String = "Jarvis",
) {
    companion object {
        const val DEFAULT_MODEL = "gemini-2.5-flash"
    }
}

class SettingsRepository(private val context: Context) {
    private object K {
        val language = stringPreferencesKey("language")
        val rate = floatPreferencesKey("rate")
        val pitch = floatPreferencesKey("pitch")
        val voice = stringPreferencesKey("voice")
        val model = stringPreferencesKey("model")
        val memory = booleanPreferencesKey("memory")
        val history = booleanPreferencesKey("history")
        val wake = booleanPreferencesKey("wake")
        val autoListen = booleanPreferencesKey("auto_listen")
        val name = stringPreferencesKey("assistant_name")
    }

    val settings: Flow<JarvisSettings> = context.dataStore.data.map { p -> p.toSettings() }

    suspend fun current(): JarvisSettings = settings.first()

    private fun Preferences.toSettings() = JarvisSettings(
        language = this[K.language]?.let { runCatching { VoiceLanguage.valueOf(it) }.getOrNull() }
            ?: VoiceLanguage.HINGLISH,
        speechRate = this[K.rate] ?: 1.0f,
        pitch = this[K.pitch] ?: 1.0f,
        voiceName = this[K.voice] ?: "",
        model = this[K.model] ?: JarvisSettings.DEFAULT_MODEL,
        memoryEnabled = this[K.memory] ?: true,
        historyEnabled = this[K.history] ?: true,
        wakeWordEnabled = this[K.wake] ?: false,
        autoListenAfterReply = this[K.autoListen] ?: false,
        assistantName = this[K.name] ?: "Jarvis",
    )

    suspend fun setLanguage(v: VoiceLanguage) = context.dataStore.edit { it[K.language] = v.name }
    suspend fun setSpeechRate(v: Float) = context.dataStore.edit { it[K.rate] = v }
    suspend fun setPitch(v: Float) = context.dataStore.edit { it[K.pitch] = v }
    suspend fun setVoice(v: String) = context.dataStore.edit { it[K.voice] = v }
    suspend fun setModel(v: String) = context.dataStore.edit { it[K.model] = v.trim() }
    suspend fun setMemoryEnabled(v: Boolean) = context.dataStore.edit { it[K.memory] = v }
    suspend fun setHistoryEnabled(v: Boolean) = context.dataStore.edit { it[K.history] = v }
    suspend fun setWakeWordEnabled(v: Boolean) = context.dataStore.edit { it[K.wake] = v }
    suspend fun setAutoListen(v: Boolean) = context.dataStore.edit { it[K.autoListen] = v }
}
