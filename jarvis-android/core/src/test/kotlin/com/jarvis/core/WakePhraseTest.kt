package com.jarvis.core

import com.jarvis.core.intent.WakePhrase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WakePhraseTest {
    @Test fun detectsWakeWordAndCommand() {
        assertEquals("", WakePhrase.detect("Hey Jarvis"))
        assertEquals("open youtube", WakePhrase.detect("Hey Jarvis, open YouTube"))
        assertEquals("", WakePhrase.detect("ok jarvis"))
        assertEquals("torch on karo", WakePhrase.detect("jarvis torch on karo"))
        assertEquals("यूट्यूब खोलो", WakePhrase.detect("हे जार्विस यूट्यूब खोलो"))
        assertEquals("what time is it", WakePhrase.detect("hey travis what time is it"))
    }

    @Test fun ignoresOrdinarySpeech() {
        assertNull(WakePhrase.detect("I watched a movie yesterday"))
        assertNull(WakePhrase.detect("travis scott is playing"))
        assertNull(WakePhrase.detect("jarvisland is a place"))
    }
}
