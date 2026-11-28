package com.jarvis.brain

import com.jarvis.core.model.Capability
import com.jarvis.core.model.ErrorCode
import com.jarvis.core.model.LanguageMode
import com.jarvis.core.model.Requirement
import com.jarvis.core.model.ToolCall
import com.jarvis.core.model.ToolExecutor
import com.jarvis.core.model.ToolResult
import com.jarvis.core.tools.ToolCatalog as T
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeExecutor : ToolExecutor {
    val executed = mutableListOf<ToolCall>()
    var missing: Map<String, Requirement> = emptyMap()
    var installedApps = setOf("youtube", "chrome", "whatsapp")

    override fun missingRequirements(call: ToolCall) = listOfNotNull(missing[call.name])

    override suspend fun execute(call: ToolCall): ToolResult {
        executed += call
        return when (call.name) {
            T.OPEN_APP -> {
                val app = call.string("app_name")!!.lowercase()
                if (app in installedApps) ToolResult.ok("Opening $app.", mapOf("app" to app), verified = true)
                else ToolResult.fail("I couldn't find an app called $app.", ErrorCode.NOT_FOUND)
            }
            T.DRAFT_WHATSAPP -> ToolResult.ok("Message sent to ${call.string("contact_name")}.", verified = true)
            else -> ToolResult.ok("Done ${call.name}.")
        }
    }
}

/** Scripted AI: returns queued turns and records what it was sent. */
private class FakeAi(vararg turns: Any) : AiProvider {
    val queue = ArrayDeque(turns.toList())
    val requests = mutableListOf<AiRequest>()
    override val displayName = "fake"
    override suspend fun complete(request: AiRequest, onTextDelta: (String) -> Unit): Turn.Model {
        requests += request
        return when (val next = queue.removeFirst()) {
            is AiException -> throw next
            is Turn.Model -> { if (next.text.isNotBlank()) onTextDelta(next.text); next }
            else -> error("bad script")
        }
    }
    override suspend fun describeImage(prompt: String, jpeg: ByteArray, systemInstruction: String) = "image"
    override suspend fun listModels() = listOf("fake")
}

class AgentOrchestratorTest {
    private val exec = FakeExecutor()
    private fun orchestrator(ai: AiProvider?, fastPath: Boolean = true) =
        AgentOrchestrator(exec, { ai }, { AgentSettings(LanguageMode.AUTO, fastPath, now = "Monday 10:00") })

    private fun run(o: AgentOrchestrator, text: String, events: MutableList<AgentEvent> = mutableListOf()) =
        runBlocking { o.handle(text) { events += it } }

    @Test fun phoneCommandsWorkOfflineWithoutAnAiKey() {
        val o = orchestrator(ai = null)
        val out = run(o, "Open YouTube")
        assertEquals("Opening youtube.", out.reply)
        assertFalse(out.usedAi)
        assertEquals(T.OPEN_APP, exec.executed.single().name)
    }

    @Test fun briefExampleConversationWithFollowUps() {
        val o = orchestrator(ai = null)
        run(o, "Hey Jarvis, open YouTube")
        run(o, "Find Minecraft survival videos")
        val events = mutableListOf<AgentEvent>()
        run(o, "Actually, open Chrome instead", events)
        assertEquals(listOf(T.OPEN_APP, T.SEARCH_YOUTUBE, T.OPEN_APP), exec.executed.map { it.name })
        assertEquals("minecraft survival videos", exec.executed[1].string("query"))
        assertEquals(true, exec.executed[2].args["switch"])
    }

    @Test fun aiUsesToolsThenAnswers() {
        val ai = FakeAi(
            Turn.Model("", listOf(ToolCall(T.SET_TIMER, mapOf("seconds" to 600L), ToolCall.Source.AI))),
            Turn.Model("Your pasta timer is set for ten minutes."),
        )
        val o = orchestrator(ai, fastPath = false)
        val out = run(o, "remind me when my pasta is done in ten minutes")
        assertTrue(out.usedAi)
        assertEquals("Your pasta timer is set for ten minutes.", out.reply)
        assertEquals(T.SET_TIMER, exec.executed.single().name)
        val second = ai.requests[1].history
        assertTrue(second.last() is Turn.ToolResponses)
        assertEquals(true, (second.last() as Turn.ToolResponses).responses.single().payload["success"])
    }

    @Test fun messagesWaitForSpokenConfirmation() {
        val ai = FakeAi(
            Turn.Model("", listOf(ToolCall(T.DRAFT_WHATSAPP, mapOf("contact_name" to "Rahul", "message" to "Running late"), ToolCall.Source.AI))),
        )
        val o = orchestrator(ai, fastPath = false)
        val events = mutableListOf<AgentEvent>()
        val out = run(o, "tell rahul on whatsapp I'm running late", events)
        assertTrue(out.awaitingConfirmation)
        assertTrue(exec.executed.isEmpty())
        assertTrue(events.any { it is AgentEvent.ConfirmationRequested })

        val yes = run(o, "haan bhej do")
        assertEquals("Message sent to Rahul.", yes.reply)
        assertEquals(T.DRAFT_WHATSAPP, exec.executed.single().name)
    }

    @Test fun sayingNoCancelsTheMessage() {
        val o = orchestrator(ai = null)
        val out = run(o, "send a whatsapp message to Rahul saying hello")
        assertTrue(out.awaitingConfirmation)
        val no = run(o, "no, don't")
        assertEquals("Okay, cancelled.", no.reply)
        assertTrue(exec.executed.isEmpty())
        assertEquals(null, o.pending)
    }

    @Test fun missingPermissionIsExplainedAndNothingRuns() {
        exec.missing = mapOf(T.DIAL to Requirement(Capability.CONTACTS, "I need contacts permission to find Priya."))
        val o = orchestrator(ai = null)
        val events = mutableListOf<AgentEvent>()
        val out = run(o, "call Priya", events)
        assertEquals("I need contacts permission to find Priya.", out.reply)
        assertTrue(exec.executed.isEmpty())
        assertTrue(events.any { it is AgentEvent.PermissionNeeded && it.capability == Capability.CONTACTS })
    }

    @Test fun aiCannotRunUnknownOrDangerousTools() {
        val ai = FakeAi(
            Turn.Model("", listOf(ToolCall("run_shell", mapOf("command" to "rm -rf /sdcard"), ToolCall.Source.AI))),
            Turn.Model("I can't run commands on your phone."),
        )
        val o = orchestrator(ai, fastPath = false)
        val out = run(o, "delete everything on my sdcard with a shell command")
        assertTrue(exec.executed.isEmpty())
        assertEquals("I can't run commands on your phone.", out.reply)
        val responses = (ai.requests[1].history.last() as Turn.ToolResponses).responses
        assertEquals("blocked", responses.single().payload["status"])
    }

    @Test fun networkFailureFallsBackToOfflineCommands() {
        val ai = FakeAi(AiException(AiException.Kind.NETWORK, "offline"))
        val o = orchestrator(ai, fastPath = false)
        val events = mutableListOf<AgentEvent>()
        val out = run(o, "turn on the flashlight", events)
        assertEquals(T.FLASHLIGHT, exec.executed.single().name)
        assertFalse(out.usedAi)
        assertTrue(events.any { it is AgentEvent.BrainUnavailable })
    }

    @Test fun aiFailureOnAQuestionIsExplainedHonestly() {
        val ai = FakeAi(AiException(AiException.Kind.RATE_LIMIT, "quota"))
        val o = orchestrator(ai)
        val out = run(o, "what is the capital of France")
        assertTrue(out.reply.contains("usage limit"))
        // History stays well-formed: the failed question is followed by JARVIS's explanation.
        val h = o.historySnapshot()
        assertEquals(2, h.size)
        assertTrue(h.last() is Turn.Model)
    }

    @Test fun questionsWithoutKeyExplainWhatIsNeeded() {
        val out = run(orchestrator(ai = null), "tell me a joke")
        assertTrue(out.reply.contains("Gemini"))
    }

    @Test fun unknownAppFallsBackToTheAiBrain() {
        val ai = FakeAi(Turn.Model("It's 24 degrees and sunny right now."))
        val o = orchestrator(ai)
        val out = run(o, "open the weather")
        assertTrue(out.usedAi)
        assertEquals("It's 24 degrees and sunny right now.", out.reply)
        // The failed lookup must not be spoken before the AI answer.
        assertEquals(1, ai.requests.size)
    }

    @Test fun offlineActionsStayInAiContext() {
        val ai = FakeAi(Turn.Model("You opened YouTube a moment ago."))
        val o = orchestrator(ai)
        run(o, "open youtube")
        run(o, "what did I just ask you to do?")
        val history = ai.requests.single().history
        assertTrue(history.any { it is Turn.User && it.text == "open youtube" })
        assertTrue(history.any { it is Turn.Model && it.text.contains("Opening youtube") })
    }

    @Test fun hindiConfirmationPromptForHindiRequest() {
        val o = orchestrator(ai = null)
        val out = run(o, "राहुल को मैसेज भेजो कि मैं आ रहा हूँ")
        assertTrue(out.awaitingConfirmation)
        assertTrue(out.reply.contains("भेज दूँ"))
    }
}
