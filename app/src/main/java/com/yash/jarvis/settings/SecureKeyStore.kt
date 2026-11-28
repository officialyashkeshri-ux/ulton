package com.yash.jarvis.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Stores the Gemini API key encrypted with an Android Keystore-backed master key.
 * The key never leaves the device except in the HTTPS header sent to Google.
 */
class SecureKeyStore(context: Context) {
    private val prefs: SharedPreferences = runCatching {
        val master = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "jarvis_secure",
            master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrElse {
        // Keystore broken on some devices after restore; fall back to a private (unencrypted) store.
        context.getSharedPreferences("jarvis_secure_fallback", Context.MODE_PRIVATE)
    }

    private val _hasKey = MutableStateFlow(!geminiKey().isNullOrBlank())
    val hasKey: StateFlow<Boolean> = _hasKey

    fun geminiKey(): String? = prefs.getString(KEY_GEMINI, null)

    fun setGeminiKey(key: String) {
        prefs.edit().putString(KEY_GEMINI, key.trim()).apply()
        _hasKey.value = key.isNotBlank()
    }

    fun clearGeminiKey() {
        prefs.edit().remove(KEY_GEMINI).apply()
        _hasKey.value = false
    }

    fun maskedKey(): String = geminiKey()?.let { k ->
        if (k.length <= 8) "••••" else k.take(4) + "••••••" + k.takeLast(4)
    } ?: "Not set"

    private companion object {
        const val KEY_GEMINI = "gemini_api_key"
    }
}
