package com.jarvis.brain

import com.jarvis.core.model.ToolCall
import com.jarvis.core.model.ToolSpec

/** One entry of the conversation, independent of which AI provider is used. */
sealed interface Turn {
    data class User(val text: String) : Turn

    data class Model(
        val text: String,
        val toolCalls: List<ToolCall> = emptyList(),
        /** Provider-native content (e.g. Gemini parts with thought signatures) to send back verbatim. */
        val providerPayload: Any? = null,
    ) : Turn

    data class ToolResponses(val responses: List<ToolResponse>) : Turn
}

data class ToolResponse(val name: String, val payload: Map<String, Any?>)

data class AiRequest(
    val systemInstruction: String,
    val history: List<Turn>,
    val tools: List<ToolSpec>,
    val temperature: Float = 0.6f,
    val maxOutputTokens: Int = 1024,
)

/**
 * The AI brain contract. Gemini is the first implementation; other providers can be added
 * without touching the Android action engine.
 */
interface AiProvider {
    val displayName: String

    /** Generates the next model turn. Text is streamed through [onTextDelta] as it arrives. */
    suspend fun complete(request: AiRequest, onTextDelta: (String) -> Unit = {}): Turn.Model

    /** Answers a question about an image (used for screen understanding). */
    suspend fun describeImage(prompt: String, jpeg: ByteArray, systemInstruction: String): String

    /** Models this key can use, for the settings screen. */
    suspend fun listModels(): List<String>
}

class AiException(val kind: Kind, message: String, cause: Throwable? = null) : Exception(message, cause) {
    enum class Kind { NOT_CONFIGURED, NETWORK, AUTH, RATE_LIMIT, MODEL_NOT_FOUND, SERVER, SAFETY_BLOCKED, BAD_RESPONSE }

    /** A short, honest explanation JARVIS can say out loud. */
    fun userMessage(): String = when (kind) {
        Kind.NOT_CONFIGURED -> "no Gemini API key is set"
        Kind.NETWORK -> "there is no internet connection or the server could not be reached"
        Kind.AUTH -> "the Gemini API key was rejected"
        Kind.RATE_LIMIT -> "the Gemini usage limit was reached, please try again in a minute"
        Kind.MODEL_NOT_FOUND -> "the selected Gemini model is not available for this key"
        Kind.SERVER -> "Gemini is having server trouble right now"
        Kind.SAFETY_BLOCKED -> "Gemini declined to answer that request"
        Kind.BAD_RESPONSE -> "Gemini sent a response I could not understand"
    }
}
