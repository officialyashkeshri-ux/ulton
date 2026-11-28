package com.jarvis.ai

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jarvis.ai.automation.AndroidToolExecutor
import com.jarvis.ai.data.MemoryRepository
import com.jarvis.ai.data.db.JarvisDatabase
import com.jarvis.ai.data.settings.JarvisSettings
import com.jarvis.ai.screen.ScreenIntelligence
import com.jarvis.brain.AgentOrchestrator
import com.jarvis.brain.AgentSettings
import com.jarvis.core.model.Capability
import com.jarvis.core.model.ErrorCode
import com.jarvis.core.model.LanguageMode
import com.jarvis.core.model.ToolCall
import com.jarvis.core.tools.ToolCatalog as T
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [34])
class AndroidToolExecutorTest {
    private lateinit var app: Application
    private lateinit var exec: AndroidToolExecutor
    private var settings = JarvisSettings()

    @Before fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        val db = JarvisDatabase.create(app, inMemory = true)
        exec = AndroidToolExecutor(app, { settings }, MemoryRepository(db), ScreenIntelligence(app),
            vision = { _, _ -> "A YouTube video is playing." }, isAppInForeground = { true })
        installLauncherApp("YouTube", "com.google.android.youtube")
        installLauncherApp("Chrome", "com.android.chrome")
        installLauncherApp("WhatsApp", "com.whatsapp")
    }

    private fun installLauncherApp(label: String, pkg: String) {
        val pm = shadowOf(app.packageManager)
        val component = ComponentName(pkg, "$pkg.Main")
        pm.installPackage(PackageInfo().apply {
            packageName = pkg
            applicationInfo = ApplicationInfo().apply { packageName = pkg; name = label; nonLocalizedLabel = label }
        })
        pm.addActivityIfNotPresent(component)
        pm.addIntentFilterForActivity(component, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        val info = pm.getInternalMutablePackageInfo(pkg)
        info.activities = arrayOf(ActivityInfo().apply { name = component.className; packageName = pkg; nonLocalizedLabel = label;
            applicationInfo = info.applicationInfo })
        pm.addResolveInfoForIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg),
            android.content.pm.ResolveInfo().apply { activityInfo = info.activities!![0]; nonLocalizedLabel = label })
        pm.addResolveInfoForIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            android.content.pm.ResolveInfo().apply { activityInfo = info.activities!![0]; nonLocalizedLabel = label })
    }

    private fun run(name: String, vararg args: Pair<String, Any?>) = runBlocking { exec.execute(ToolCall(name, args.toMap())) }
    private fun nextIntent(): Intent = shadowOf(app).nextStartedActivity ?: error("No activity was started")
    private fun Intent.targetPackage(): String? = `package` ?: component?.packageName

    @Test fun opensInstalledAppsByName() {
        val r = run(T.OPEN_APP, "app_name" to "youtube")
        assertTrue(r.message, r.success)
        assertEquals("Opening YouTube.", r.message)
        assertEquals("com.google.android.youtube", nextIntent().targetPackage())
    }

    @Test fun hindiAppNameOpensTheRightApp() {
        val r = run(T.OPEN_APP, "app_name" to "व्हाट्सएप")
        assertTrue(r.message, r.success)
        assertEquals("WhatsApp", r.data["app"])
    }

    @Test fun switchingAppsSaysSwitching() {
        val r = run(T.OPEN_APP, "app_name" to "chrome", "switch" to true)
        assertEquals("Switching to Chrome.", r.message)
    }

    @Test fun unknownAppIsReportedHonestly() {
        val r = run(T.OPEN_APP, "app_name" to "photoshop express")
        assertFalse(r.success)
        assertEquals(ErrorCode.NOT_FOUND, r.error)
        assertNotNull(r.suggestion)
    }

    @Test fun timerUsesTheClockApp() {
        val r = run(T.SET_TIMER, "seconds" to 300)
        assertTrue(r.success)
        assertEquals("Timer set for 5 minutes.", r.message)
        val i = nextIntent()
        assertEquals(AlarmClock.ACTION_SET_TIMER, i.action)
        assertEquals(300, i.getIntExtra(AlarmClock.EXTRA_LENGTH, -1))
        assertTrue(i.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false))
    }

    @Test fun invalidTimerIsRejected() {
        val r = run(T.SET_TIMER, "seconds" to 0)
        assertEquals(ErrorCode.INVALID_ARGUMENT, r.error)
    }

    @Test fun alarmUsesTheClockApp() {
        val r = run(T.SET_ALARM, "hour" to 7, "minute" to 30)
        assertTrue(r.success)
        assertEquals("Alarm set for 7:30 AM.", r.message)
        val i = nextIntent()
        assertEquals(AlarmClock.ACTION_SET_ALARM, i.action)
        assertEquals(7, i.getIntExtra(AlarmClock.EXTRA_HOUR, -1))
        assertEquals(30, i.getIntExtra(AlarmClock.EXTRA_MINUTES, -1))
    }

    @Test fun youtubeSearchGoesToTheYoutubeApp() {
        val r = run(T.SEARCH_YOUTUBE, "query" to "minecraft survival")
        assertTrue(r.success)
        val i = nextIntent()
        assertEquals(Intent.ACTION_SEARCH, i.action)
        assertEquals("com.google.android.youtube", i.`package`)
        assertEquals("minecraft survival", i.getStringExtra("query"))
    }

    @Test fun wifiOpensSettingsAndExplainsAndroidLimit() {
        val r = run(T.OPEN_SETTINGS, "page" to "wifi")
        assertTrue(r.success)
        assertEquals(Settings.ACTION_WIFI_SETTINGS, nextIntent().action)
        assertTrue(r.spoken().contains("doesn't let apps"))
    }

    @Test fun batteryIsReadFromTheSystem() {
        shadowOf(app.getSystemService(BatteryManager::class.java)).setIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY, 64)
        val r = run(T.BATTERY)
        assertTrue(r.success)
        assertEquals(64, r.data["percent"])
        assertTrue(r.verified)
    }

    @Test fun volumeIsSetAndReadBack() {
        val audio = app.getSystemService(AudioManager::class.java)
        val r = run(T.SET_VOLUME, "action" to "set", "level" to 50)
        assertTrue(r.success)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        assertEquals(Math.round(max * 0.5f), audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        assertTrue(r.verified)
    }

    @Test fun hindiRepliesWhenTheUserSpeaksHindi() {
        exec.replyLanguage = LanguageMode.HINDI
        assertEquals("5 minutes का टाइमर लगा दिया।", run(T.SET_TIMER, "seconds" to 300).message)
        exec.replyLanguage = LanguageMode.HINGLISH
        assertEquals("YouTube khol raha hoon.", run(T.OPEN_APP, "app_name" to "youtube").message)
    }

    @Test fun permissionChecksBeforeActing() {
        // Contacts not granted -> requirement; phone numbers need no contacts access.
        val byName = exec.missingRequirements(ToolCall(T.DIAL, mapOf("contact_name" to "Rahul")))
        assertEquals(Capability.CONTACTS, byName.single().capability)
        assertTrue(exec.missingRequirements(ToolCall(T.DIAL, mapOf("contact_name" to "+91 98765 43210"))).isEmpty())
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
        assertTrue(exec.missingRequirements(ToolCall(T.DIAL, mapOf("contact_name" to "Rahul"))).isEmpty())

        // Accessibility-only actions, except going home which has an intent fallback.
        assertEquals(Capability.ACCESSIBILITY, exec.missingRequirements(ToolCall(T.SYSTEM_ACTION, mapOf("action" to "back"))).single().capability)
        assertTrue(exec.missingRequirements(ToolCall(T.SYSTEM_ACTION, mapOf("action" to "home"))).isEmpty())

        // Privacy switches are respected.
        assertEquals(Capability.SCREEN_VISION_ENABLED, exec.missingRequirements(ToolCall(T.ANALYZE_SCREEN, mapOf("question" to "?"))).single().capability)
        settings = settings.copy(screenVisionEnabled = true)
        assertTrue(exec.missingRequirements(ToolCall(T.ANALYZE_SCREEN, mapOf("question" to "?"))).isEmpty())
        settings = settings.copy(memoryEnabled = false)
        assertEquals(Capability.MEMORY_ENABLED, exec.missingRequirements(ToolCall(T.REMEMBER, mapOf("key" to "a", "value" to "b"))).single().capability)
    }

    @Test fun goingHomeWorksWithoutAccessibility() {
        val r = run(T.SYSTEM_ACTION, "action" to "home")
        assertTrue(r.success)
        assertTrue(nextIntent().hasCategory(Intent.CATEGORY_HOME))
    }

    @Test fun whatsappMessageIsPreparedWithCountryCode() {
        val tm = app.getSystemService(android.telephony.TelephonyManager::class.java)
        shadowOf(tm).setSimCountryIso("in")
        val r = run(T.DRAFT_WHATSAPP, "contact_name" to "98765 43210", "message" to "Running late")
        assertTrue(r.message, r.success)
        val i = nextIntent()
        assertEquals("com.whatsapp", i.`package`)
        assertEquals("https://api.whatsapp.com/send?phone=919876543210&text=Running+late", i.dataString)
        // Without the accessibility service JARVIS does not claim it was sent.
        assertTrue(r.message.contains("Tap send"))
        assertFalse(r.verified)
    }

    @Test fun dialerOpensButNeverCalls() {
        val r = run(T.DIAL, "contact_name" to "+1 650 555 0100")
        assertTrue(r.success)
        assertEquals(Intent.ACTION_DIAL, nextIntent().action)
    }

    @Test fun memoryToolsRefuseSecrets() {
        assertTrue(run(T.REMEMBER, "key" to "favorite color", "value" to "blue").success)
        val r = run(T.REMEMBER, "key" to "wifi password", "value" to "hunter22")
        assertEquals(ErrorCode.BLOCKED_BY_POLICY, r.error)
        assertTrue(run(T.FORGET, "key" to "favorite color").success)
    }

    /** End to end: recognised speech text -> parser -> safety -> permission check -> real Android intent. */
    @Test fun spokenCommandsInThreeLanguagesReachAndroid() = runBlocking {
        val orchestrator = AgentOrchestrator(exec, { null }, { AgentSettings(LanguageMode.AUTO) })
        val cases = listOf(
            "Set a timer for 2 minutes" to 120,
            "पांच मिनट का टाइमर लगाओ" to 300,
            "10 minute ka timer lagao" to 600,
        )
        for ((speech, seconds) in cases) {
            val out = orchestrator.handle(speech) {}
            assertTrue(out.reply, out.toolResults.single().second.success)
            val i = nextIntent()
            assertEquals(speech, AlarmClock.ACTION_SET_TIMER, i.action)
            assertEquals(speech, seconds, i.getIntExtra(AlarmClock.EXTRA_LENGTH, -1))
        }
        val hindiAlarm = orchestrator.handle("सुबह सात बजे का अलार्म लगाओ") {}
        assertEquals(7, nextIntent().getIntExtra(AlarmClock.EXTRA_HOUR, -1))
        assertTrue(hindiAlarm.reply, hindiAlarm.reply.contains("अलार्म"))

        val yt = orchestrator.handle("youtube kholo") {}
        assertEquals("YouTube khol raha hoon.", yt.reply)
        nextIntent()
        val search = orchestrator.handle("Find Minecraft survival videos") {}
        assertTrue(search.reply, search.toolResults.single().second.success)
        assertEquals("minecraft survival videos", nextIntent().getStringExtra("query"))
    }
}
