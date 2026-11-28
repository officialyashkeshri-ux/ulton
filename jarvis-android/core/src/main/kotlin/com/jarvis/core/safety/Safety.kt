package com.jarvis.core.safety

import com.jarvis.core.model.LanguageMode
import com.jarvis.core.model.RiskLevel
import com.jarvis.core.model.ToolCall
import com.jarvis.core.tools.ToolCatalog

/** Detects secrets so they are never stored in memory or history. */
object SensitiveDataFilter {
    private val keywords = TextNormalizer.wordRegex(
        "password|passcode|passwd|pass word|pin|otp|one[- ]time|verification code|cvv|cvc|secret|" +
            "security code|auth code|2fa|upi pin|atm pin|login code|पासवर्ड|ओटीपी|पिन",
    )
    // 13-19 digit card-like numbers, optionally grouped with spaces or dashes.
    private val cardNumber = Regex("\\b(?:\\d[ -]?){13,19}\\b")
    // Standalone 4-8 digit codes next to words like "code".
    private val shortCode = Regex("\\b\\d{4,8}\\b")
    private val codeContext = TextNormalizer.wordRegex("code|otp|pin|कोड")

    fun containsSensitive(text: String): Boolean {
        if (keywords.containsMatchIn(text)) return true
        if (cardNumber.containsMatchIn(text)) return true
        if (codeContext.containsMatchIn(text) && shortCode.containsMatchIn(text)) return true
        return false
    }

    /** Hides one-time codes (e.g. in notifications) while keeping the rest readable. */
    fun redactCodes(text: String): String {
        var out = cardNumber.replace(text, "[hidden number]")
        if (keywords.containsMatchIn(out) || codeContext.containsMatchIn(out)) {
            out = shortCode.replace(out, "[hidden code]")
        }
        return out
    }
}

sealed interface PolicyDecision {
    data object Allow : PolicyDecision
    data class Confirm(val prompt: String) : PolicyDecision
    data class Block(val reason: String) : PolicyDecision
}

/**
 * Decides if an action may run straight away, needs a spoken "yes", or must be refused.
 * This runs for every call, including those requested by the AI.
 */
object SafetyPolicy {
    private val riskyTapWords = TextNormalizer.wordRegex(
        "buy|pay|payment|purchase|order|checkout|place order|subscribe|delete|remove|uninstall|install|" +
            "transfer|send money|send|confirm|submit|book|donate|sign out|log ?out|reset|erase|format|" +
            "खरीदें|खरीदो|भुगतान|हटाएं|हटाओ|डिलीट|भेजें|पे करें",
    )

    fun assess(call: ToolCall, language: LanguageMode = LanguageMode.ENGLISH): PolicyDecision {
        val spec = ToolCatalog.get(call.name) ?: return PolicyDecision.Block("JARVIS has no action called '${call.name}'.")
        when (call.name) {
            ToolCatalog.REMEMBER -> {
                val text = "${call.string("key").orEmpty()} ${call.string("value").orEmpty()}"
                if (SensitiveDataFilter.containsSensitive(text)) {
                    return PolicyDecision.Block("For your safety I never store passwords, PINs, OTPs or card numbers.")
                }
            }
            ToolCatalog.OPEN_URL -> {
                val url = call.string("url").orEmpty().lowercase()
                if (!(url.startsWith("https://") || url.startsWith("http://"))) {
                    return PolicyDecision.Block("I only open normal web links that start with http or https.")
                }
            }
            ToolCatalog.TYPE_TEXT -> {
                if (SensitiveDataFilter.containsSensitive(call.string("text").orEmpty())) {
                    return PolicyDecision.Confirm(Phrases.confirmType(language))
                }
            }
            ToolCatalog.CLICK -> {
                val target = call.string("target").orEmpty()
                if (riskyTapWords.containsMatchIn(target)) {
                    return PolicyDecision.Confirm(Phrases.confirmTap(language, target))
                }
            }
        }
        return when (spec.risk) {
            RiskLevel.SAFE -> PolicyDecision.Allow
            RiskLevel.BLOCKED -> PolicyDecision.Block("That action is not allowed.")
            RiskLevel.CONFIRM -> PolicyDecision.Confirm(confirmationPrompt(call, language))
        }
    }

    private fun confirmationPrompt(call: ToolCall, language: LanguageMode): String = when (call.name) {
        ToolCatalog.DRAFT_WHATSAPP -> Phrases.confirmWhatsApp(
            language, call.string("contact_name").orEmpty(), call.string("message").orEmpty(),
        )
        else -> Phrases.confirmGeneric(language)
    }
}

enum class ConfirmationAnswer { YES, NO, UNKNOWN }

/** Understands yes / no replies in English, Hindi and Hinglish. */
object ConfirmationParser {
    private val no = listOf(
        "no", "nope", "nah", "cancel", "stop", "don't", "dont", "do not", "never mind", "nevermind", "abort",
        "nahi", "nahin", "nai", "mat", "mat karo", "rehne do", "rahne do", "ruko", "ruk jao", "band karo",
        "नहीं", "नही", "मत", "रहने दो", "रुको", "रद्द", "कैंसल",
    )
    private val yes = listOf(
        "yes", "yeah", "yep", "yup", "sure", "ok", "okay", "confirm", "confirmed", "do it", "send it", "go ahead",
        "please do", "correct", "right", "affirmative", "send", "haan", "han", "haa", "ha", "haanji", "haan ji", "ji",
        "ji haan", "bilkul", "theek hai", "thik hai", "theek", "bhej do", "bhejo", "kar do", "karo",
        "हाँ", "हां", "हा", "जी", "जी हाँ", "बिल्कुल", "ठीक है", "भेज दो", "भेजो", "कर दो",
    )

    fun parse(text: String): ConfirmationAnswer {
        val t = " " + TextNormalizer.normalize(text) + " "
        if (no.any { t.contains(" $it ") }) return ConfirmationAnswer.NO
        if (yes.any { t.contains(" $it ") }) return ConfirmationAnswer.YES
        return ConfirmationAnswer.UNKNOWN
    }
}

/** Shared text clean-up used by the parsers. */
object TextNormalizer {
    private val punctuation = Regex("[\\p{Punct}।॥“”‘’«»¿¡]")
    private val spaces = Regex("\\s+")

    fun normalize(text: String): String = text
        .lowercase()
        .replace("’", "'")
        .replace(Regex("(?<=\\w)'(?=\\w)"), "") // don't -> dont
        .replace(punctuation, " ")
        .replace(spaces, " ")
        .trim()

    fun containsDevanagari(text: String): Boolean = text.any { it in 'ऀ'..'ॿ' }

    /**
     * Whole-word regex that also works for Hindi. Java's \\b treats Devanagari vowel signs as
     * non-word characters, so it would split words like "ओटीपी"; letters, marks and digits are used instead.
     */
    fun wordRegex(alternatives: String): Regex =
        Regex("(?<![\\p{L}\\p{M}\\p{N}])(?:$alternatives)(?![\\p{L}\\p{M}\\p{N}])", RegexOption.IGNORE_CASE)
}
