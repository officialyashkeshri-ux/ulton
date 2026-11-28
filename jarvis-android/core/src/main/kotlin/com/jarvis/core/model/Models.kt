package com.jarvis.core.model

/** Language the user wants JARVIS to listen and reply in. */
enum class LanguageMode(val code: String, val label: String) {
    AUTO("auto", "Auto (match me)"),
    ENGLISH("en", "English"),
    HINDI("hi", "हिन्दी (Hindi)"),
    HINGLISH("hinglish", "Hinglish");

    companion object {
        fun fromCode(code: String?): LanguageMode = entries.firstOrNull { it.code == code } ?: AUTO
    }
}

/** How risky a tool call is. Decides whether JARVIS needs an explicit "yes" first. */
enum class RiskLevel { SAFE, CONFIRM, BLOCKED }

/** Android capabilities a tool may depend on. Used for the permission check step. */
enum class Capability(val label: String) {
    MICROPHONE("Microphone"),
    CONTACTS("Contacts"),
    ACCESSIBILITY("Accessibility service"),
    NOTIFICATION_ACCESS("Notification access"),
    SCREEN_CAPTURE("Screen capture"),
    SCREEN_VISION_ENABLED("Screen vision (Privacy Center)"),
    NOTIFICATION_READING_ENABLED("Notification reading (Privacy Center)"),
    MEMORY_ENABLED("Memory (Memory Center)"),
    AI_BRAIN("Gemini API key"),
}

enum class ParamType(val schemaType: String) {
    STRING("string"), INTEGER("integer"), NUMBER("number"), BOOLEAN("boolean")
}

data class ParamSpec(
    val name: String,
    val type: ParamType,
    val description: String,
    val required: Boolean = false,
    val enumValues: List<String>? = null,
)

data class ToolSpec(
    val name: String,
    val description: String,
    val params: List<ParamSpec> = emptyList(),
    val risk: RiskLevel = RiskLevel.SAFE,
    val capabilities: Set<Capability> = emptySet(),
)

/** A request to run one tool. Args hold only String, Number or Boolean values. */
data class ToolCall(
    val name: String,
    val args: Map<String, Any?> = emptyMap(),
    /** Where this call came from, for logging and transparency. */
    val source: Source = Source.LOCAL_PARSER,
) {
    enum class Source { LOCAL_PARSER, AI, USER_UI }

    fun string(key: String): String? = args[key]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
    fun int(key: String): Int? = when (val v = args[key]) {
        is Number -> v.toInt()
        is String -> v.trim().toDoubleOrNull()?.toInt()
        else -> null
    }
    fun bool(key: String): Boolean = when (val v = args[key]) {
        is Boolean -> v
        is String -> v.equals("true", ignoreCase = true)
        else -> false
    }

    fun summary(): String = if (args.isEmpty()) name else
        name + args.entries.joinToString(prefix = "(", postfix = ")") { "${it.key}=${it.value}" }
}

enum class ErrorCode {
    PERMISSION_MISSING,
    DISABLED_BY_USER,
    NOT_FOUND,
    UNSUPPORTED,
    INVALID_ARGUMENT,
    BLOCKED_BY_POLICY,
    CANCELLED,
    FAILED,
}

data class ToolResult(
    val success: Boolean,
    /** Short sentence JARVIS can speak as-is. */
    val message: String,
    val data: Map<String, Any?> = emptyMap(),
    val error: ErrorCode? = null,
    /** A safe alternative the user can try when this failed. */
    val suggestion: String? = null,
    /** Missing capability, so the UI can offer a button to fix it. */
    val missing: Capability? = null,
    /** True when the result was checked after acting (STEP 7 of the pipeline). */
    val verified: Boolean = false,
) {
    fun spoken(): String = if (suggestion.isNullOrBlank()) message else "$message $suggestion"

    companion object {
        fun ok(message: String, data: Map<String, Any?> = emptyMap(), verified: Boolean = false) =
            ToolResult(true, message, data, verified = verified)

        fun fail(
            message: String,
            error: ErrorCode = ErrorCode.FAILED,
            suggestion: String? = null,
            missing: Capability? = null,
        ) = ToolResult(false, message, error = error, suggestion = suggestion, missing = missing)
    }
}

/** A permission or setting a tool needs before it can run. */
data class Requirement(val capability: Capability, val explanation: String)

/** The Android side implements this. The AI brain never touches Android directly. */
interface ToolExecutor {
    /** STEP 5: which requirements are not met for this call (empty = ready). */
    fun missingRequirements(call: ToolCall): List<Requirement>

    /** STEP 6 + 7: run the action and verify the outcome where Android allows it. */
    suspend fun execute(call: ToolCall): ToolResult

    /** Language the user spoke in for the current request, so spoken results match it. */
    fun onRequestLanguage(language: LanguageMode) {}
}
