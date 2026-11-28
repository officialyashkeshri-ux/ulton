package com.jarvis.ai.automation

import android.Manifest
import android.app.AlarmManager
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.jarvis.ai.accessibility.JarvisAccessibilityService
import com.jarvis.ai.data.MemoryRepository
import com.jarvis.ai.data.settings.JarvisSettings
import com.jarvis.ai.notifications.JarvisNotificationListener
import com.jarvis.ai.screen.ScreenIntelligence
import com.jarvis.brain.AiException
import com.jarvis.core.intent.AppEntry
import com.jarvis.core.intent.AppMatcher
import com.jarvis.core.intent.NumberParsing
import com.jarvis.core.model.Capability
import com.jarvis.core.model.ErrorCode
import com.jarvis.core.model.LanguageMode
import com.jarvis.core.model.Requirement
import com.jarvis.core.model.ToolCall
import com.jarvis.core.model.ToolExecutor
import com.jarvis.core.model.ToolResult
import com.jarvis.core.safety.Phrases
import com.jarvis.core.tools.ToolCatalog as T
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URLEncoder
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/**
 * Runs JARVIS tools with real Android APIs. Each method returns an honest [ToolResult]:
 * success only when Android accepted the action, and `verified` only when the result could
 * be checked afterwards (torch state, volume level, foreground app, next alarm...).
 */
class AndroidToolExecutor(
    private val context: Context,
    private val settings: () -> JarvisSettings,
    private val memory: MemoryRepository,
    private val screen: ScreenIntelligence,
    private val vision: suspend (question: String, jpeg: ByteArray) -> String,
    private val isAppInForeground: () -> Boolean,
) : ToolExecutor {

    /** Language for spoken results of the current request (set by the orchestrator). */
    @Volatile var replyLanguage: LanguageMode = LanguageMode.ENGLISH

    override fun onRequestLanguage(language: LanguageMode) { replyLanguage = language }

    private val torch by lazy { TorchController(context) }
    private val media by lazy { MediaControls(context) }
    private val contacts by lazy { ContactsLookup(context) }
    private val a11y get() = JarvisAccessibilityService.instance
    private val lang get() = replyLanguage

    // ------------------------------------------------------------------ STEP 5: permissions
    override fun missingRequirements(call: ToolCall): List<Requirement> {
        val spec = T.get(call.name) ?: return emptyList()
        val s = settings()
        return spec.capabilities.mapNotNull { cap ->
            when (cap) {
                Capability.CONTACTS -> {
                    val who = call.string("contact_name") ?: call.string("name").orEmpty()
                    if (PhoneNumbers.looksLikeNumber(who) || granted(Manifest.permission.READ_CONTACTS)) null
                    else Requirement(cap, "I need permission to read your contacts to find $who. Open Permissions in JARVIS to allow it.")
                }
                Capability.ACCESSIBILITY -> {
                    if (call.name == T.SYSTEM_ACTION && call.string("action") == "home") null
                    else if (JarvisAccessibilityService.isConnected) null
                    else Requirement(cap, "For that I need the JARVIS Accessibility service. Turn it on in Settings, Accessibility, JARVIS AI controls.")
                }
                Capability.NOTIFICATION_ACCESS ->
                    if (JarvisNotificationListener.isEnabled(context)) null
                    else Requirement(cap, "I need notification access for that. You can allow it from the JARVIS Permissions screen.")
                Capability.SCREEN_VISION_ENABLED ->
                    if (s.screenVisionEnabled) null
                    else Requirement(cap, "Screen vision is turned off. Turn it on in the JARVIS Privacy Center if you want me to look at your screen.")
                Capability.NOTIFICATION_READING_ENABLED ->
                    if (s.notificationReadingEnabled) null
                    else Requirement(cap, "Reading notifications is turned off. You can enable it in the JARVIS Privacy Center.")
                Capability.MEMORY_ENABLED ->
                    if (s.memoryEnabled) null
                    else Requirement(cap, "Memory is turned off, so I won't save that. You can turn it on in the Memory Center.")
                else -> null
            }
        }
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    // ------------------------------------------------------------------ STEP 6 + 7
    override suspend fun execute(call: ToolCall): ToolResult = when (call.name) {
        T.OPEN_APP -> openApp(call.string("app_name").orEmpty(), call.bool("switch"))
        T.SEARCH_YOUTUBE -> searchYoutube(call.string("query").orEmpty())
        T.WEB_SEARCH -> webSearch(call.string("query").orEmpty(), call.string("browser"))
        T.OPEN_URL -> openUrl(call.string("url").orEmpty())
        T.PLAY_MUSIC -> playMusic(call.string("query").orEmpty())
        T.MEDIA_CONTROL -> mediaControl(call.string("action") ?: "toggle")
        T.NOW_PLAYING -> nowPlaying()
        T.SET_VOLUME -> setVolume(call.string("action") ?: "up", call.int("level"))
        T.FLASHLIGHT -> flashlight(call.string("state") ?: "toggle")
        T.SET_ALARM -> setAlarm(call.int("hour"), call.int("minute") ?: 0, call.string("label"))
        T.SET_TIMER -> setTimer(call.int("seconds"), call.string("label"))
        T.BATTERY -> battery()
        T.GET_TIME -> time()
        T.OPEN_SETTINGS -> openSettings(call.string("page") ?: "main")
        T.SYSTEM_ACTION -> systemAction(call.string("action").orEmpty())
        T.FIND_CONTACT -> findContact(call.string("name").orEmpty())
        T.DRAFT_WHATSAPP -> whatsapp(call.string("contact_name").orEmpty(), call.string("message").orEmpty())
        T.DRAFT_SMS -> sms(call.string("contact_name").orEmpty(), call.string("message").orEmpty())
        T.DIAL -> dial(call.string("contact_name").orEmpty())
        T.ANALYZE_SCREEN -> analyzeScreen(call.string("question") ?: "What is on my screen?")
        T.READ_SCREEN -> readScreen()
        T.CLICK -> click(call.string("target").orEmpty())
        T.SCROLL -> scroll(call.string("direction") ?: "down")
        T.TYPE_TEXT -> typeText(call.string("text").orEmpty())
        T.READ_NOTIFICATIONS -> readNotifications()
        T.REMEMBER -> remember(call.string("key").orEmpty(), call.string("value").orEmpty())
        T.FORGET -> forget(call.string("key").orEmpty())
        else -> ToolResult.fail("I don't know how to do '${call.name}'.", ErrorCode.UNSUPPORTED)
    }

    // ------------------------------------------------------------------ launching
    private fun launch(intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    /** Android 10+ blocks background activity starts unless one of these exemptions applies. */
    private fun backgroundLaunchNote(): String? {
        if (isAppInForeground() || JarvisAccessibilityService.isConnected || Settings.canDrawOverlays(context)) return null
        return "If nothing opened, Android blocked it because JARVIS is in the background. Turn on JARVIS Accessibility to allow this."
    }

    @Volatile private var appCache: Pair<Long, List<AppEntry>>? = null

    private fun installedApps(): List<AppEntry> {
        appCache?.let { (time, apps) -> if (System.currentTimeMillis() - time < 60_000) return apps }
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0).map {
            AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName)
        }.distinctBy { it.packageName }
        appCache = System.currentTimeMillis() to apps
        return apps
    }

    private suspend fun verifyForeground(pkg: String): Boolean {
        val service = a11y ?: return false
        return withTimeoutOrNull(2500) {
            while (service.foregroundPackage != pkg) delay(150)
            true
        } ?: false
    }

    private suspend fun openApp(name: String, switch: Boolean): ToolResult {
        if (name.isBlank()) return ToolResult.fail("Which app should I open?", ErrorCode.INVALID_ARGUMENT)
        val canonical = AppMatcher.canonical(name)
        val apps = withContext(Dispatchers.IO) { installedApps() }
        val match = AppMatcher.match(name, apps)
        if (match == null) {
            // System screens that are not always listed as launcher apps.
            val special = when (canonical) {
                "settings" -> Intent(Settings.ACTION_SETTINGS)
                "camera" -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                "phone" -> Intent(Intent.ACTION_DIAL)
                else -> null
            }
            if (special != null && launch(special)) {
                val label = canonical.replaceFirstChar { it.uppercase() }
                return ToolResult.ok(if (switch) Phrases.switching(lang, label) else Phrases.opening(lang, label), mapOf("app" to label))
            }
            return ToolResult.fail(
                "I couldn't find an app called $name on your phone.", ErrorCode.NOT_FOUND,
                suggestion = "Check the name, or ask me to search the Play Store for it.",
            )
        }
        val intent = context.packageManager.getLaunchIntentForPackage(match.packageName)
            ?: return ToolResult.fail("${match.label} can't be opened directly.", ErrorCode.UNSUPPORTED)
        intent.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        if (!launch(intent)) return ToolResult.fail("Android wouldn't open ${match.label}.", ErrorCode.FAILED, backgroundLaunchNote())
        val verified = verifyForeground(match.packageName)
        val msg = if (switch) Phrases.switching(lang, match.label) else Phrases.opening(lang, match.label)
        return ToolResult(true, msg, mapOf("app" to match.label, "package" to match.packageName), verified = verified,
            suggestion = if (verified) null else backgroundLaunchNote())
    }

    private fun enc(q: String) = URLEncoder.encode(q, "UTF-8")

    private fun searchYoutube(query: String): ToolResult {
        if (query.isBlank()) return ToolResult.fail("What should I search for on YouTube?", ErrorCode.INVALID_ARGUMENT)
        val inApp = Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube").putExtra("query", query)
        val ok = launch(inApp) || launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${enc(query)}")))
        return if (ok) ToolResult.ok(Phrases.searchingYoutube(lang, query), mapOf("query" to query))
        else ToolResult.fail("I couldn't open YouTube or a browser.", ErrorCode.FAILED, backgroundLaunchNote())
    }

    private fun webSearch(query: String, browser: String?): ToolResult {
        if (query.isBlank()) return ToolResult.fail("What should I search for?", ErrorCode.INVALID_ARGUMENT)
        val url = Uri.parse("https://www.google.com/search?q=${enc(query)}")
        val browserPkg = browser?.let { AppMatcher.match(it, installedApps())?.packageName }
        val ok = (browserPkg != null && launch(Intent(Intent.ACTION_VIEW, url).setPackage(browserPkg))) ||
            launch(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query)) ||
            launch(Intent(Intent.ACTION_VIEW, url))
        return if (ok) ToolResult.ok(Phrases.searchingWeb(lang, query), mapOf("query" to query))
        else ToolResult.fail("I couldn't open a browser.", ErrorCode.FAILED, backgroundLaunchNote())
    }

    private fun openUrl(url: String): ToolResult {
        val uri = Uri.parse(url)
        if (uri.scheme !in setOf("http", "https")) return ToolResult.fail("I only open http and https links.", ErrorCode.BLOCKED_BY_POLICY)
        return if (launch(Intent(Intent.ACTION_VIEW, uri))) ToolResult.ok("Opening ${uri.host}.")
        else ToolResult.fail("No app can open that link.", ErrorCode.FAILED)
    }

    private fun playMusic(query: String): ToolResult {
        if (query.isBlank()) return ToolResult.fail("What should I play?", ErrorCode.INVALID_ARGUMENT)
        val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(SearchManager.QUERY, query)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
        if (launch(intent)) return ToolResult.ok(Phrases.playing(lang, query), mapOf("query" to query))
        // No music app handles voice search: fall back to YouTube.
        val fallback = searchYoutube(query)
        return if (fallback.success) ToolResult.ok("No music app took the request, so I searched YouTube for $query.") else fallback
    }

    private suspend fun mediaControl(action: String): ToolResult {
        val out = media.control(action)
        val verb = when (action) {
            "play" -> "Playing"; "pause" -> "Paused"; "next" -> "Skipped to the next track"
            "previous" -> "Went back to the previous track"; "stop" -> "Stopped playback"; else -> "Toggled playback"
        }
        val verified = when (action) { "play" -> out.playing == true; "pause", "stop" -> out.playing == false; else -> false }
        return ToolResult(true, "$verb on ${out.handledBy}.", mapOf("playing" to out.playing), verified = verified)
    }

    private fun nowPlaying(): ToolResult {
        val c = JarvisNotificationListener.mediaControllers(context).firstOrNull()
            ?: return ToolResult.ok("Nothing is playing right now.")
        val d = JarvisNotificationListener.describe(c, context) ?: return ToolResult.ok("Something is playing, but the app doesn't share its title.")
        return ToolResult.ok("Now playing: $d.", mapOf("now_playing" to d), verified = true)
    }

    private fun setVolume(action: String, level: Int?): ToolResult = try {
        val pct = media.setVolume(action, level)
        val muted = media.isMuted()
        ToolResult.ok(if (action == "mute" && muted) Phrases.muted(lang) else Phrases.volume(lang, pct), mapOf("volume_percent" to pct), verified = true)
    } catch (e: SecurityException) {
        ToolResult.fail("Android didn't allow the volume change, probably because Do Not Disturb is on.", ErrorCode.PERMISSION_MISSING)
    } catch (e: IllegalArgumentException) {
        ToolResult.fail(e.message ?: "Unknown volume action.", ErrorCode.INVALID_ARGUMENT)
    }

    private suspend fun flashlight(state: String): ToolResult {
        if (!torch.hasFlash) return ToolResult.fail("This phone doesn't have a flashlight.", ErrorCode.UNSUPPORTED)
        val on = when (state) { "on" -> true; "off" -> false; else -> !torch.isOn }
        return when (val r = torch.set(on)) {
            is TorchController.Outcome.Done -> ToolResult.ok(Phrases.torch(lang, r.on), mapOf("on" to r.on), verified = r.verified)
            is TorchController.Outcome.Failed -> ToolResult.fail(r.reason, ErrorCode.FAILED)
        }
    }

    private suspend fun setAlarm(hour: Int?, minute: Int, label: String?): ToolResult {
        if (hour == null || hour !in 0..23 || minute !in 0..59) {
            return ToolResult.fail("I need a valid time for the alarm, like 7:30 AM.", ErrorCode.INVALID_ARGUMENT)
        }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label ?: "JARVIS alarm")
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        if (!launch(intent)) return ToolResult.fail("No clock app on this phone accepts alarms.", ErrorCode.UNSUPPORTED)
        val spoken = NumberParsing.ClockTime(hour, minute).spoken()
        // STEP 7: the system's next scheduled alarm should now match.
        val verified = withTimeoutOrNull(2500) {
            val am = context.getSystemService(AlarmManager::class.java)
            while (true) {
                val next = am.nextAlarmClock?.triggerTime
                if (next != null) {
                    val cal = Calendar.getInstance().apply { timeInMillis = next }
                    if (cal.get(Calendar.HOUR_OF_DAY) == hour && cal.get(Calendar.MINUTE) == minute) return@withTimeoutOrNull true
                }
                delay(250)
            }
            @Suppress("UNREACHABLE_CODE") false
        } ?: false
        return ToolResult.ok(Phrases.alarm(lang, spoken), mapOf("time" to spoken), verified = verified)
    }

    private fun setTimer(seconds: Int?, label: String?): ToolResult {
        if (seconds == null || seconds !in 1..86_400) return ToolResult.fail("Timers can be from 1 second to 24 hours.", ErrorCode.INVALID_ARGUMENT)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label ?: "JARVIS timer")
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        return if (launch(intent)) ToolResult.ok(Phrases.timer(lang, NumberParsing.spokenDuration(seconds)), mapOf("seconds" to seconds))
        else ToolResult.fail("No clock app on this phone accepts timers.", ErrorCode.UNSUPPORTED)
    }

    private fun battery(): ToolResult {
        val b = Battery.read(context)
        return ToolResult.ok(Phrases.battery(lang, b.percent, b.charging), mapOf("percent" to b.percent, "charging" to b.charging), verified = true)
    }

    private fun time(): ToolResult {
        val now = Date()
        val t = DateFormat.getTimeInstance(DateFormat.SHORT).format(now)
        val d = DateFormat.getDateInstance(DateFormat.FULL).format(now)
        return ToolResult.ok(Phrases.time(lang, t, d), mapOf("time" to t, "date" to d), verified = true)
    }

    private fun openSettings(page: String): ToolResult {
        val action = when (page) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "internet" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIRELESS_SETTINGS
            "mobile_data" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Settings.ACTION_DATA_USAGE_SETTINGS else Settings.ACTION_WIRELESS_SETTINGS
            "airplane" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            "notifications" -> "android.settings.NOTIFICATION_SETTINGS"
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "storage" -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS
            "date_time" -> Settings.ACTION_DATE_SETTINGS
            "developer" -> Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        val names = mapOf("wifi" to "Wi-Fi", "bluetooth" to "Bluetooth", "mobile_data" to "mobile data", "airplane" to "airplane mode",
            "date_time" to "date and time", "main" to "")
        val name = names[page] ?: page.replace('_', ' ')
        if (!(launch(Intent(action)) || launch(Intent(Settings.ACTION_SETTINGS)))) {
            return ToolResult.fail("I couldn't open Settings.", ErrorCode.FAILED, backgroundLaunchNote())
        }
        val msg = if (name.isBlank()) "Opening Settings." else "Opening $name settings."
        val note = if (page in setOf("wifi", "bluetooth", "mobile_data", "airplane"))
            "Android doesn't let apps flip that switch directly, so tap it to turn $name on or off." else null
        return ToolResult(true, msg, mapOf("page" to page), suggestion = note)
    }

    private fun systemAction(action: String): ToolResult {
        val service = a11y
        if (action == "home" && service == null) {
            return if (launch(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))) ToolResult.ok("Going home.")
            else ToolResult.fail("I couldn't go to the home screen.", ErrorCode.FAILED)
        }
        service ?: return ToolResult.fail("The JARVIS Accessibility service is off.", ErrorCode.PERMISSION_MISSING, missing = Capability.ACCESSIBILITY)
        val ok = service.global(action)
        val msg = when (action) {
            "home" -> "Going home."; "back" -> "Going back."; "recents" -> "Showing recent apps."
            "notifications" -> "Opening the notification panel."; "quick_settings" -> "Opening quick settings."
            "lock_screen" -> "Locking the screen."; "screenshot" -> "Screenshot taken."; "power_dialog" -> "Opening the power menu."
            else -> "Done."
        }
        return if (ok) ToolResult.ok(msg) else ToolResult.fail(
            if (action in setOf("lock_screen", "screenshot") && Build.VERSION.SDK_INT < Build.VERSION_CODES.P)
                "That needs Android 9 or newer." else "Android didn't allow that action.",
            ErrorCode.UNSUPPORTED,
        )
    }

    // ------------------------------------------------------------------ contacts & messaging
    private data class Recipient(val name: String, val number: String)

    private suspend fun resolve(who: String): Recipient? {
        if (PhoneNumbers.looksLikeNumber(who)) return Recipient(who, who)
        if (!granted(Manifest.permission.READ_CONTACTS)) return null
        return withContext(Dispatchers.IO) { contacts.search(who, 1) }.firstOrNull()?.let { Recipient(it.name, it.number) }
    }

    private suspend fun findContact(name: String): ToolResult {
        val found = withContext(Dispatchers.IO) { contacts.search(name) }
        if (found.isEmpty()) return ToolResult.fail("I couldn't find $name in your contacts.", ErrorCode.NOT_FOUND)
        val names = found.joinToString(", ") { it.name }
        return ToolResult.ok(if (found.size == 1) "I found ${found[0].name}." else "I found ${found.size} contacts: $names.",
            mapOf("contacts" to found.map { mapOf("name" to it.name, "number" to it.number) }), verified = true)
    }

    private suspend fun whatsapp(who: String, message: String): ToolResult {
        if (message.isBlank()) return ToolResult.fail("What should the message say?", ErrorCode.INVALID_ARGUMENT)
        val r = resolve(who) ?: return ToolResult.fail("I couldn't find $who in your contacts.", ErrorCode.NOT_FOUND,
            suggestion = "Try their full name as saved, or say the phone number.")
        val pkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { isInstalled(it) }
            ?: return ToolResult.fail("WhatsApp isn't installed.", ErrorCode.UNSUPPORTED, suggestion = "I can draft it as a normal text message instead.")
        val phone = PhoneNumbers.international(r.number, context)
        val uri = Uri.parse("https://api.whatsapp.com/send?phone=$phone&text=${enc(message)}")
        if (!launch(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg))) {
            return ToolResult.fail("WhatsApp didn't open.", ErrorCode.FAILED, backgroundLaunchNote())
        }
        val service = a11y
        if (settings().autoPressWhatsAppSend && service != null) {
            // The user already said "yes" to this exact message; press WhatsApp's own Send button.
            return if (service.pressWhatsAppSend()) ToolResult.ok("Sent \"$message\" to ${r.name} on WhatsApp.", verified = true)
            else ToolResult.ok("Your message to ${r.name} is ready in WhatsApp. I couldn't find the send button, so please tap send.")
        }
        return ToolResult.ok("Your message to ${r.name} is ready in WhatsApp. Tap send when you're ready.",
            data = mapOf("contact" to r.name))
    }

    private suspend fun sms(who: String, message: String): ToolResult {
        val r = resolve(who) ?: return ToolResult.fail("I couldn't find $who in your contacts.", ErrorCode.NOT_FOUND)
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(r.number)}")).putExtra("sms_body", message)
        return if (launch(intent)) ToolResult.ok("Your text to ${r.name} is ready. Tap send to send it.")
        else ToolResult.fail("No messaging app is available.", ErrorCode.UNSUPPORTED)
    }

    private suspend fun dial(who: String): ToolResult {
        val r = resolve(who) ?: return ToolResult.fail("I couldn't find $who in your contacts.", ErrorCode.NOT_FOUND)
        return if (launch(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(r.number)}"))))
            ToolResult.ok("Dialing ${r.name}. Tap the call button to start the call.")
        else ToolResult.fail("This device can't make phone calls.", ErrorCode.UNSUPPORTED)
    }

    private fun isInstalled(pkg: String) = runCatching { context.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false)

    // ------------------------------------------------------------------ screen intelligence
    private suspend fun analyzeScreen(question: String): ToolResult {
        when (val cap = screen.capture()) {
            is ScreenIntelligence.Capture.Failed -> return ToolResult.fail(cap.reason, ErrorCode.PERMISSION_MISSING,
                suggestion = if (cap.needsSetup) "Turning on JARVIS Accessibility lets me take screenshots without asking each time." else null,
                missing = if (cap.needsSetup) Capability.SCREEN_CAPTURE else null)
            is ScreenIntelligence.Capture.Ok -> {
                withContext(Dispatchers.Main) { Toast.makeText(context, "JARVIS looked at your screen", Toast.LENGTH_SHORT).show() }
                val answer = try { vision(question, cap.jpeg) } catch (e: AiException) {
                    return ToolResult.fail("I captured the screen but couldn't analyse it: ${e.userMessage()}.", ErrorCode.FAILED)
                }
                return ToolResult.ok(answer, mapOf("capture_method" to cap.method, "password_fields_hidden" to cap.redactedFields), verified = true)
            }
        }
    }

    private fun readScreen(): ToolResult {
        val service = a11y ?: return ToolResult.fail("Accessibility is off.", ErrorCode.PERMISSION_MISSING, missing = Capability.ACCESSIBILITY)
        val s = service.readScreen()
        if (s.text.isBlank()) return ToolResult.fail("I can't find readable text on this screen.", ErrorCode.NOT_FOUND,
            suggestion = "Ask me what's on your screen and I'll look at it instead.")
        val spoken = s.text.replace('\n', ' ').take(600)
        val note = if (s.skippedPasswordFields > 0) " I skipped ${s.skippedPasswordFields} password field." else ""
        return ToolResult.ok("$spoken$note", mapOf("screen_text" to s.text, "app" to (s.packageName ?: "")))
    }

    private suspend fun click(target: String): ToolResult {
        val service = a11y ?: return ToolResult.fail("Accessibility is off.", ErrorCode.PERMISSION_MISSING, missing = Capability.ACCESSIBILITY)
        val label = service.clickByText(target)
        return if (label != null) ToolResult.ok("Tapped $label.", verified = true)
        else ToolResult.fail("I couldn't find \"$target\" on the screen.", ErrorCode.NOT_FOUND,
            suggestion = "Ask me what's on your screen to hear the options.")
    }

    private suspend fun scroll(direction: String): ToolResult {
        val service = a11y ?: return ToolResult.fail("Accessibility is off.", ErrorCode.PERMISSION_MISSING, missing = Capability.ACCESSIBILITY)
        return if (service.scroll(direction)) ToolResult.ok("Scrolled $direction.") else ToolResult.fail("I couldn't scroll here.", ErrorCode.FAILED)
    }

    private fun typeText(text: String): ToolResult {
        val service = a11y ?: return ToolResult.fail("Accessibility is off.", ErrorCode.PERMISSION_MISSING, missing = Capability.ACCESSIBILITY)
        return if (service.typeIntoFocused(text)) ToolResult.ok("Typed it.", verified = true)
        else ToolResult.fail("There's no text box selected. Tap the box first, then ask me again.", ErrorCode.NOT_FOUND)
    }

    private fun readNotifications(): ToolResult {
        val listener = JarvisNotificationListener.instance
            ?: return ToolResult.fail("Notification access isn't connected yet.", ErrorCode.PERMISSION_MISSING, missing = Capability.NOTIFICATION_ACCESS)
        val items = listener.recent(6)
        if (items.isEmpty()) return ToolResult.ok("You have no new notifications.")
        val spoken = items.take(5).joinToString(" ") { n -> "${n.app}: ${listOf(n.title, n.text).filter { it.isNotBlank() }.joinToString(", ")}." }
        return ToolResult.ok("You have ${items.size} notification${if (items.size > 1) "s" else ""}. $spoken",
            mapOf("notifications" to items.map { mapOf("app" to it.app, "title" to it.title, "text" to it.text) }))
    }

    // ------------------------------------------------------------------ memory
    private suspend fun remember(key: String, value: String): ToolResult = when (val r = memory.remember(key, value)) {
        is MemoryRepository.SaveResult.Saved -> ToolResult.ok(if (r.updated) "Updated: $key is $value." else "Got it, I'll remember that $key is $value.", verified = true)
        MemoryRepository.SaveResult.RejectedSensitive -> ToolResult.fail("I never store passwords, PINs, OTPs or card numbers.", ErrorCode.BLOCKED_BY_POLICY)
        MemoryRepository.SaveResult.Invalid -> ToolResult.fail("I didn't catch what to remember.", ErrorCode.INVALID_ARGUMENT)
    }

    private suspend fun forget(key: String): ToolResult {
        val n = memory.forget(key)
        return if (n > 0) ToolResult.ok("Forgotten.", verified = true)
        else ToolResult.fail("I don't have a memory about $key.", ErrorCode.NOT_FOUND)
    }
}
