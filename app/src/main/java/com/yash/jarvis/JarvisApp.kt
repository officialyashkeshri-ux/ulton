package com.yash.jarvis

import android.app.Application
import android.content.Context
import com.yash.jarvis.automation.AppLauncher
import com.yash.jarvis.automation.DeviceController
import com.yash.jarvis.automation.MediaControl
import com.yash.jarvis.automation.Messaging
import com.yash.jarvis.brain.GeminiProvider
import com.yash.jarvis.core.AssistantEngine
import com.yash.jarvis.memory.JarvisDatabase
import com.yash.jarvis.memory.MemoryRepository
import com.yash.jarvis.router.CommandRouter
import com.yash.jarvis.screen.ScreenCapture
import com.yash.jarvis.screen.ScreenIntelligence
import com.yash.jarvis.settings.SecureKeyStore
import com.yash.jarvis.settings.SettingsRepository
import com.yash.jarvis.voice.SpeechInput
import com.yash.jarvis.voice.SpeechOutput
import org.json.JSONArray

class JarvisApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    companion object {
        fun get(context: Context): JarvisApp = context.applicationContext as JarvisApp
    }
}

/** Simple manual dependency injection. */
class AppContainer(app: Context) {
    val settings = SettingsRepository(app)
    val keys = SecureKeyStore(app)
    val db = JarvisDatabase.create(app)
    val memory = MemoryRepository(db)
    val apps = AppLauncher(app)
    val device = DeviceController(app)
    val media = MediaControl(app)
    val messaging = Messaging(app, apps)
    val screen = ScreenIntelligence()
    val speechIn = SpeechInput(app)
    val speechOut = SpeechOutput(app)

    // Model name is read live from settings each request.
    val provider: GeminiProvider = GeminiProvider(apiKey = { keys.geminiKey() }, model = { engine.settings.value.model })

    private val screenPrompt =
        "You are JARVIS, a helpful phone assistant looking at a screenshot of the user's Android screen. " +
            "Describe what matters, read text when asked, and give precise navigation help. " +
            "Reply in the user's language (Hindi, Hinglish or English), briefly, with no markdown. " +
            "Never read out passwords, OTPs, card numbers or other secrets even if visible."

    val router: CommandRouter = CommandRouter(
        apps = apps,
        device = device,
        media = media,
        messaging = messaging,
        screen = screen,
        memory = memory,
        memoryEnabled = { settings.current().memoryEnabled },
        describeScreen = { question, capture ->
            when (capture) {
                is ScreenCapture.Image -> provider.describeImage(screenPrompt, question, capture.jpegBase64, capture.screenText)
                is ScreenCapture.TextOnly -> provider.generate(
                    screenPrompt,
                    JSONArray().put(provider.userText("Screen text (no image available):\n${capture.screenText}\n\nQuestion: $question")),
                    null,
                ) {}.text
                is ScreenCapture.Blocked -> capture.reason
            }
        },
    )

    val engine: AssistantEngine = AssistantEngine(app, settings, keys, memory, router, provider, speechIn, speechOut)
}
