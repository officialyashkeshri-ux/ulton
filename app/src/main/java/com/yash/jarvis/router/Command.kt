package com.yash.jarvis.router

/** Every capability JARVIS can perform. The AI can only ask for these — never raw shell commands. */
sealed class Command(val id: String) {
    data class OpenApp(val appName: String) : Command("open_app")
    data class YouTubeSearch(val query: String) : Command("youtube_search")
    data class WebSearch(val query: String) : Command("web_search")
    data class OpenUrl(val url: String) : Command("open_url")
    data class Flashlight(val on: Boolean) : Command("flashlight")
    data class Volume(val action: VolumeAction, val percent: Int? = null) : Command("volume")
    data class Media(val action: MediaAction) : Command("media")
    data class SetAlarm(val hour: Int, val minute: Int, val label: String?) : Command("set_alarm")
    data class SetTimer(val seconds: Int, val label: String?) : Command("set_timer")
    data object Battery : Command("battery")
    data class OpenSettings(val panel: SettingsPanel) : Command("open_settings")
    data class Navigate(val action: NavAction) : Command("navigate")
    data class FindContact(val name: String) : Command("find_contact")
    data class WhatsAppMessage(val contact: String, val message: String) : Command("whatsapp_message")
    data class DescribeScreen(val question: String) : Command("describe_screen")
    data object ReadScreenText : Command("read_screen_text")
    data class ClickText(val text: String) : Command("click_text")
    data class Scroll(val forward: Boolean) : Command("scroll")
    data class Remember(val fact: String) : Command("remember")
    data object Time : Command("time")
    data object Stop : Command("stop")

    /** Sensitive actions are always confirmed by the user before execution. */
    val requiresConfirmation: Boolean
        get() = this is WhatsAppMessage

    fun describe(): String = when (this) {
        is WhatsAppMessage -> "Send WhatsApp message to $contact: \"$message\""
        else -> toString()
    }
}

enum class VolumeAction { UP, DOWN, MUTE, UNMUTE, SET, MAX }
enum class MediaAction { PLAY, PAUSE, TOGGLE, NEXT, PREVIOUS }
enum class NavAction { HOME, BACK, RECENTS, NOTIFICATIONS, QUICK_SETTINGS }
enum class SettingsPanel { WIFI, BLUETOOTH, MAIN, DISPLAY, SOUND, BATTERY, APPS, LOCATION, ACCESSIBILITY, INTERNET }

data class ActionResult(
    val success: Boolean,
    val message: String,
    /** Extra machine-readable data returned to the AI (e.g. battery level, screen text). */
    val data: Map<String, Any?> = emptyMap(),
)
