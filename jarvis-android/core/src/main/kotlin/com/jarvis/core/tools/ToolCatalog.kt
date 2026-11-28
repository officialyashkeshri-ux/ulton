package com.jarvis.core.tools

import com.jarvis.core.model.Capability
import com.jarvis.core.model.ParamSpec
import com.jarvis.core.model.ParamType
import com.jarvis.core.model.RiskLevel
import com.jarvis.core.model.ToolSpec

/**
 * Every action JARVIS can take on the phone. This list is the whole action surface:
 * the AI can only ask for these named, typed operations. There is deliberately no
 * shell, no file deletion, no payment and no "run arbitrary code" tool.
 */
object ToolCatalog {
    const val OPEN_APP = "open_app"
    const val SEARCH_YOUTUBE = "search_youtube"
    const val WEB_SEARCH = "web_search"
    const val OPEN_URL = "open_url"
    const val PLAY_MUSIC = "play_music"
    const val MEDIA_CONTROL = "media_control"
    const val NOW_PLAYING = "now_playing"
    const val SET_VOLUME = "set_volume"
    const val FLASHLIGHT = "flashlight"
    const val SET_ALARM = "set_alarm"
    const val SET_TIMER = "set_timer"
    const val BATTERY = "get_battery_status"
    const val GET_TIME = "get_time"
    const val OPEN_SETTINGS = "open_system_settings"
    const val SYSTEM_ACTION = "system_action"
    const val FIND_CONTACT = "find_contact"
    const val DRAFT_WHATSAPP = "draft_whatsapp_message"
    const val DRAFT_SMS = "draft_sms"
    const val DIAL = "dial_contact"
    const val ANALYZE_SCREEN = "analyze_screen"
    const val READ_SCREEN = "read_screen_text"
    const val CLICK = "click_on_screen"
    const val SCROLL = "scroll_screen"
    const val TYPE_TEXT = "type_text"
    const val READ_NOTIFICATIONS = "read_notifications"
    const val REMEMBER = "remember"
    const val FORGET = "forget"

    val SETTINGS_PAGES = listOf(
        "main", "wifi", "bluetooth", "internet", "mobile_data", "airplane", "display", "sound",
        "battery", "location", "apps", "notifications", "accessibility", "storage", "date_time", "developer",
    )
    val SYSTEM_ACTIONS = listOf(
        "home", "back", "recents", "notifications", "quick_settings", "lock_screen", "screenshot", "power_dialog",
    )

    val all: List<ToolSpec> = listOf(
        ToolSpec(
            OPEN_APP, "Open or switch to an installed app by its name, e.g. YouTube, WhatsApp, Chrome, Camera.",
            listOf(
                ParamSpec("app_name", ParamType.STRING, "App name as the user said it", required = true),
                ParamSpec("switch", ParamType.BOOLEAN, "True when the user corrects an earlier request (\"open Chrome instead\")"),
            ),
        ),
        ToolSpec(
            SEARCH_YOUTUBE, "Search YouTube for videos and show the results in the YouTube app.",
            listOf(ParamSpec("query", ParamType.STRING, "What to search for", required = true)),
        ),
        ToolSpec(
            WEB_SEARCH, "Search the web and open the results in the browser.",
            listOf(
                ParamSpec("query", ParamType.STRING, "Search terms", required = true),
                ParamSpec("browser", ParamType.STRING, "Optional browser app name, e.g. Chrome"),
            ),
        ),
        ToolSpec(
            OPEN_URL, "Open an http or https web address in the browser.",
            listOf(ParamSpec("url", ParamType.STRING, "Full URL", required = true)),
        ),
        ToolSpec(
            PLAY_MUSIC, "Play a song, artist, album or playlist in the user's music app.",
            listOf(ParamSpec("query", ParamType.STRING, "Song, artist or playlist", required = true)),
        ),
        ToolSpec(
            MEDIA_CONTROL, "Control whatever media is playing.",
            listOf(
                ParamSpec("action", ParamType.STRING, "Playback action", required = true,
                    enumValues = listOf("play", "pause", "toggle", "next", "previous", "stop")),
            ),
        ),
        ToolSpec(NOW_PLAYING, "Tell what song or video is playing right now.", capabilities = setOf(Capability.NOTIFICATION_ACCESS)),
        ToolSpec(
            SET_VOLUME, "Change the media volume.",
            listOf(
                ParamSpec("action", ParamType.STRING, "What to do", required = true,
                    enumValues = listOf("up", "down", "set", "mute", "unmute", "max")),
                ParamSpec("level", ParamType.INTEGER, "Target volume percent 0-100 when action is set"),
            ),
        ),
        ToolSpec(
            FLASHLIGHT, "Turn the phone flashlight (torch) on or off.",
            listOf(ParamSpec("state", ParamType.STRING, "Torch state", required = true, enumValues = listOf("on", "off", "toggle"))),
        ),
        ToolSpec(
            SET_ALARM, "Set an alarm in the clock app.",
            listOf(
                ParamSpec("hour", ParamType.INTEGER, "Hour in 24-hour format, 0-23", required = true),
                ParamSpec("minute", ParamType.INTEGER, "Minute 0-59", required = true),
                ParamSpec("label", ParamType.STRING, "Optional alarm label"),
            ),
        ),
        ToolSpec(
            SET_TIMER, "Start a countdown timer in the clock app.",
            listOf(
                ParamSpec("seconds", ParamType.INTEGER, "Timer length in seconds (1 to 86400)", required = true),
                ParamSpec("label", ParamType.STRING, "Optional timer label"),
            ),
        ),
        ToolSpec(BATTERY, "Read the battery percentage and charging state."),
        ToolSpec(GET_TIME, "Get the current local time and date."),
        ToolSpec(
            OPEN_SETTINGS,
            "Open a system settings page. Android does not let apps switch Wi-Fi, Bluetooth or mobile data on or off " +
                "directly, so open the page or panel and tell the user to flip the switch.",
            listOf(ParamSpec("page", ParamType.STRING, "Settings page", required = true, enumValues = SETTINGS_PAGES)),
        ),
        ToolSpec(
            SYSTEM_ACTION, "Perform a system navigation action such as going home or pulling down the notification panel.",
            listOf(ParamSpec("action", ParamType.STRING, "System action", required = true, enumValues = SYSTEM_ACTIONS)),
            capabilities = setOf(Capability.ACCESSIBILITY),
        ),
        ToolSpec(
            FIND_CONTACT, "Look up a contact by name in the user's contacts.",
            listOf(ParamSpec("name", ParamType.STRING, "Contact name", required = true)),
            capabilities = setOf(Capability.CONTACTS),
        ),
        ToolSpec(
            DRAFT_WHATSAPP,
            "Prepare a WhatsApp message to a contact. The system always asks the user to confirm before anything is sent.",
            listOf(
                ParamSpec("contact_name", ParamType.STRING, "Who to message (name or phone number)", required = true),
                ParamSpec("message", ParamType.STRING, "Message text exactly as it should be sent", required = true),
            ),
            risk = RiskLevel.CONFIRM,
            capabilities = setOf(Capability.CONTACTS),
        ),
        ToolSpec(
            DRAFT_SMS, "Open the SMS app with a drafted text message. The user presses send themselves.",
            listOf(
                ParamSpec("contact_name", ParamType.STRING, "Who to text (name or phone number)", required = true),
                ParamSpec("message", ParamType.STRING, "Message text", required = true),
            ),
            capabilities = setOf(Capability.CONTACTS),
        ),
        ToolSpec(
            DIAL, "Open the phone dialer with a contact's number filled in. The user presses call themselves.",
            listOf(ParamSpec("contact_name", ParamType.STRING, "Name or phone number", required = true)),
            capabilities = setOf(Capability.CONTACTS),
        ),
        ToolSpec(
            ANALYZE_SCREEN,
            "Look at the user's current screen (screenshot) and answer a question about it. Only use when the user asks " +
                "about their screen.",
            listOf(ParamSpec("question", ParamType.STRING, "What the user wants to know about the screen", required = true)),
            capabilities = setOf(Capability.SCREEN_VISION_ENABLED),
        ),
        ToolSpec(
            READ_SCREEN, "Read the visible text on the current screen (password fields are skipped).",
            capabilities = setOf(Capability.ACCESSIBILITY),
        ),
        ToolSpec(
            CLICK, "Tap a button or item on the current screen by its visible text or label.",
            listOf(ParamSpec("target", ParamType.STRING, "Visible text or label of the thing to tap", required = true)),
            capabilities = setOf(Capability.ACCESSIBILITY),
        ),
        ToolSpec(
            SCROLL, "Scroll the current screen.",
            listOf(ParamSpec("direction", ParamType.STRING, "Direction", required = true, enumValues = listOf("up", "down", "left", "right"))),
            capabilities = setOf(Capability.ACCESSIBILITY),
        ),
        ToolSpec(
            TYPE_TEXT, "Type text into the text field that currently has focus.",
            listOf(ParamSpec("text", ParamType.STRING, "Text to type", required = true)),
            capabilities = setOf(Capability.ACCESSIBILITY),
        ),
        ToolSpec(
            READ_NOTIFICATIONS, "Read the user's recent notifications (one-time codes are hidden).",
            capabilities = setOf(Capability.NOTIFICATION_ACCESS, Capability.NOTIFICATION_READING_ENABLED),
        ),
        ToolSpec(
            REMEMBER,
            "Save a preference or fact the user explicitly asked JARVIS to remember. Never store passwords, OTPs, PINs or card numbers.",
            listOf(
                ParamSpec("key", ParamType.STRING, "Short name, e.g. 'favorite music'", required = true),
                ParamSpec("value", ParamType.STRING, "What to remember", required = true),
            ),
            capabilities = setOf(Capability.MEMORY_ENABLED),
        ),
        ToolSpec(
            FORGET, "Delete a saved memory when the user asks to forget something.",
            listOf(ParamSpec("key", ParamType.STRING, "Name of the memory to delete", required = true)),
            capabilities = setOf(Capability.MEMORY_ENABLED),
        ),
    )

    private val byName = all.associateBy { it.name }

    fun get(name: String): ToolSpec? = byName[name]
}
