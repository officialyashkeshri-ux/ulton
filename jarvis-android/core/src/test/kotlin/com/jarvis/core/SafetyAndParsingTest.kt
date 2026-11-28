package com.jarvis.core

import com.jarvis.core.intent.AppEntry
import com.jarvis.core.intent.AppMatcher
import com.jarvis.core.intent.NumberParsing
import com.jarvis.core.model.LanguageMode
import com.jarvis.core.model.ToolCall
import com.jarvis.core.safety.ConfirmationAnswer
import com.jarvis.core.safety.ConfirmationParser
import com.jarvis.core.safety.LanguageDetector
import com.jarvis.core.safety.PolicyDecision
import com.jarvis.core.safety.SafetyPolicy
import com.jarvis.core.safety.SensitiveDataFilter
import com.jarvis.core.text.SentenceChunker
import com.jarvis.core.text.SpeechCleaner
import com.jarvis.core.tools.ToolCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyAndParsingTest {

    @Test fun whatsappAlwaysNeedsConfirmation() {
        val d = SafetyPolicy.assess(ToolCall(ToolCatalog.DRAFT_WHATSAPP, mapOf("contact_name" to "Rahul", "message" to "hi")))
        assertTrue(d is PolicyDecision.Confirm)
        assertTrue((d as PolicyDecision.Confirm).prompt.contains("Rahul"))
    }

    @Test fun riskyTapsNeedConfirmation() {
        assertTrue(SafetyPolicy.assess(ToolCall(ToolCatalog.CLICK, mapOf("target" to "Place order"))) is PolicyDecision.Confirm)
        assertTrue(SafetyPolicy.assess(ToolCall(ToolCatalog.CLICK, mapOf("target" to "Delete"))) is PolicyDecision.Confirm)
        assertTrue(SafetyPolicy.assess(ToolCall(ToolCatalog.CLICK, mapOf("target" to "Buy now"))) is PolicyDecision.Confirm)
        assertTrue(SafetyPolicy.assess(ToolCall(ToolCatalog.CLICK, mapOf("target" to "अभी खरीदें"))) is PolicyDecision.Confirm)
        assertEquals(PolicyDecision.Allow, SafetyPolicy.assess(ToolCall(ToolCatalog.CLICK, mapOf("target" to "Settings"))))
    }

    @Test fun unknownToolsAndBadUrlsAreBlocked() {
        assertTrue(SafetyPolicy.assess(ToolCall("run_shell", mapOf("cmd" to "rm -rf /"))) is PolicyDecision.Block)
        assertTrue(SafetyPolicy.assess(ToolCall(ToolCatalog.OPEN_URL, mapOf("url" to "javascript:alert(1)"))) is PolicyDecision.Block)
        assertTrue(SafetyPolicy.assess(ToolCall(ToolCatalog.OPEN_URL, mapOf("url" to "file:///sdcard/x"))) is PolicyDecision.Block)
        assertEquals(PolicyDecision.Allow, SafetyPolicy.assess(ToolCall(ToolCatalog.OPEN_URL, mapOf("url" to "https://example.com"))))
    }

    @Test fun secretsAreNeverRemembered() {
        assertTrue(SafetyPolicy.assess(ToolCall(ToolCatalog.REMEMBER, mapOf("key" to "bank password", "value" to "hunter2"))) is PolicyDecision.Block)
        assertTrue(SafetyPolicy.assess(ToolCall(ToolCatalog.REMEMBER, mapOf("key" to "otp", "value" to "482913"))) is PolicyDecision.Block)
        assertTrue(SafetyPolicy.assess(ToolCall(ToolCatalog.REMEMBER, mapOf("key" to "card", "value" to "4111 1111 1111 1111"))) is PolicyDecision.Block)
        assertTrue(SafetyPolicy.assess(ToolCall(ToolCatalog.REMEMBER, mapOf("key" to "मेरा ओटीपी", "value" to "1234"))) is PolicyDecision.Block)
        assertEquals(PolicyDecision.Allow, SafetyPolicy.assess(ToolCall(ToolCatalog.REMEMBER, mapOf("key" to "favorite color", "value" to "blue"))))
    }

    @Test fun sensitiveFilterAndRedaction() {
        assertTrue(SensitiveDataFilter.containsSensitive("Your OTP is 482913"))
        assertTrue(SensitiveDataFilter.containsSensitive("my upi pin is 1234"))
        assertFalse(SensitiveDataFilter.containsSensitive("Meeting at 1030 tomorrow"))
        assertEquals("Your OTP is [hidden code]. Do not share.", SensitiveDataFilter.redactCodes("Your OTP is 482913. Do not share."))
        assertEquals("Lunch at 1300?", SensitiveDataFilter.redactCodes("Lunch at 1300?"))
    }

    @Test fun confirmationAnswersInThreeLanguages() {
        listOf("yes", "Yes, send it", "haan", "haan bhej do", "हाँ", "ठीक है", "ok go ahead", "ji").forEach {
            assertEquals(it, ConfirmationAnswer.YES, ConfirmationParser.parse(it))
        }
        listOf("no", "don't send it", "nahi", "mat bhejo", "नहीं", "cancel", "rehne do").forEach {
            assertEquals(it, ConfirmationAnswer.NO, ConfirmationParser.parse(it))
        }
        assertEquals(ConfirmationAnswer.UNKNOWN, ConfirmationParser.parse("what's the weather"))
    }

    @Test fun languageDetection() {
        assertEquals(LanguageMode.HINDI, LanguageDetector.resolve(LanguageMode.AUTO, "यूट्यूब खोलो"))
        assertEquals(LanguageMode.HINGLISH, LanguageDetector.resolve(LanguageMode.AUTO, "youtube kholo"))
        assertEquals(LanguageMode.HINGLISH, LanguageDetector.resolve(LanguageMode.AUTO, "mujhe batao aaj kya hai"))
        assertEquals(LanguageMode.ENGLISH, LanguageDetector.resolve(LanguageMode.AUTO, "open youtube for me"))
        assertEquals(LanguageMode.HINDI, LanguageDetector.resolve(LanguageMode.HINDI, "open youtube"))
    }

    @Test fun durations() {
        assertEquals(300, NumberParsing.parseDurationSeconds("5 minutes"))
        assertEquals(300, NumberParsing.parseDurationSeconds("5min"))
        assertEquals(90, NumberParsing.parseDurationSeconds("1 minute 30 seconds"))
        assertEquals(5400, NumberParsing.parseDurationSeconds("dedh ghanta"))
        assertEquals(1800, NumberParsing.parseDurationSeconds("आधा घंटा"))
        assertEquals(3600, NumberParsing.parseDurationSeconds("an hour"))
        assertNull(NumberParsing.parseDurationSeconds("do it now"))
        assertEquals("1 hour 30 minutes", NumberParsing.spokenDuration(5400))
    }

    @Test fun clockTimes() {
        assertEquals(NumberParsing.ClockTime(7, 30), NumberParsing.parseClockTime("7:30 am"))
        assertEquals(NumberParsing.ClockTime(19, 15), NumberParsing.parseClockTime("7 15 pm"))
        assertEquals(NumberParsing.ClockTime(0, 0), NumberParsing.parseClockTime("12 am"))
        assertEquals(NumberParsing.ClockTime(2, 0), NumberParsing.parseClockTime("raat 2 baje"))
        assertEquals(NumberParsing.ClockTime(21, 0), NumberParsing.parseClockTime("raat 9 baje"))
        assertEquals(NumberParsing.ClockTime(5, 45), NumberParsing.parseClockTime("paune 6 baje"))
        assertEquals(NumberParsing.ClockTime(6, 15), NumberParsing.parseClockTime("सवा छह बजे"))
        assertEquals("7:30 AM", NumberParsing.ClockTime(7, 30).spoken())
    }

    @Test fun appMatching() {
        val apps = listOf(
            AppEntry("YouTube", "com.google.android.youtube"),
            AppEntry("YouTube Music", "com.google.android.apps.youtube.music"),
            AppEntry("WhatsApp", "com.whatsapp"),
            AppEntry("Chrome", "com.android.chrome"),
            AppEntry("Settings", "com.android.settings"),
            AppEntry("Instagram", "com.instagram.android"),
            AppEntry("Calculator", "com.google.android.calculator"),
        )
        assertEquals("com.google.android.youtube", AppMatcher.match("youtube", apps)?.packageName)
        assertEquals("com.google.android.youtube", AppMatcher.match("यूट्यूब", apps)?.packageName)
        assertEquals("com.google.android.apps.youtube.music", AppMatcher.match("youtube music", apps)?.packageName)
        assertEquals("com.whatsapp", AppMatcher.match("whats app", apps)?.packageName)
        assertEquals("com.whatsapp", AppMatcher.match("व्हाट्सएप", apps)?.packageName)
        assertEquals("com.android.chrome", AppMatcher.match("google chrome", apps)?.packageName)
        assertEquals("com.instagram.android", AppMatcher.match("insta", apps)?.packageName)
        assertEquals("com.google.android.calculator", AppMatcher.match("calculater", apps)?.packageName)
        assertEquals("com.android.settings", AppMatcher.match("सेटिंग्स", apps)?.packageName)
        assertNull(AppMatcher.match("photoshop", apps))
    }

    @Test fun streamingTextIsSpokenSentenceBySentence() {
        val c = SentenceChunker()
        assertEquals(emptyList<String>(), c.push("Hello the"))
        assertEquals(listOf("Hello there."), c.push("re. How "))
        assertEquals(listOf("How are you?"), c.push("are you? I'm"))
        assertEquals("I'm fine", c.push(" **fine**").let { c.flush() })
        assertEquals("नमस्ते। आप कैसे हैं?", SentenceChunker().let { ch -> (ch.push("नमस्ते। आप कैसे हैं? ") ).joinToString(" ") })
    }

    @Test fun markdownIsRemovedForSpeech() {
        assertEquals("Bold and code and link", SpeechCleaner.clean("**Bold** and `code` and [link](https://x.y)"))
        assertEquals("Item one Item two", SpeechCleaner.clean("- Item one\n- Item two"))
    }

    @Test fun catalogHasNoDangerousTools() {
        val names = ToolCatalog.all.map { it.name }
        assertEquals(names.size, names.toSet().size)
        listOf("shell", "exec", "delete_file", "purchase", "pay", "run_command").forEach { bad ->
            assertTrue(names.none { it.contains(bad) })
        }
    }
}
