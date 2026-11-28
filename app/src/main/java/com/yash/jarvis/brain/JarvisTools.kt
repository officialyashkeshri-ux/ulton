package com.yash.jarvis.brain

import com.yash.jarvis.router.Command
import com.yash.jarvis.router.MediaAction
import com.yash.jarvis.router.NavAction
import com.yash.jarvis.router.SettingsPanel
import com.yash.jarvis.router.VolumeAction
import org.json.JSONArray
import org.json.JSONObject

/**
 * The fixed menu of phone capabilities the AI may request. Each one maps to a typed [Command];
 * unknown tools are rejected — the model can never run arbitrary code on the phone.
 */
object JarvisTools {

    private fun fn(name: String, desc: String, props: JSONObject = JSONObject(), required: List<String> = emptyList()): JSONObject {
        val f = JSONObject().put("name", name).put("description", desc)
        if (props.length() > 0) {
            val params = JSONObject().put("type", "OBJECT").put("properties", props)
            if (required.isNotEmpty()) params.put("required", JSONArray(required))
            f.put("parameters", params)
        }
        return f
    }

    private fun str(desc: String) = JSONObject().put("type", "STRING").put("description", desc)
    private fun int(desc: String) = JSONObject().put("type", "INTEGER").put("description", desc)
    private fun bool(desc: String) = JSONObject().put("type", "BOOLEAN").put("description", desc)
    private fun enumOf(desc: String, values: List<String>) =
        JSONObject().put("type", "STRING").put("description", desc).put("enum", JSONArray(values))

    val declarations: JSONArray by lazy {
        JSONArray()
            .put(fn("open_app", "Open an installed app by its name, e.g. YouTube, WhatsApp, Chrome, Settings, Camera.",
                JSONObject().put("app_name", str("App name as the user said it")), listOf("app_name")))
            .put(fn("youtube_search", "Search YouTube for videos.",
                JSONObject().put("query", str("Search query")), listOf("query")))
            .put(fn("web_search", "Search the web in the browser.",
                JSONObject().put("query", str("Search query")), listOf("query")))
            .put(fn("open_url", "Open a website URL in the browser.",
                JSONObject().put("url", str("Full https URL")), listOf("url")))
            .put(fn("flashlight", "Turn the phone flashlight/torch on or off.",
                JSONObject().put("on", bool("true = on, false = off")), listOf("on")))
            .put(fn("set_volume", "Change media volume.",
                JSONObject()
                    .put("action", enumOf("What to do", VolumeAction.entries.map { it.name }))
                    .put("percent", int("Target 0-100, only for SET")), listOf("action")))
            .put(fn("media_control", "Control music/video playback in the current media app.",
                JSONObject().put("action", enumOf("Playback action", MediaAction.entries.map { it.name })), listOf("action")))
            .put(fn("set_alarm", "Set an alarm in the clock app.",
                JSONObject().put("hour", int("0-23, 24h clock")).put("minute", int("0-59")).put("label", str("Optional label")),
                listOf("hour", "minute")))
            .put(fn("set_timer", "Start a countdown timer.",
                JSONObject().put("seconds", int("Total duration in seconds")).put("label", str("Optional label")), listOf("seconds")))
            .put(fn("get_battery", "Read the battery percentage and charging state."))
            .put(fn("get_time", "Get the current local date and time."))
            .put(fn("open_settings", "Open a system settings screen.",
                JSONObject().put("panel", enumOf("Settings page", SettingsPanel.entries.map { it.name })), listOf("panel")))
            .put(fn("navigate", "System navigation: home screen, back, recent apps, notification panel, quick settings.",
                JSONObject().put("action", enumOf("Navigation", NavAction.entries.map { it.name })), listOf("action")))
            .put(fn("find_contact", "Look up a contact's name and number.",
                JSONObject().put("name", str("Contact name")), listOf("name")))
            .put(fn("prepare_whatsapp_message",
                "Draft a WhatsApp message. The user will be asked to confirm, then WhatsApp opens with the text ready; the user taps Send. Never claim it was sent.",
                JSONObject().put("contact", str("Contact name or phone number")).put("message", str("Message text")),
                listOf("contact", "message")))
            .put(fn("look_at_screen", "Look at the user's current screen (with their permission) to explain it, read text, find a button or help navigate.",
                JSONObject().put("question", str("What the user wants to know about the screen")), listOf("question")))
            .put(fn("tap_on_screen", "Tap a button or item on screen by its visible text.",
                JSONObject().put("text", str("Visible label of the item to tap")), listOf("text")))
            .put(fn("scroll_screen", "Scroll the current screen.",
                JSONObject().put("down", bool("true to scroll down, false to scroll up")), listOf("down")))
            .put(fn("remember", "Save a preference or fact the user explicitly asked you to remember. Never passwords, OTPs or PINs.",
                JSONObject().put("fact", str("What to remember")), listOf("fact")))
    }

    /** Maps a model tool call to a typed command, or null if the call is unknown/invalid. */
    fun toCommand(call: ToolCall): Command? {
        val a = call.args
        fun s(k: String) = a.optString(k, "").trim()
        return runCatching {
            when (call.name) {
                "open_app" -> s("app_name").takeIf { it.isNotEmpty() }?.let { Command.OpenApp(it) }
                "youtube_search" -> s("query").takeIf { it.isNotEmpty() }?.let { Command.YouTubeSearch(it) }
                "web_search" -> s("query").takeIf { it.isNotEmpty() }?.let { Command.WebSearch(it) }
                "open_url" -> s("url").takeIf { it.startsWith("http") }?.let { Command.OpenUrl(it) }
                "flashlight" -> Command.Flashlight(a.optBoolean("on", true))
                "set_volume" -> Command.Volume(
                    VolumeAction.valueOf(s("action").uppercase()),
                    if (a.has("percent")) a.optInt("percent") else null,
                )
                "media_control" -> Command.Media(MediaAction.valueOf(s("action").uppercase()))
                "set_alarm" -> Command.SetAlarm(a.getInt("hour"), a.optInt("minute", 0), s("label").ifEmpty { null })
                "set_timer" -> Command.SetTimer(a.getInt("seconds"), s("label").ifEmpty { null })
                "get_battery" -> Command.Battery
                "get_time" -> Command.Time
                "open_settings" -> Command.OpenSettings(SettingsPanel.valueOf(s("panel").uppercase()))
                "navigate" -> Command.Navigate(NavAction.valueOf(s("action").uppercase()))
                "find_contact" -> s("name").takeIf { it.isNotEmpty() }?.let { Command.FindContact(it) }
                "prepare_whatsapp_message" -> {
                    val c = s("contact"); val m = s("message")
                    if (c.isNotEmpty() && m.isNotEmpty()) Command.WhatsAppMessage(c, m) else null
                }
                "look_at_screen" -> Command.DescribeScreen(s("question").ifEmpty { "What is on my screen?" })
                "tap_on_screen" -> s("text").takeIf { it.isNotEmpty() }?.let { Command.ClickText(it) }
                "scroll_screen" -> Command.Scroll(a.optBoolean("down", true))
                "remember" -> s("fact").takeIf { it.isNotEmpty() }?.let { Command.Remember(it) }
                else -> null
            }
        }.getOrNull()
    }
}
