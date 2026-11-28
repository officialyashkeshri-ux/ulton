package com.yash.jarvis.memory

/**
 * Blocks passwords, OTPs, PINs, card numbers and similar secrets from ever
 * being written to memory or conversation history.
 */
object SensitiveDataFilter {
    private val keywordPatterns = listOf(
        Regex("""\b(password|passcode|passwd|pass\s*word|pwd)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(otp|one[\s-]?time[\s-]?(password|code)|verification code|auth(entication)? code|2fa)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(pin|upi\s*pin|atm\s*pin|cvv|cvc)\b""", RegexOption.IGNORE_CASE),
        Regex("""पासवर्ड|ओटीपी|पिन"""),
    )
    // 4-8 digit codes standing alone (typical OTP / PIN)
    private val codePattern = Regex("""(?<!\d)\d{4,8}(?!\d)""")
    // 13-19 digit card-like numbers, optionally separated by spaces/dashes
    private val cardPattern = Regex("""(?<!\d)(?:\d[ -]?){13,19}(?!\d)""")

    fun isSensitive(text: String): Boolean {
        if (cardPattern.containsMatchIn(text)) return true
        val mentionsSecret = keywordPatterns.any { it.containsMatchIn(text) }
        if (mentionsSecret) return true
        return false
    }

    /** Replace digit codes with a mask when the text talks about a secret. */
    fun redact(text: String): String {
        var out = cardPattern.replace(text, "[redacted]")
        if (keywordPatterns.any { it.containsMatchIn(out) }) {
            out = codePattern.replace(out, "[redacted]")
        }
        return out
    }
}
