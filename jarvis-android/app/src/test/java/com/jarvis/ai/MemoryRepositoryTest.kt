package com.jarvis.ai

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jarvis.ai.data.MemoryRepository
import com.jarvis.ai.data.db.JarvisDatabase
import com.jarvis.core.model.ToolCall
import com.jarvis.core.model.ToolResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [34])
class MemoryRepositoryTest {
    private lateinit var repo: MemoryRepository

    @Before fun setUp() {
        repo = MemoryRepository(JarvisDatabase.create(ApplicationProvider.getApplicationContext(), inMemory = true))
    }

    @Test fun rememberUpdateEditDelete() = runBlocking {
        assertTrue(repo.remember("Preferred language", "Hinglish") is MemoryRepository.SaveResult.Saved)
        val updated = repo.remember("preferred language", "Hindi")
        assertTrue((updated as MemoryRepository.SaveResult.Saved).updated)
        val all = repo.memories.first()
        assertEquals(1, all.size)
        assertEquals("Hindi", all.single().value)

        repo.edit(all.single(), "preferred voice", "Hindi female")
        assertEquals("preferred voice", repo.allMemories().single().key)
        assertEquals(1, repo.forget("voice"))
        assertTrue(repo.allMemories().isEmpty())
    }

    @Test fun secretsAreNeverStored() = runBlocking {
        assertEquals(MemoryRepository.SaveResult.RejectedSensitive, repo.remember("bank pin", "4321"))
        assertEquals(MemoryRepository.SaveResult.RejectedSensitive, repo.remember("note", "my OTP is 556677"))
        assertEquals(MemoryRepository.SaveResult.RejectedSensitive, repo.remember("card", "4111 1111 1111 1111"))
        assertTrue(repo.allMemories().isEmpty())
    }

    @Test fun historyRedactsCodesAndCanBeCleared() = runBlocking {
        repo.addMessage("user", "my otp is 123456 read it")
        repo.addMessage("jarvis", "Okay.")
        val msgs = repo.recentForContext(10)
        assertEquals(2, msgs.size)
        assertFalse(msgs.first().text.contains("123456"))
        repo.clearHistory()
        assertTrue(repo.recentForContext(10).isEmpty())
    }

    @Test fun frequentCommandsAreCounted() = runBlocking {
        repeat(3) { repo.recordCommand("Open YouTube") }
        repo.recordCommand("torch on karo")
        repo.recordCommand("my password is abc") // never recorded
        val top = repo.topCommands(5).first()
        assertEquals("open youtube", top.first().command)
        assertEquals(3, top.first().count)
        assertEquals(2, top.size)
    }

    @Test fun actionLogIsTransparentButRedacted() = runBlocking {
        repo.logAction(ToolCall("draft_whatsapp_message", mapOf("contact_name" to "Rahul", "message" to "code 998877")),
            ToolResult.ok("Sent \"code 998877\" to Rahul.", verified = true))
        val log = repo.recentActions(5).first().single()
        assertEquals("draft_whatsapp_message", log.tool)
        assertTrue(log.verified)
        assertFalse(log.args.contains("998877"))
        assertFalse(log.message.contains("998877"))
    }
}
