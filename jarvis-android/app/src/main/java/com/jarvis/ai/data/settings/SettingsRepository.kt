package com.jarvis.ai.data.settings

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.jarvis.brain.gemini.GeminiConfig
import com.jarvis.core.model.LanguageMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class JarvisSettings(
    // Voice
    val language: LanguageMode = LanguageMode.AUTO,
    val recognizerLocale: String = "",
    val voiceName: String = "",
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val spokenAcknowledgement: Boolean = true,
    val continuousConversation: Boolean = true,
    // Background assistant
    val wakeWordEnabled: Boolean = false,
    val wakeEngine: String = WAKE_RECOGNIZER,
    // Brain
    val geminiModel: String = GeminiConfig.DEFAULT_MODEL,
    val localFastPath: Boolean = true,
    val temperature: Float = 0.6f,
    // Memory & privacy
    val memoryEnabled: Boolean = true,
    val historyEnabled: Boolean = true,
    val historyRetentionDays: Int = 30,
    val screenVisionEnabled: Boolean = false,
    val notificationReadingEnabled: Boolean = false,
    val autoPressWhatsAppSend: Boolean = true,
    val onboardingDone: Boolean = false,
) {
    /** Locale passed to Android's speech recogniser. */
    fun effectiveRecognizerLocale(): String = recognizerLocale.ifBlank {
        when (language) {
            LanguageMode.HINDI -> "hi-IN"
            else -> "en-IN"
        }
    }

    companion object {
        const val WAKE_RECOGNIZER = "recognizer"
        const val WAKE_PORCUPINE = "porcupine"
    }
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "jarvis_settings")

class SettingsRepository(context: Context) {
    private val ds = context.applicationContext.dataStore
    private val crypto = SecretCipher()

    private object K {
        val language = stringPreferencesKey("language")
        val recognizerLocale = stringPreferencesKey("recognizer_locale")
        val voiceName = stringPreferencesKey("voice_name")
        val speechRate = floatPreferencesKey("speech_rate")
        val pitch = floatPreferencesKey("pitch")
        val ack = booleanPreferencesKey("spoken_ack")
        val continuous = booleanPreferencesKey("continuous")
        val wake = booleanPreferencesKey("wake_enabled")
        val wakeEngine = stringPreferencesKey("wake_engine")
        val model = stringPreferencesKey("gemini_model")
        val fastPath = booleanPreferencesKey("local_fast_path")
        val temperature = floatPreferencesKey("temperature")
        val memory = booleanPreferencesKey("memory_enabled")
        val history = booleanPreferencesKey("history_enabled")
        val retention = intPreferencesKey("history_retention_days")
        val vision = booleanPreferencesKey("screen_vision_enabled")
        val notifRead = booleanPreferencesKey("notification_reading_enabled")
        val autoSend = booleanPreferencesKey("auto_press_whatsapp_send")
        val onboarding = booleanPreferencesKey("onboarding_done")
        val geminiKey = stringPreferencesKey("gemini_key_enc")
        val porcupineKey = stringPreferencesKey("porcupine_key_enc")
    }

    val settings: Flow<JarvisSettings> = ds.data.map(::fromPrefs)

    private fun fromPrefs(p: Preferences): JarvisSettings {
        val d = JarvisSettings()
        return JarvisSettings(
            language = LanguageMode.fromCode(p[K.language]),
            recognizerLocale = p[K.recognizerLocale] ?: d.recognizerLocale,
            voiceName = p[K.voiceName] ?: d.voiceName,
            speechRate = p[K.speechRate] ?: d.speechRate,
            pitch = p[K.pitch] ?: d.pitch,
            spokenAcknowledgement = p[K.ack] ?: d.spokenAcknowledgement,
            continuousConversation = p[K.continuous] ?: d.continuousConversation,
            wakeWordEnabled = p[K.wake] ?: d.wakeWordEnabled,
            wakeEngine = p[K.wakeEngine] ?: d.wakeEngine,
            geminiModel = p[K.model] ?: d.geminiModel,
            localFastPath = p[K.fastPath] ?: d.localFastPath,
            temperature = p[K.temperature] ?: d.temperature,
            memoryEnabled = p[K.memory] ?: d.memoryEnabled,
            historyEnabled = p[K.history] ?: d.historyEnabled,
            historyRetentionDays = p[K.retention] ?: d.historyRetentionDays,
            screenVisionEnabled = p[K.vision] ?: d.screenVisionEnabled,
            notificationReadingEnabled = p[K.notifRead] ?: d.notificationReadingEnabled,
            autoPressWhatsAppSend = p[K.autoSend] ?: d.autoPressWhatsAppSend,
            onboardingDone = p[K.onboarding] ?: d.onboardingDone,
        )
    }

    suspend fun current(): JarvisSettings = settings.first()

    suspend fun update(transform: (JarvisSettings) -> JarvisSettings) {
        ds.edit { p ->
            val s = transform(fromPrefs(p))
            p[K.language] = s.language.code
            p[K.recognizerLocale] = s.recognizerLocale
            p[K.voiceName] = s.voiceName
            p[K.speechRate] = s.speechRate.coerceIn(0.5f, 2.0f)
            p[K.pitch] = s.pitch.coerceIn(0.5f, 2.0f)
            p[K.ack] = s.spokenAcknowledgement
            p[K.continuous] = s.continuousConversation
            p[K.wake] = s.wakeWordEnabled
            p[K.wakeEngine] = s.wakeEngine
            p[K.model] = s.geminiModel
            p[K.fastPath] = s.localFastPath
            p[K.temperature] = s.temperature.coerceIn(0f, 1.5f)
            p[K.memory] = s.memoryEnabled
            p[K.history] = s.historyEnabled
            p[K.retention] = s.historyRetentionDays.coerceIn(1, 365)
            p[K.vision] = s.screenVisionEnabled
            p[K.notifRead] = s.notificationReadingEnabled
            p[K.autoSend] = s.autoPressWhatsAppSend
            p[K.onboarding] = s.onboardingDone
        }
    }

    // ------------------------------------------------------------ encrypted secrets
    val geminiKey: Flow<String?> = ds.data.map { p -> p[K.geminiKey]?.let(crypto::decrypt) }
    val porcupineKey: Flow<String?> = ds.data.map { p -> p[K.porcupineKey]?.let(crypto::decrypt) }

    suspend fun setGeminiKey(key: String?) = ds.edit { p ->
        val k = key?.trim().orEmpty()
        if (k.isEmpty()) p.remove(K.geminiKey) else p[K.geminiKey] = crypto.encrypt(k)
    }

    suspend fun setPorcupineKey(key: String?) = ds.edit { p ->
        val k = key?.trim().orEmpty()
        if (k.isEmpty()) p.remove(K.porcupineKey) else p[K.porcupineKey] = crypto.encrypt(k)
    }

    suspend fun clearAll() = ds.edit { it.clear() }
}

/**
 * AES-256-GCM with a non-exportable key held in the Android Keystore. API keys are stored
 * only in this encrypted form and are never written to logs.
 */
class SecretCipher(private val alias: String = "jarvis_secrets_v1") {
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val out = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    fun decrypt(encoded: String): String? = runCatching {
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
    }.getOrNull()
}
