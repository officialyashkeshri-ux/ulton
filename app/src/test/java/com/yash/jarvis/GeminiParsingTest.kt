package com.yash.jarvis

import com.yash.jarvis.brain.AiErrorKind
import com.yash.jarvis.brain.AiException
import com.yash.jarvis.brain.GeminiStreamParser
import com.yash.jarvis.brain.JarvisTools
import com.yash.jarvis.brain.ToolCall
import com.yash.jarvis.router.Command
import com.yash.jarvis.router.NavAction
import com.yash.jarvis.router.VolumeAction
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GeminiParsingTest {

    @Test fun streamsTextChunks() {
        val p = GeminiStreamParser()
        p.acceptLine("""data: {"candidates":[{"content":{"role":"model","parts":[{"text":"Hello "}]}}]}""")
        p.acceptLine("")
        p.acceptLine("""data: {"candidates":[{"content":{"role":"model","parts":[{"text":"Yash."}]},"finishReason":"STOP"}]}""")
        val turn = p.finish()
        assertEquals("Hello Yash.", turn.text)
        assertTrue(turn.toolCalls.isEmpty())
        assertEquals("model", turn.modelContent.getString("role"))
    }

    @Test fun parsesFunctionCallAndKeepsSignature() {
        val p = GeminiStreamParser()
        p.acceptLine("""data: {"candidates":[{"content":{"role":"model","parts":[{"functionCall":{"name":"open_app","args":{"app_name":"YouTube"}},"thoughtSignature":"abc"}]}}]}""")
        val turn = p.finish()
        assertEquals(1, turn.toolCalls.size)
        assertEquals("open_app", turn.toolCalls[0].name)
        val part = turn.modelContent.getJSONArray("parts").getJSONObject(0)
        assertEquals("abc", part.getString("thoughtSignature"))
    }

    @Test fun ignoresThoughtParts() {
        val p = GeminiStreamParser()
        p.acceptLine("""data: {"candidates":[{"content":{"parts":[{"text":"thinking...","thought":true},{"text":"Done."}]}}]}""")
        assertEquals("Done.", p.finish().text)
    }

    @Test fun blockedPrompt() {
        val p = GeminiStreamParser()
        p.acceptLine("""data: {"promptFeedback":{"blockReason":"SAFETY"}}""")
        try { p.finish(); fail() } catch (e: AiException) { assertEquals(AiErrorKind.BLOCKED, e.kind) }
    }

    @Test fun httpErrors() {
        assertEquals(AiErrorKind.QUOTA, GeminiStreamParser.errorFor(429, "{}").kind)
        assertEquals(AiErrorKind.AUTH, GeminiStreamParser.errorFor(403, "{}").kind)
        assertEquals(AiErrorKind.AUTH, GeminiStreamParser.errorFor(400, """{"error":{"message":"API key not valid. Please pass a valid API key."}}""").kind)
        assertEquals(AiErrorKind.SERVER, GeminiStreamParser.errorFor(503, "").kind)
    }

    @Test fun toolMapping() {
        assertEquals(Command.OpenApp("Chrome"), JarvisTools.toCommand(ToolCall("open_app", JSONObject("""{"app_name":"Chrome"}"""))))
        assertEquals(Command.Volume(VolumeAction.SET, 30), JarvisTools.toCommand(ToolCall("set_volume", JSONObject("""{"action":"set","percent":30}"""))))
        assertEquals(Command.Navigate(NavAction.HOME), JarvisTools.toCommand(ToolCall("navigate", JSONObject("""{"action":"HOME"}"""))))
        assertEquals(Command.SetAlarm(7, 0, null), JarvisTools.toCommand(ToolCall("set_alarm", JSONObject("""{"hour":7}"""))))
    }

    @Test fun rejectsUnknownOrUnsafeTools() {
        assertNull(JarvisTools.toCommand(ToolCall("run_shell", JSONObject("""{"cmd":"rm -rf /"}"""))))
        assertNull(JarvisTools.toCommand(ToolCall("open_url", JSONObject("""{"url":"javascript:alert(1)"}"""))))
        assertNull(JarvisTools.toCommand(ToolCall("set_volume", JSONObject("""{"action":"EXPLODE"}"""))))
        assertNull(JarvisTools.toCommand(ToolCall("prepare_whatsapp_message", JSONObject("""{"contact":"Rahul"}"""))))
    }

    @Test fun declarationsAreValid() {
        val d = JarvisTools.declarations
        assertTrue(d.length() >= 18)
        for (i in 0 until d.length()) {
            val f = d.getJSONObject(i)
            val name = f.getString("name")
            assertTrue(name.matches(Regex("[a-z_]+")))
        }
    }
}
