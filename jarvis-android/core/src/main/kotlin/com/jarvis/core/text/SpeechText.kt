package com.jarvis.core.text

/**
 * Collects streamed AI text and releases whole sentences, so JARVIS can start speaking
 * the first sentence while the rest of the answer is still arriving.
 */
class SentenceChunker(private val softLimit: Int = 220) {
    private val buffer = StringBuilder()
    private val boundary = Regex("[.!?।](?=\\s)|\\n")

    fun push(delta: String): List<String> {
        buffer.append(delta)
        val out = mutableListOf<String>()
        while (true) {
            val m = boundary.find(buffer) ?: break
            val end = m.range.last + 1
            val sentence = buffer.substring(0, end)
            buffer.delete(0, end)
            SpeechCleaner.clean(sentence).takeIf { it.isNotBlank() }?.let(out::add)
        }
        if (buffer.length > softLimit) {
            val cut = buffer.lastIndexOfAny(charArrayOf(',', ';', ':')).takeIf { it > 40 } ?: buffer.lastIndexOf(" ")
            if (cut > 0) {
                SpeechCleaner.clean(buffer.substring(0, cut + 1)).takeIf { it.isNotBlank() }?.let(out::add)
                buffer.delete(0, cut + 1)
            }
        }
        return out
    }

    fun flush(): String? {
        val rest = SpeechCleaner.clean(buffer.toString())
        buffer.clear()
        return rest.takeIf { it.isNotBlank() }
    }
}

/** Removes markdown and symbols that sound bad when read aloud. */
object SpeechCleaner {
    fun clean(text: String): String = text
        .replace(Regex("```[\\s\\S]*?```"), " ")
        .replace(Regex("`([^`]*)`"), "$1")
        .replace(Regex("\\[([^]]+)]\\([^)]+\\)"), "$1")
        .replace(Regex("(?m)^\\s*#{1,6}\\s*"), "")
        .replace(Regex("(?m)^\\s*[-*•]\\s+"), "")
        .replace(Regex("[*_~]{1,3}"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
}
