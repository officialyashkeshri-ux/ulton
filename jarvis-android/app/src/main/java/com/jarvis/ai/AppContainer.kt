package com.jarvis.ai

import android.app.Application
import com.jarvis.ai.accessibility.JarvisAccessibilityService
import com.jarvis.ai.automation.AndroidToolExecutor
import com.jarvis.ai.automation.Battery
import com.jarvis.ai.data.MemoryRepository
import com.jarvis.ai.data.db.JarvisDatabase
import com.jarvis.ai.data.settings.JarvisSettings
import com.jarvis.ai.data.settings.SettingsRepository
import com.jarvis.ai.engine.JarvisEngine
import com.jarvis.ai.permissions.PermissionCenter
import com.jarvis.ai.screen.ScreenIntelligence
import com.jarvis.ai.voice.SpeechInput
import com.jarvis.ai.voice.VoiceOutput
import com.jarvis.brain.AgentOrchestrator
import com.jarvis.brain.AgentSettings
import com.jarvis.brain.AiProvider
import com.jarvis.brain.PromptBuilder
import com.jarvis.brain.gemini.GeminiConfig
import com.jarvis.brain.gemini.GeminiProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** Manual dependency wiring. Each layer only sees the interfaces it needs. */
class AppContainer(val app: Application, private val foregroundActivities: () -> Int) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // ---------------------------------------------------------------- settings & secrets
    val settingsRepo = SettingsRepository(app)
    val settings: StateFlow<JarvisSettings> = settingsRepo.settings.stateIn(appScope, SharingStarted.Eagerly, JarvisSettings())

    /** Debug builds may pre-fill a key from local.properties; release builds never contain one. */
    val geminiKey: StateFlow<String?> = settingsRepo.geminiKey
        .map { stored -> stored?.takeIf { it.isNotBlank() } ?: BuildConfig.DEV_GEMINI_KEY.takeIf { it.isNotBlank() } }
        .stateIn(appScope, SharingStarted.Eagerly, BuildConfig.DEV_GEMINI_KEY.takeIf { it.isNotBlank() })
    val porcupineKey: StateFlow<String?> = settingsRepo.porcupineKey.stateIn(appScope, SharingStarted.Eagerly, null)

    // ---------------------------------------------------------------- memory
    val db: JarvisDatabase by lazy { JarvisDatabase.create(app) }
    val memory: MemoryRepository by lazy { MemoryRepository(db) }

    // ---------------------------------------------------------------- AI brain
    val gemini = GeminiProvider({ geminiKey.value?.let { GeminiConfig(it, settings.value.geminiModel) } })
    private val aiProvider: () -> AiProvider? = { if (geminiKey.value.isNullOrBlank()) null else gemini }

    // ---------------------------------------------------------------- Android action engine
    val screen = ScreenIntelligence(app)
    val permissions = PermissionCenter(app)

    val executor: AndroidToolExecutor = AndroidToolExecutor(
        context = app,
        settings = { settings.value },
        memory = memory,
        screen = screen,
        vision = { question, jpeg -> gemini.describeImage(question, jpeg, PromptBuilder.vision(executor.replyLanguage)) },
        isAppInForeground = { foregroundActivities() > 0 },
    )

    val orchestrator = AgentOrchestrator(
        executor = executor,
        provider = aiProvider,
        settings = {
            val s = settings.value
            val memories = if (s.memoryEnabled) withContext(Dispatchers.IO) { memory.allMemories() }.map { it.key to it.value } else emptyList()
            val battery = runCatching { Battery.read(app) }.getOrNull()
            val fg = JarvisAccessibilityService.instance?.foregroundPackage
            AgentSettings(
                language = s.language,
                localFastPath = s.localFastPath,
                memories = memories,
                now = DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.SHORT).format(Date()),
                deviceContext = listOfNotNull(
                    battery?.let { "battery ${it.percent}%${if (it.charging) " (charging)" else ""}" },
                    fg?.let { "foreground app package $it" },
                ).joinToString(", "),
                temperature = s.temperature,
            )
        },
    )

    // ---------------------------------------------------------------- voice
    val speech = SpeechInput(app)
    /** Separate recogniser for the wake word so stopping it can never cancel a command. */
    val wakeSpeech = SpeechInput(app)
    val voice = VoiceOutput(app)

    val engine: JarvisEngine by lazy { JarvisEngine(this) }
}
