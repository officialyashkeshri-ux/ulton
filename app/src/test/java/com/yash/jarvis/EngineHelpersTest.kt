package com.yash.jarvis

import com.yash.jarvis.automation.DeviceController
import com.yash.jarvis.core.AssistantEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineHelpersTest {
    @Test fun yesWords() {
        listOf("yes", "haan", "haan bhej do", "ok", "हाँ", "ठीक है", "go ahead").forEach { assertTrue(it, AssistantEngine.isYes(it)) }
    }
    @Test fun noWords() {
        listOf("no", "nahi", "cancel", "नहीं", "rehne do", "mat karo").forEach { assertTrue(it, AssistantEngine.isNo(it)) }
        assertFalse(AssistantEngine.isYes("nahi"))
        assertFalse(AssistantEngine.isYes("hello there"))
    }
    @Test fun formatting() {
        assertEquals("7:05 PM", DeviceController.formatTime(19, 5))
        assertEquals("12:00 AM", DeviceController.formatTime(0, 0))
        assertEquals("1 hour 30 minutes", DeviceController.formatDuration(5400))
        assertEquals("45 seconds", DeviceController.formatDuration(45))
    }
}
