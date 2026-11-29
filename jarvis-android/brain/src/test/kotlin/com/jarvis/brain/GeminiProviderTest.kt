package com.jarvis.brain

import com.jarvis.brain.gemini.GeminiConfig
import com.jarvis.brain.gemini.GeminiProvider
import com.jarvis.core.tools.ToolCatalog
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class GeminiProviderTest {
    private lateinit var server: MockWebServer
    private lateinit var provider: GeminiProvider

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
        provider = GeminiProvider({ GeminiConfig("test-key", "gemini-test", server.url("/v1beta/").toString()) })
    }

    @After fun tearDown() { server.shutdown() }

    private fun sse(vararg chunks: String) = MockResponse()
        .setHeader("Content-Type", "text/event-stream")
        .setBody(chunks.joinToString("") { "data: $it\r\n\r\n" })

    private fun request(text: String = "hello") =
        AiRequest("You are JARVIS", listOf(Turn.User(text)), ToolCatalog.all)

    private inline fun expectKind(kind: AiException.Kind, block: () -> Unit) {
        try { block(); fail("Expected AiException $kind") } catch (e: AiException) { assertEquals(kind, e.kind) }
    }

    @Test fun streamsTextAndSendsKeyInHeader() = runBlocking {
        server.enqueue(sse(
            """{"candidates":[{"content":{"role":"model","parts":[{"text":"Hello, "}]}}]}""",
            """{"candidates":[{"content":{"role":"model","parts":[{"text":"I'm JARVIS."}]},"finishReason":"STOP"}]}""",
        ))
        val deltas = mutableListOf<String>()
        val turn = provider.complete(request()) { deltas += it }
        assertEquals("Hello, I'm JARVIS.", turn.text)
        assertEquals(listOf("Hello, ", "I'm JARVIS."), deltas)
        assertTrue(turn.toolCalls.isEmpty())

        val recorded = server.takeRequest()
        assertEquals("/v1beta/models/gemini-test:streamGenerateContent?alt=sse", recorded.path)
        assertEquals("test-key", recorded.getHeader("x-goog-api-key"))
        assertFalse("API key must not be in the URL", recorded.path!!.contains("test-key"))
        val body = Json.parseToJsonElement(recorded.body.readUtf8()).jsonObject
        val decls = body["tools"]!!.jsonArray[0].jsonObject["functionDeclarations"]!!.jsonArray
        assertEquals(ToolCatalog.all.size, decls.size)
        assertEquals("You are JARVIS", body["systemInstruction"]!!.jsonObject["parts"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content)
    }

    @Test fun parsesFunctionCallsAndReplaysThoughtSignature() = runBlocking {
        server.enqueue(sse(
            """{"candidates":[{"content":{"role":"model","parts":[{"functionCall":{"name":"set_alarm","args":{"hour":7,"minute":30}},"thoughtSignature":"sig-123"}]}}]}""",
        ))
        val turn = provider.complete(request("alarm at 7:30"))
        assertEquals(1, turn.toolCalls.size)
        val call = turn.toolCalls[0]
        assertEquals("set_alarm", call.name)
        assertEquals(7, call.int("hour"))
        assertEquals(30, call.int("minute"))
        server.takeRequest()

        // The model turn (with its signature) and our function response must be sent back.
        server.enqueue(sse("""{"candidates":[{"content":{"role":"model","parts":[{"text":"Alarm set."}]}}]}"""))
        val history = listOf(Turn.User("alarm at 7:30"), turn,
            Turn.ToolResponses(listOf(ToolResponse("set_alarm", mapOf("success" to true, "message" to "Alarm set for 7:30 AM.")))))
        val next = provider.complete(AiRequest("sys", history, ToolCatalog.all))
        assertEquals("Alarm set.", next.text)
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("sig-123"))
        assertTrue(body.contains("\"functionResponse\""))
        assertTrue(body.contains("Alarm set for 7:30 AM."))
    }

    @Test fun invalidKeyIsAuthError() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(400)
            .setBody("""{"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","status":"INVALID_ARGUMENT"}}"""))
        expectKind(AiException.Kind.AUTH) { provider.complete(request()) }
    }

    @Test fun rateLimitIsReportedNotRetried() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"message":"Quota exceeded"}}"""))
        expectKind(AiException.Kind.RATE_LIMIT) { provider.complete(request()) }
        assertEquals(1, server.requestCount)
    }

    @Test fun serverErrorsAreRetried() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(sse("""{"candidates":[{"content":{"parts":[{"text":"Recovered."}]}}]}"""))
        assertEquals("Recovered.", provider.complete(request()).text)
        assertEquals(2, server.requestCount)
    }

    @Test fun unknownModelIsReported() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":{"message":"models/x is not found"}}"""))
        expectKind(AiException.Kind.MODEL_NOT_FOUND) { provider.complete(request()) }
    }

    @Test fun networkFailureIsReported() = runBlocking {
        repeat(3) { server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START)) }
        expectKind(AiException.Kind.NETWORK) { provider.complete(request()) }
    }

    @Test fun safetyBlockIsReported() = runBlocking {
        server.enqueue(sse("""{"promptFeedback":{"blockReason":"SAFETY"}}"""))
        expectKind(AiException.Kind.SAFETY_BLOCKED) { provider.complete(request()) }
    }

    @Test fun malformedStreamIsReported() = runBlocking {
        server.enqueue(sse("{not json"))
        expectKind(AiException.Kind.BAD_RESPONSE) { provider.complete(request()) }
    }

    @Test fun missingKeyIsNotConfigured() = runBlocking {
        val p = GeminiProvider({ GeminiConfig("") })
        expectKind(AiException.Kind.NOT_CONFIGURED) { p.complete(request()) }
    }

    @Test fun describesImagesWithInlineJpeg() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"candidates":[{"content":{"parts":[{"text":"You are on the YouTube home page."}]}}]}"""))
        val text = provider.describeImage("What's on my screen?", byteArrayOf(1, 2, 3), "vision rules")
        assertEquals("You are on the YouTube home page.", text)
        val req = server.takeRequest()
        assertEquals("/v1beta/models/gemini-test:generateContent", req.path)
        val body = req.body.readUtf8()
        assertTrue(body.contains("\"mime_type\":\"image/jpeg\""))
        assertTrue(body.contains("\"data\":\"AQID\""))
    }

    @Test fun listsOnlyGeminiChatModels() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"models":[
            {"name":"models/gemini-2.5-pro","supportedGenerationMethods":["generateContent"]},
            {"name":"models/gemini-2.5-flash","supportedGenerationMethods":["generateContent","countTokens"]},
            {"name":"models/text-embedding-004","supportedGenerationMethods":["embedContent"]}]}"""))
        assertEquals(listOf("gemini-2.5-flash", "gemini-2.5-pro"), provider.listModels())
    }

    @Test fun gemini3ModelsGetLowThinking() = runBlocking {
        val p3 = GeminiProvider({ GeminiConfig("test-key", "gemini-3.5-flash", server.url("/v1beta/").toString()) })
        server.enqueue(sse("""{"candidates":[{"content":{"parts":[{"text":"ok"}]}}]}"""))
        p3.complete(request())
        assertTrue(server.takeRequest().body.readUtf8().contains("\"thinkingLevel\":\"low\""))
        server.enqueue(sse("""{"candidates":[{"content":{"parts":[{"text":"ok"}]}}]}"""))
        provider.complete(request()) // gemini-test: no thinking config
        assertFalse(server.takeRequest().body.readUtf8().contains("thinkingLevel"))
        assertEquals("gemini-3.5-flash", GeminiConfig.DEFAULT_MODEL)
    }
}
