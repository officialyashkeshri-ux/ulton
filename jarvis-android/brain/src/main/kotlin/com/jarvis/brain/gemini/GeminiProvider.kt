package com.jarvis.brain.gemini

import com.jarvis.brain.AiException
import com.jarvis.brain.AiException.Kind
import com.jarvis.brain.AiProvider
import com.jarvis.brain.AiRequest
import com.jarvis.brain.Turn
import com.jarvis.core.model.ToolCall
import com.jarvis.core.model.ToolSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit

data class GeminiConfig(
    val apiKey: String,
    val model: String = DEFAULT_MODEL,
    val baseUrl: String = "https://generativelanguage.googleapis.com/v1beta/",
) {
    companion object {
        /** gemini-2.5-* is no longer available to new API keys (verified against the live API, Nov 2026). */
        const val DEFAULT_MODEL = "gemini-3.5-flash"
    }
}

/**
 * Google Gemini over its REST API: streaming (SSE), function calling, vision and model listing.
 * The key is sent in the x-goog-api-key header, never in the URL, so it does not end up in logs.
 */
class GeminiProvider(
    private val config: () -> GeminiConfig?,
    private val client: OkHttpClient = defaultClient(),
    private val maxRetries: Int = 2,
) : AiProvider {

    override val displayName: String = "Google Gemini"

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private fun cfg(): GeminiConfig = config()?.takeIf { it.apiKey.isNotBlank() }
        ?: throw AiException(Kind.NOT_CONFIGURED, "No Gemini API key configured")

    // ------------------------------------------------------------------ chat + tools
    override suspend fun complete(request: AiRequest, onTextDelta: (String) -> Unit): Turn.Model {
        val c = cfg()
        val body = buildRequestBody(request).toString()
        val url = "${c.baseUrl}models/${c.model}:streamGenerateContent?alt=sse"
        var attempt = 0
        while (true) {
            var emitted = false
            try {
                return withContext(Dispatchers.IO) {
                    execute(post(url, c.apiKey, body)) { response -> readStream(response) { emitted = true; onTextDelta(it) } }
                }
            } catch (e: AiException) {
                val retryable = e.kind == Kind.SERVER || e.kind == Kind.NETWORK
                if (!retryable || emitted || attempt >= maxRetries) throw e
                attempt++
                delay(400L * attempt * attempt)
            }
        }
    }

    internal fun buildRequestBody(request: AiRequest): JsonObject = buildJsonObject {
        putJsonObject("systemInstruction") { putJsonArray("parts") { add(buildJsonObject { put("text", request.systemInstruction) }) } }
        put("contents", buildJsonArray { request.history.mapNotNull(::turnToContent).forEach { add(it) } })
        if (request.tools.isNotEmpty()) {
            putJsonArray("tools") {
                add(buildJsonObject { put("functionDeclarations", buildJsonArray { request.tools.forEach { add(declaration(it)) } }) })
            }
            putJsonObject("toolConfig") { putJsonObject("functionCallingConfig") { put("mode", "AUTO") } }
        }
        putJsonObject("generationConfig") {
            put("temperature", request.temperature)
            put("maxOutputTokens", request.maxOutputTokens)
            // Gemini 3 thinks by default (~28 s measured); "low" keeps spoken replies around 2 s.
            if (config()?.model?.startsWith("gemini-3") == true) putJsonObject("thinkingConfig") { put("thinkingLevel", "low") }
        }
    }

    private fun declaration(spec: ToolSpec): JsonObject = buildJsonObject {
        put("name", spec.name)
        put("description", spec.description)
        if (spec.params.isNotEmpty()) {
            putJsonObject("parameters") {
                put("type", "object")
                putJsonObject("properties") {
                    spec.params.forEach { p ->
                        putJsonObject(p.name) {
                            put("type", p.type.schemaType)
                            put("description", p.description)
                            p.enumValues?.let { values -> putJsonArray("enum") { values.forEach { add(JsonPrimitive(it)) } } }
                        }
                    }
                }
                val required = spec.params.filter { it.required }.map { it.name }
                if (required.isNotEmpty()) putJsonArray("required") { required.forEach { add(JsonPrimitive(it)) } }
            }
        }
    }

    private fun turnToContent(turn: Turn): JsonObject? = when (turn) {
        is Turn.User -> content("user", buildJsonArray { add(buildJsonObject { put("text", turn.text) }) })
        is Turn.Model -> {
            val raw = turn.providerPayload as? JsonArray
            val parts = raw?.takeIf { it.isNotEmpty() } ?: buildJsonArray {
                if (turn.text.isNotBlank()) add(buildJsonObject { put("text", turn.text) })
                turn.toolCalls.forEach { call ->
                    add(buildJsonObject {
                        putJsonObject("functionCall") { put("name", call.name); put("args", toJson(call.args)) }
                    })
                }
            }
            if (parts.isEmpty()) null else content("model", parts)
        }
        is Turn.ToolResponses -> content("user", buildJsonArray {
            turn.responses.forEach { r ->
                add(buildJsonObject {
                    putJsonObject("functionResponse") { put("name", r.name); put("response", toJson(r.payload)) }
                })
            }
        })
    }

    private fun content(role: String, parts: JsonArray) = buildJsonObject { put("role", role); put("parts", parts) }

    /** Reads the SSE stream, merging chunks into one model turn. */
    private suspend fun readStream(response: Response, onText: (String) -> Unit): Turn.Model {
        val source = response.body?.source() ?: throw AiException(Kind.BAD_RESPONSE, "Empty response body")
        val parts = mutableListOf<JsonElement>()
        val text = StringBuilder()
        var blockReason: String? = null
        var finishReason: String? = null
        while (!source.exhausted()) {
            currentCoroutineContext().ensureActive()
            val line = source.readUtf8Line() ?: break
            if (!line.startsWith("data:")) continue
            val payload = line.removePrefix("data:").trim()
            if (payload.isEmpty() || payload == "[DONE]") continue
            val chunk = try { json.parseToJsonElement(payload).jsonObject } catch (e: Exception) {
                throw AiException(Kind.BAD_RESPONSE, "Malformed stream chunk", e)
            }
            chunk["error"]?.let { throw errorFrom(500, it.toString()) }
            chunk["promptFeedback"]?.jsonObject?.get("blockReason")?.jsonPrimitive?.contentOrNull?.let { blockReason = it }
            val candidate = chunk["candidates"]?.jsonArray?.firstOrNull()?.jsonObject ?: continue
            candidate["finishReason"]?.jsonPrimitive?.contentOrNull?.let { finishReason = it }
            val chunkParts = candidate["content"]?.jsonObject?.get("parts")?.jsonArray ?: continue
            for (part in chunkParts) {
                val obj = part.jsonObject
                if (obj["thought"]?.jsonPrimitive?.booleanOrNull == true) { parts += part; continue }
                obj["text"]?.jsonPrimitive?.contentOrNull?.let { t -> text.append(t); onText(t) }
                parts += part
            }
        }
        return buildTurn(parts, text.toString(), blockReason, finishReason)
    }

    internal fun buildTurn(parts: List<JsonElement>, text: String, blockReason: String?, finishReason: String?): Turn.Model {
        val calls = parts.mapNotNull { p ->
            val fc = p.jsonObject["functionCall"]?.jsonObject ?: return@mapNotNull null
            val name = fc["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val args = (fc["args"] as? JsonObject)?.let { fromJsonObject(it) } ?: emptyMap()
            ToolCall(name, args, ToolCall.Source.AI)
        }
        if (calls.isEmpty() && text.isBlank()) {
            if (blockReason != null || finishReason == "SAFETY" || finishReason == "PROHIBITED_CONTENT") {
                throw AiException(Kind.SAFETY_BLOCKED, "Blocked: ${blockReason ?: finishReason}")
            }
            throw AiException(Kind.BAD_RESPONSE, "Gemini returned no text and no action (finishReason=$finishReason)")
        }
        return Turn.Model(text.trim(), calls, JsonArray(parts))
    }

    // ------------------------------------------------------------------ vision
    override suspend fun describeImage(prompt: String, jpeg: ByteArray, systemInstruction: String): String {
        val c = cfg()
        val body = buildJsonObject {
            putJsonObject("systemInstruction") { putJsonArray("parts") { add(buildJsonObject { put("text", systemInstruction) }) } }
            putJsonArray("contents") {
                add(buildJsonObject {
                    put("role", "user")
                    putJsonArray("parts") {
                        add(buildJsonObject {
                            putJsonObject("inline_data") {
                                put("mime_type", "image/jpeg")
                                put("data", Base64.getEncoder().encodeToString(jpeg))
                            }
                        })
                        add(buildJsonObject { put("text", prompt) })
                    }
                })
            }
            putJsonObject("generationConfig") { put("temperature", 0.3); put("maxOutputTokens", 1024) }
        }.toString()
        return withContext(Dispatchers.IO) {
            execute(post("${c.baseUrl}models/${c.model}:generateContent", c.apiKey, body)) { response ->
                val root = json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject
                val parts = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject?.get("content")?.jsonObject?.get("parts")?.jsonArray
                val text = parts?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }?.joinToString("")?.trim()
                if (text.isNullOrBlank()) throw AiException(Kind.BAD_RESPONSE, "No description returned")
                text
            }
        }
    }

    // ------------------------------------------------------------------ model list
    override suspend fun listModels(): List<String> {
        val c = cfg()
        return withContext(Dispatchers.IO) {
            val req = Request.Builder().url("${c.baseUrl}models?pageSize=200").header("x-goog-api-key", c.apiKey).get().build()
            execute(req) { response ->
                val root = json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject
                root["models"]?.jsonArray.orEmpty().mapNotNull { m ->
                    val o = m.jsonObject
                    val methods = o["supportedGenerationMethods"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
                    val name = o["name"]?.jsonPrimitive?.contentOrNull?.removePrefix("models/") ?: return@mapNotNull null
                    name.takeIf { "generateContent" in methods && it.startsWith("gemini") }
                }.sortedWith(compareByDescending<String> { it.contains("flash") }.thenByDescending { it })
            }
        }
    }

    // ------------------------------------------------------------------ HTTP helpers
    private fun post(url: String, key: String, body: String): Request =
        Request.Builder().url(url).header("x-goog-api-key", key).post(body.toRequestBody(jsonType)).build()

    private suspend fun <T> execute(request: Request, handle: suspend (Response) -> T): T {
        val call = client.newCall(request)
        val job = currentCoroutineContext()[Job]
        val handleCancel = job?.invokeOnCompletion { if (it != null) call.cancel() }
        try {
            val response = try { call.execute() } catch (e: IOException) {
                throw AiException(Kind.NETWORK, e.message ?: "Network error", e)
            }
            response.use {
                if (!it.isSuccessful) throw errorFrom(it.code, it.body?.string().orEmpty())
                return try { handle(it) } catch (e: IOException) { throw AiException(Kind.NETWORK, e.message ?: "Stream interrupted", e) }
            }
        } finally {
            handleCancel?.dispose()
        }
    }

    internal fun errorFrom(code: Int, body: String): AiException {
        val message = runCatching {
            json.parseToJsonElement(body).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        }.getOrNull() ?: "HTTP $code"
        val kind = when {
            code == 401 || code == 403 -> Kind.AUTH
            code == 400 && (message.contains("API key", true) || message.contains("API_KEY", true)) -> Kind.AUTH
            code == 404 -> Kind.MODEL_NOT_FOUND
            code == 429 -> Kind.RATE_LIMIT
            code >= 500 -> Kind.SERVER
            else -> Kind.BAD_RESPONSE
        }
        return AiException(kind, message)
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        fun toJson(value: Any?): JsonElement = when (value) {
            null -> JsonNull
            is JsonElement -> value
            is String -> JsonPrimitive(value)
            is Number -> JsonPrimitive(value)
            is Boolean -> JsonPrimitive(value)
            is Map<*, *> -> JsonObject(value.entries.associate { (k, v) -> k.toString() to toJson(v) })
            is Iterable<*> -> JsonArray(value.map { toJson(it) })
            is Array<*> -> JsonArray(value.map { toJson(it) })
            else -> JsonPrimitive(value.toString())
        }

        fun fromJsonObject(obj: JsonObject): Map<String, Any?> = obj.mapValues { (_, v) -> fromJson(v) }

        private fun fromJson(e: JsonElement): Any? = when (e) {
            is JsonNull -> null
            is JsonPrimitive -> when {
                e.isString -> e.content
                e.booleanOrNull != null -> e.booleanOrNull
                e.longOrNull != null -> e.longOrNull
                else -> e.doubleOrNull ?: e.content
            }
            is JsonObject -> fromJsonObject(e)
            is JsonArray -> e.map { fromJson(it) }
        }
    }
}
