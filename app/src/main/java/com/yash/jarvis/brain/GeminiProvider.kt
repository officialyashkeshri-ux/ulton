package com.yash.jarvis.brain

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Google Gemini over the official REST API (v1beta), with SSE streaming and function calling. */
class GeminiProvider(
    private val apiKey: () -> String?,
    private val model: () -> String,
    private val http: OkHttpClient = defaultClient(),
) : AiProvider {

    override val name = "Google Gemini"

    override suspend fun generate(
        systemPrompt: String,
        contents: JSONArray,
        tools: JSONArray?,
        onPartialText: (String) -> Unit,
    ): AiTurn {
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("temperature", 0.6).put("maxOutputTokens", 1024))
        if (tools != null) {
            body.put("tools", JSONArray().put(JSONObject().put("functionDeclarations", tools)))
            body.put("toolConfig", JSONObject().put("functionCallingConfig", JSONObject().put("mode", "AUTO")))
        }
        return withRetry { stream(body, onPartialText) }
    }

    override suspend fun describeImage(systemPrompt: String, question: String, jpegBase64: String, extraContext: String): String {
        val parts = JSONArray()
            .put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", jpegBase64)))
            .put(JSONObject().put("text", buildString {
                append("The user asked about their phone screen: \"").append(question).append("\"\n")
                if (extraContext.isNotBlank()) append("Accessibility text from the screen (may help):\n").append(extraContext.take(2500)).append('\n')
                append("Answer helpfully and briefly for speech. If they want to navigate, say exactly which button to tap and where it is.")
            }))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put("generationConfig", JSONObject().put("temperature", 0.4).put("maxOutputTokens", 700))
        return withRetry { stream(body) {} }.text.ifBlank { "I couldn't make sense of the screen." }
    }

    override fun userText(text: String): JSONObject =
        JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", text)))

    override fun modelText(text: String): JSONObject =
        JSONObject().put("role", "model").put("parts", JSONArray().put(JSONObject().put("text", text)))

    override fun toolResults(results: List<Pair<String, JSONObject>>): JSONObject {
        val parts = JSONArray()
        results.forEach { (name, resp) ->
            parts.put(JSONObject().put("functionResponse", JSONObject().put("name", name).put("response", resp)))
        }
        return JSONObject().put("role", "user").put("parts", parts)
    }

    // ---------------- networking ----------------

    private suspend fun stream(body: JSONObject, onPartialText: (String) -> Unit): AiTurn = withContext(Dispatchers.IO) {
        val key = apiKey()?.takeIf { it.isNotBlank() }
            ?: throw AiException(AiErrorKind.NO_KEY, "Add your Gemini API key in AI Brain settings.")
        val url = "https://generativelanguage.googleapis.com/v1beta/models/${model()}:streamGenerateContent?alt=sse"
        val req = Request.Builder()
            .url(url)
            .header("x-goog-api-key", key)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        val parser = GeminiStreamParser()
        try {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty()
                    throw GeminiStreamParser.errorFor(resp.code, err)
                }
                val source = resp.body?.source() ?: throw AiException(AiErrorKind.SERVER, "Empty response from Gemini.")
                while (true) {
                    val line = source.readUtf8Line() ?: break
                    if (parser.acceptLine(line)) onPartialText(parser.text)
                }
            }
        } catch (e: IOException) {
            throw AiException(AiErrorKind.NETWORK, "I can't reach Gemini right now. Check your internet connection.")
        }
        parser.finish()
    }

    private suspend fun <T> withRetry(block: suspend () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: AiException) {
                val retryable = e.kind == AiErrorKind.NETWORK || e.kind == AiErrorKind.SERVER
                if (!retryable || attempt >= 1) throw e
                attempt++
                delay(1200L)
            }
        }
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}

/** Pure parser for Gemini SSE chunks (unit-tested). */
class GeminiStreamParser {
    private val textBuilder = StringBuilder()
    private val callParts = mutableListOf<JSONObject>()
    private var blockReason: String? = null
    private var finishReason: String? = null

    val text: String get() = textBuilder.toString()

    /** @return true if visible text changed. */
    fun acceptLine(line: String): Boolean {
        if (!line.startsWith("data:")) return false
        val payload = line.removePrefix("data:").trim()
        if (payload.isEmpty() || payload == "[DONE]") return false
        return acceptChunk(JSONObject(payload))
    }

    fun acceptChunk(chunk: JSONObject): Boolean {
        chunk.optJSONObject("promptFeedback")?.optString("blockReason")?.takeIf { it.isNotEmpty() }?.let { blockReason = it }
        val cand = chunk.optJSONArray("candidates")?.optJSONObject(0) ?: return false
        cand.optString("finishReason").takeIf { it.isNotEmpty() }?.let { finishReason = it }
        val parts = cand.optJSONObject("content")?.optJSONArray("parts") ?: return false
        var changed = false
        for (i in 0 until parts.length()) {
            val p = parts.getJSONObject(i)
            when {
                p.has("functionCall") -> callParts += p
                p.has("text") && !p.optBoolean("thought", false) -> {
                    textBuilder.append(p.getString("text")); changed = true
                }
            }
        }
        return changed
    }

    fun finish(): AiTurn {
        if (blockReason != null && textBuilder.isEmpty() && callParts.isEmpty()) {
            throw AiException(AiErrorKind.BLOCKED, "Gemini declined to answer that ($blockReason).")
        }
        val parts = JSONArray()
        if (textBuilder.isNotEmpty()) parts.put(JSONObject().put("text", textBuilder.toString()))
        callParts.forEach { parts.put(it) }
        if (parts.length() == 0) {
            if (finishReason == "SAFETY") throw AiException(AiErrorKind.BLOCKED, "Gemini blocked that response for safety.")
            parts.put(JSONObject().put("text", ""))
        }
        val calls = callParts.map {
            val fc = it.getJSONObject("functionCall")
            ToolCall(fc.getString("name"), fc.optJSONObject("args") ?: JSONObject())
        }
        return AiTurn(textBuilder.toString().trim(), calls, JSONObject().put("role", "model").put("parts", parts))
    }

    companion object {
        fun errorFor(code: Int, body: String): AiException {
            val msg = runCatching { JSONObject(body).getJSONObject("error").getString("message") }.getOrDefault(body.take(200))
            return when (code) {
                400 -> if (msg.contains("API key", true)) AiException(AiErrorKind.AUTH, "Your Gemini API key looks invalid.")
                else AiException(AiErrorKind.OTHER, "Gemini rejected the request: $msg")
                401, 403 -> AiException(AiErrorKind.AUTH, "Gemini refused the API key. Check it in AI Brain settings.")
                404 -> AiException(AiErrorKind.OTHER, "That Gemini model name wasn't found. Check the model in AI Brain settings.")
                429 -> AiException(AiErrorKind.QUOTA, "Gemini's free quota is used up for now. Try again in a minute.")
                in 500..599 -> AiException(AiErrorKind.SERVER, "Gemini is having trouble right now.")
                else -> AiException(AiErrorKind.OTHER, "Gemini error $code: $msg")
            }
        }
    }
}
