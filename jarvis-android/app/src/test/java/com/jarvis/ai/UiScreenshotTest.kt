package com.jarvis.ai

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jarvis.ai.engine.Phase
import com.jarvis.ai.ui.LocalContainer
import com.jarvis.ai.ui.Route
import com.jarvis.ai.ui.components.HudBackground
import com.jarvis.ai.ui.components.JarvisCore
import com.jarvis.ai.ui.screens.AutomationScreen
import com.jarvis.ai.ui.screens.BrainSettingsScreen
import com.jarvis.ai.ui.screens.DashboardScreen
import com.jarvis.ai.ui.screens.MemoryScreen
import com.jarvis.ai.ui.screens.PermissionsScreen
import com.jarvis.ai.ui.screens.PrivacyScreen
import com.jarvis.ai.ui.screens.ScreenAssistantScreen
import com.jarvis.ai.ui.screens.VoiceSettingsScreen
import com.jarvis.ai.ui.screens.ConversationScreen
import com.jarvis.ai.ui.theme.Hud
import com.jarvis.ai.ui.theme.JarvisTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders real JARVIS screens with Robolectric's native graphics and saves PNGs to
 * build/screenshots, so the UI can be checked without an emulator. Each screen also
 * asserts that its key controls are present.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class UiScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val container by lazy { AppContainer(ApplicationProvider.getApplicationContext(), foregroundActivities = { 1 }) }

    private fun shoot(name: String, vararg mustShow: String, settle: Long = 1400, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false // the core animates forever; drive time manually
        compose.setContent {
            JarvisTheme { CompositionLocalProvider(LocalContainer provides container) { HudBackground { content() } } }
        }
        mustShow.forEach { compose.onNodeWithText(it, substring = true, ignoreCase = true).assertExists() }
        compose.mainClock.advanceTimeBy(settle)
        lateinit var bmp: Bitmap
        compose.runOnUiThread {
            val root = compose.activity.window.decorView.rootView
            bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bmp))
        }
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Not blank: the HUD must have drawn bright cyan pixels.
        var bright = 0
        for (x in 0 until bmp.width step 8) for (y in 0 until bmp.height step 8) if (android.graphics.Color.green(bmp.getPixel(x, y)) > 150) bright++
        assertTrue("$name rendered blank", bright > 20)
    }

    @Test fun dashboard() = shoot("01-dashboard", "E-STOP", "TAP THE CORE TO TALK", "Live transcript") { DashboardScreen({}, {}) }

    @Test fun corePhases() = shoot("02-core-phases", "LISTENING", "THINKING", "SPEAKING", settle = 900) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally) {
            listOf(Phase.LISTENING to 0.8f, Phase.THINKING to 0.2f, Phase.SPEAKING to 0.9f).forEach { (p, l) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    JarvisCore(p, l, Modifier.size(230.dp))
                    Text(p.name, color = Hud.Cyan, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }

    @Test fun conversation() = shoot("03-conversation", "Message JARVIS") { ConversationScreen {} }
    @Test fun automationCenter() = shoot("04-automation", "Flashlight", "1-minute timer") { AutomationScreen({}, {}) }
    @Test fun screenAssistant() = shoot("05-screen-assistant", "Allow screen vision", "Explain screen") { ScreenAssistantScreen({}, {}) }
    @Test fun memoryCenter() = shoot("06-memory", "You control what JARVIS remembers") { MemoryScreen {} }
    @Test fun brainSettings() = shoot("07-ai-brain", "Paste Gemini API key", "Save & test") { BrainSettingsScreen {} }
    @Test fun voiceSettings() = shoot("08-voice-settings", "Speaking speed", "Listen for") { VoiceSettingsScreen({}, {}) }
    @Test fun permissions() = shoot("09-permissions", "Microphone", "Accessibility service") { PermissionsScreen {} }
    @Test fun privacyCenter() = shoot("10-privacy", "What leaves your phone", "Read notifications aloud") { PrivacyScreen({}, { _: Route -> }) }
}
