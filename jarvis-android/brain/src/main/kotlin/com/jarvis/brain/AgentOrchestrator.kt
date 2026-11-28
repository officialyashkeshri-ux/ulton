package com.jarvis.brain

import com.jarvis.core.intent.ConversationContext
import com.jarvis.core.intent.LocalIntentParser
import com.jarvis.core.model.Capability
import com.jarvis.core.model.ErrorCode
import com.jarvis.core.model.LanguageMode
import com.jarvis.core.model.ToolCall
import com.jarvis.core.model.ToolExecutor
import com.jarvis.core.model.ToolResult
import com.jarvis.core.safety.ConfirmationAnswer
import com.jarvis.core.safety.ConfirmationParser
import com.jarvis.core.safety.LanguageDetector
import com.jarvis.core.safety.Phrases
import com.jarvis.core.safety.PolicyDecision
import com.jarvis.core.safety.SafetyPolicy
import com.jarvis.core.text.SentenceChunker
import com.jarvis.core.tools.ToolCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Everything the engine needs to show and say while a request is handled. */
sealed interface AgentEvent {
    data object Thinking : AgentEvent
    /** A sentence ready to be spoken (streamed as soon as it is complete). */
    data class Speak(val text: String) : AgentEvent
    data class ToolStarted(val call: ToolCall) : AgentEvent
    data class ToolFinished(val call: ToolCall, val result: ToolResult) : AgentEvent
    data class ConfirmationRequested(val call: ToolCall, val prompt: String) : AgentEvent
    data class PermissionNeeded(val capability: Capability, val explanation: String) : AgentEvent
    data class BrainUnavailable(val reason: String) : AgentEvent
}

data class AgentOutcome(
    val reply: String,
    val usedAi: Boolean,
    val toolResults: List<Pair<ToolCall, ToolResult>> = emptyList(),
    val awaitingConfirmation: Boolean = false,
)

data class AgentSettings(
    val language: LanguageMode = LanguageMode.AUTO,
    /** Run clearly-recognised phone commands locally (instant, works offline). */
    val localFastPath: Boolean = true,
    val memories: List<Pair<String, String>> = emptyList(),
    val now: String = "",
    val deviceContext: String? = null,
    val temperature: Float = 0.6f,
)

/**
 * The task pipeline: understand -> decide tool -> check safety -> check permissions ->
 * execute -> verify -> reply. The AI only *proposes* typed tool calls; this class and the
 * [ToolExecutor] decide whether and how they run.
 */
class AgentOrchestrator(
    private val executor: ToolExecutor,
    private val provider: () -> AiProvider?,
    private val settings: suspend () -> AgentSettings,
    private val maxSteps: Int = 6,
    private val maxHistoryTurns: Int = 30,
) {
    data class Pending(val call: ToolCall, val prompt: String)

    private val mutex = Mutex()
    private val history = ArrayDeque<Turn>()
    val context = ConversationContext()

    @Volatile var pending: Pending? = null
        private set

    fun historySnapshot(): List<Turn> = history.toList()

    fun resetConversation() {
        history.clear(); context.clear(); pending = null
    }

    fun cancelPending() { pending = null }

    /** Rebuilds conversation context from saved transcript text after an app restart. */
    fun restore(turns: List<Pair<Boolean, String>>) {
        history.clear()
        turns.forEach { (isUser, text) -> history.addLast(if (isUser) Turn.User(text) else Turn.Model(text)) }
        trimHistory()
    }

    suspend fun handle(userText: String, emit: (AgentEvent) -> Unit): AgentOutcome = mutex.withLock {
        val s = settings()
        val lang = LanguageDetector.resolve(s.language, userText)
        executor.onRequestLanguage(lang)

        // A pending sensitive action is waiting for "yes" or "no".
        pending?.let { p ->
            when (ConfirmationParser.parse(userText)) {
                ConfirmationAnswer.YES -> {
                    pending = null
                    val result = executeChecked(p.call, emit)
                    return@withLock finishLocal(userText, result.spoken(), emit, listOf(p.call to result))
                }
                ConfirmationAnswer.NO -> {
                    pending = null
                    return@withLock finishLocal(userText, Phrases.cancelled(lang), emit)
                }
                ConfirmationAnswer.UNKNOWN -> {
                    val looksLikeNewRequest = LocalIntentParser.parse(userText, context) != null || userText.trim().split(' ').size > 3
                    if (!looksLikeNewRequest) {
                        val again = Phrases.stillWaiting(lang, p.prompt)
                        emit(AgentEvent.Speak(again))
                        return@withLock AgentOutcome(again, usedAi = false, awaitingConfirmation = true)
                    }
                    pending = null // the user moved on; drop the unconfirmed action
                }
            }
        }

        emit(AgentEvent.Thinking)
        val brain = provider()
        val local = LocalIntentParser.parse(userText, context)

        if (local != null && (s.localFastPath || brain == null)) {
            when (val g = gate(local, lang, emit)) {
                is Gate.Run -> {
                    val result = executeChecked(local, emit)
                    // "open the weather" is not an installed app: let the AI brain interpret it instead.
                    val appNotFound = local.name == ToolCatalog.OPEN_APP && result.error == ErrorCode.NOT_FOUND
                    if (!(appNotFound && brain != null)) {
                        return@withLock finishLocal(userText, result.spoken(), emit, listOf(local to result))
                    }
                }
                is Gate.NeedsConfirmation -> return@withLock finishLocal(userText, g.prompt, emit, awaiting = true)
                is Gate.Blocked -> return@withLock finishLocal(userText, g.reason, emit)
            }
        }

        if (brain == null) {
            return@withLock finishLocal(userText, Phrases.needsAi(lang), emit)
        }

        try {
            agentLoop(brain, userText, lang, s, emit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AiException) {
            // Error recovery: drop the failed user turn, then fall back to the offline parser.
            if (history.lastOrNull() is Turn.User) history.removeLast()
            emit(AgentEvent.BrainUnavailable(e.userMessage()))
            if (local != null) runLocal(userText, local, lang, emit)
            else finishLocal(userText, Phrases.aiUnavailable(lang, e.userMessage()), emit)
        }
    }

    /** Runs a tool picked from the UI (e.g. Automation Center), through the same safety pipeline. */
    suspend fun runDirect(call: ToolCall, emit: (AgentEvent) -> Unit): AgentOutcome = mutex.withLock {
        val lang = settings().language.let { if (it == LanguageMode.AUTO) LanguageMode.ENGLISH else it }
        executor.onRequestLanguage(lang)
        when (val r = gate(call, lang, emit)) {
            is Gate.Run -> {
                val result = executeChecked(call, emit)
                emit(AgentEvent.Speak(result.spoken()))
                AgentOutcome(result.spoken(), usedAi = false, toolResults = listOf(call to result))
            }
            is Gate.NeedsConfirmation -> {
                emit(AgentEvent.Speak(r.prompt)); AgentOutcome(r.prompt, false, awaitingConfirmation = true)
            }
            is Gate.Blocked -> {
                emit(AgentEvent.Speak(r.reason)); AgentOutcome(r.reason, false)
            }
        }
    }

    // ------------------------------------------------------------------ local path
    private suspend fun runLocal(userText: String, call: ToolCall, lang: LanguageMode, emit: (AgentEvent) -> Unit): AgentOutcome =
        when (val g = gate(call, lang, emit)) {
            is Gate.Run -> {
                val result = executeChecked(call, emit)
                finishLocal(userText, result.spoken(), emit, listOf(call to result))
            }
            is Gate.NeedsConfirmation -> finishLocal(userText, g.prompt, emit, awaiting = true)
            is Gate.Blocked -> finishLocal(userText, g.reason, emit)
        }

    private fun finishLocal(
        userText: String,
        reply: String,
        emit: (AgentEvent) -> Unit,
        results: List<Pair<ToolCall, ToolResult>> = emptyList(),
        awaiting: Boolean = false,
    ): AgentOutcome {
        // Keep the AI brain aware of what happened offline, so later follow-ups make sense.
        history.addLast(Turn.User(userText))
        history.addLast(Turn.Model(reply))
        trimHistory()
        emit(AgentEvent.Speak(reply))
        return AgentOutcome(reply, usedAi = false, toolResults = results, awaitingConfirmation = awaiting)
    }

    // ------------------------------------------------------------------ AI path
    private suspend fun agentLoop(
        brain: AiProvider,
        userText: String,
        lang: LanguageMode,
        s: AgentSettings,
        emit: (AgentEvent) -> Unit,
    ): AgentOutcome {
        history.addLast(Turn.User(userText))
        trimHistory()
        val system = PromptBuilder.system(lang, s.memories, s.now, deviceContext = s.deviceContext)
        val spoken = StringBuilder()
        val results = mutableListOf<Pair<ToolCall, ToolResult>>()

        repeat(maxSteps) {
            val chunker = SentenceChunker()
            val say: (String) -> Unit = { sentence -> spoken.append(sentence).append(' '); emit(AgentEvent.Speak(sentence)) }
            val turn = brain.complete(AiRequest(system, history.toList(), ToolCatalog.all, s.temperature)) { delta ->
                chunker.push(delta).forEach(say)
            }
            chunker.flush()?.let(say)
            history.addLast(turn)

            if (turn.toolCalls.isEmpty()) {
                return AgentOutcome(spoken.toString().trim().ifBlank { turn.text }, usedAi = true, toolResults = results)
            }

            val responses = mutableListOf<ToolResponse>()
            var confirmationPrompt: String? = null
            for (call in turn.toolCalls) {
                when (val g = gate(call, lang, emit)) {
                    is Gate.Run -> {
                        val result = executeChecked(call, emit)
                        results += call to result
                        responses += ToolResponse(call.name, payload(result))
                    }
                    is Gate.NeedsConfirmation -> {
                        confirmationPrompt = g.prompt
                        responses += ToolResponse(call.name, mapOf(
                            "status" to "awaiting_user_confirmation",
                            "note" to "The app is asking the user to confirm out loud. Do not call this again.",
                        ))
                    }
                    is Gate.Blocked -> responses += ToolResponse(call.name, mapOf("status" to "blocked", "reason" to g.reason))
                }
            }
            history.addLast(Turn.ToolResponses(responses))

            confirmationPrompt?.let { prompt ->
                history.addLast(Turn.Model(prompt))
                say(prompt)
                return AgentOutcome(spoken.toString().trim(), usedAi = true, toolResults = results, awaitingConfirmation = true)
            }
        }
        val fallback = results.lastOrNull()?.second?.spoken() ?: Phrases.done(lang)
        history.addLast(Turn.Model(fallback))
        emit(AgentEvent.Speak(fallback))
        return AgentOutcome(fallback, usedAi = true, toolResults = results)
    }

    // ------------------------------------------------------------------ safety + permissions + execution
    private sealed interface Gate {
        data object Run : Gate
        data class NeedsConfirmation(val prompt: String) : Gate
        data class Blocked(val reason: String) : Gate
    }

    private fun gate(call: ToolCall, lang: LanguageMode, emit: (AgentEvent) -> Unit): Gate =
        when (val d = SafetyPolicy.assess(call, lang)) {
            PolicyDecision.Allow -> Gate.Run
            is PolicyDecision.Block -> Gate.Blocked(d.reason)
            is PolicyDecision.Confirm -> {
                pending = Pending(call, d.prompt)
                emit(AgentEvent.ConfirmationRequested(call, d.prompt))
                Gate.NeedsConfirmation(d.prompt)
            }
        }

    private suspend fun executeChecked(call: ToolCall, emit: (AgentEvent) -> Unit): ToolResult {
        val missing = executor.missingRequirements(call)
        if (missing.isNotEmpty()) {
            val first = missing.first()
            emit(AgentEvent.PermissionNeeded(first.capability, first.explanation))
            val result = ToolResult.fail(first.explanation, ErrorCode.PERMISSION_MISSING, missing = first.capability)
            emit(AgentEvent.ToolFinished(call, result))
            return result
        }
        emit(AgentEvent.ToolStarted(call))
        val result = try {
            executor.execute(call)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            ToolResult.fail("Android blocked that action: ${e.message ?: "permission denied"}.", ErrorCode.PERMISSION_MISSING)
        } catch (e: Exception) {
            ToolResult.fail("That didn't work: ${e.message ?: e.javaClass.simpleName}.", ErrorCode.FAILED)
        }
        context.record(call, result)
        emit(AgentEvent.ToolFinished(call, result))
        return result
    }

    private fun payload(r: ToolResult): Map<String, Any?> = buildMap {
        put("success", r.success)
        put("message", r.message)
        if (r.data.isNotEmpty()) put("data", r.data)
        r.error?.let { put("error", it.name) }
        r.suggestion?.let { put("suggestion", it) }
        put("verified", r.verified)
    }

    private fun trimHistory() {
        while (history.size > maxHistoryTurns) history.removeFirst()
        // Never start with a tool response or model turn: Gemini needs a user text turn first.
        while (history.isNotEmpty() && history.first() !is Turn.User) history.removeFirst()
    }
}
