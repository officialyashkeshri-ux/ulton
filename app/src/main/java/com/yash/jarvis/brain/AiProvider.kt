package com.yash.jarvis.brain

import org.json.JSONArray
import org.json.JSONObject

/** A tool the model asked us to run. */
data class ToolCall(val name: String, val args: JSONObject)

/** One model turn: streamed text plus any tool calls, and the raw content to keep in history. */
data class AiTurn(
    val text: String,
    val toolCalls: List<ToolCall>,
    val modelContent: JSONObject,
)

enum class AiErrorKind { NO_KEY, AUTH, QUOTA, NETWORK, BLOCKED, SERVER, OTHER }

class AiException(val kind: AiErrorKind, message: String) : Exception(message)

/**
 * Provider-agnostic brain interface. Gemini is the first implementation; others
 * (OpenAI, Claude, local models) can be added without touching the Android action engine.
 */
interface AiProvider {
    val name: String

    /** contents = provider-native conversation history (role/parts objects). */
    suspend fun generate(
        systemPrompt: String,
        contents: JSONArray,
        tools: JSONArray?,
        onPartialText: (String) -> Unit,
    ): AiTurn

    suspend fun describeImage(systemPrompt: String, question: String, jpegBase64: String, extraContext: String): String

    fun userText(text: String): JSONObject
    fun modelText(text: String): JSONObject
    fun toolResults(results: List<Pair<String, JSONObject>>): JSONObject
}
