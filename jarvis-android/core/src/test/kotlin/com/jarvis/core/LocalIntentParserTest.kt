package com.jarvis.core

import com.jarvis.core.intent.ConversationContext
import com.jarvis.core.intent.LocalIntentParser
import com.jarvis.core.model.ToolCall
import com.jarvis.core.model.ToolResult
import com.jarvis.core.tools.ToolCatalog as T
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalIntentParserTest {

    private fun parse(text: String, ctx: ConversationContext = ConversationContext()): ToolCall =
        LocalIntentParser.parse(text, ctx).also { assertNotNull("No command parsed from: $text", it) }!!

    private fun assertCall(text: String, tool: String, vararg args: Pair<String, Any?>, ctx: ConversationContext = ConversationContext()) {
        val call = parse(text, ctx)
        assertEquals("tool for '$text'", tool, call.name)
        for ((k, v) in args) assertEquals("arg $k for '$text'", v, call.args[k])
    }

    // ---------------------------------------------------------------- English
    @Test fun englishOpenApps() {
        assertCall("Open YouTube", T.OPEN_APP, "app_name" to "youtube")
        assertCall("Hey Jarvis, open WhatsApp please", T.OPEN_APP, "app_name" to "whatsapp")
        assertCall("launch the chrome app", T.OPEN_APP, "app_name" to "chrome")
        assertCall("Open settings", T.OPEN_SETTINGS, "page" to "main")
    }

    @Test fun englishDeviceControls() {
        assertCall("Turn on the flashlight", T.FLASHLIGHT, "state" to "on")
        assertCall("torch off", T.FLASHLIGHT, "state" to "off")
        assertCall("Turn up the volume", T.SET_VOLUME, "action" to "up")
        assertCall("volume down", T.SET_VOLUME, "action" to "down")
        assertCall("set volume to 40 percent", T.SET_VOLUME, "action" to "set", "level" to 40)
        assertCall("mute", T.SET_VOLUME, "action" to "mute")
        assertCall("What's my battery level?", T.BATTERY)
        assertCall("what time is it", T.GET_TIME)
        assertCall("open wifi settings", T.OPEN_SETTINGS, "page" to "wifi")
        assertCall("turn on bluetooth", T.OPEN_SETTINGS, "page" to "bluetooth")
        assertCall("go home", T.SYSTEM_ACTION, "action" to "home")
        assertCall("open the notification panel", T.SYSTEM_ACTION, "action" to "notifications")
        assertCall("read my notifications", T.READ_NOTIFICATIONS)
        assertCall("take a screenshot", T.SYSTEM_ACTION, "action" to "screenshot")
    }

    @Test fun englishTimersAndAlarms() {
        assertCall("Set a timer for 5 minutes", T.SET_TIMER, "seconds" to 300)
        assertCall("timer for 1 hour 30 minutes", T.SET_TIMER, "seconds" to 5400)
        assertCall("set a timer for half an hour", T.SET_TIMER, "seconds" to 1800)
        assertCall("start a 90 second timer", T.SET_TIMER, "seconds" to 90)
        assertCall("Set an alarm for 7:30 am", T.SET_ALARM, "hour" to 7, "minute" to 30)
        assertCall("wake me up at 6 pm", T.SET_ALARM, "hour" to 18, "minute" to 0)
        assertCall("alarm for 7", T.SET_ALARM, "hour" to 7, "minute" to 0)
    }

    @Test fun englishMedia() {
        assertCall("pause the music", T.MEDIA_CONTROL, "action" to "pause")
        assertCall("next song", T.MEDIA_CONTROL, "action" to "next")
        assertCall("play the previous track", T.MEDIA_CONTROL, "action" to "previous")
        assertCall("resume", T.MEDIA_CONTROL, "action" to "play")
        assertCall("play Shape of You", T.PLAY_MUSIC, "query" to "shape of you")
        assertCall("what song is this", T.NOW_PLAYING)
    }

    @Test fun englishMessagingNeverSendsDirectly() {
        assertCall("send a whatsapp message to Rahul saying I will be late", T.DRAFT_WHATSAPP,
            "contact_name" to "rahul", "message" to "i will be late")
        assertCall("text mom saying on my way", T.DRAFT_SMS, "contact_name" to "mom", "message" to "on my way")
        assertCall("call Priya", T.DIAL, "contact_name" to "priya")
    }

    @Test fun englishScreen() {
        assertCall("What is on my screen?", T.ANALYZE_SCREEN)
        assertCall("Explain this page", T.ANALYZE_SCREEN)
        assertCall("Read this text", T.READ_SCREEN)
        assertCall("find the settings button", T.ANALYZE_SCREEN)
        assertCall("help me navigate", T.ANALYZE_SCREEN)
        assertCall("tap on Sign in", T.CLICK, "target" to "sign in")
        assertCall("scroll down", T.SCROLL, "direction" to "down")
    }

    // ---------------------------------------------------------------- Hindi (Devanagari)
    @Test fun hindiCommands() {
        assertCall("यूट्यूब खोलो", T.OPEN_APP, "app_name" to "यूट्यूब")
        assertCall("टॉर्च चालू करो", T.FLASHLIGHT, "state" to "on")
        assertCall("टॉर्च बंद करो", T.FLASHLIGHT, "state" to "off")
        assertCall("आवाज़ बढ़ाओ", T.SET_VOLUME, "action" to "up")
        assertCall("आवाज कम करो", T.SET_VOLUME, "action" to "down")
        assertCall("पांच मिनट का टाइमर लगाओ", T.SET_TIMER, "seconds" to 300)
        assertCall("सुबह सात बजे का अलार्म लगाओ", T.SET_ALARM, "hour" to 7, "minute" to 0)
        assertCall("बैटरी कितनी है", T.BATTERY)
        assertCall("स्क्रीन पर क्या है", T.ANALYZE_SCREEN)
        assertCall("होम स्क्रीन पर जाओ", T.SYSTEM_ACTION, "action" to "home")
        assertCall("राहुल को कॉल करो", T.DIAL, "contact_name" to "राहुल")
        assertCall("वाईफाई सेटिंग खोलो", T.OPEN_SETTINGS, "page" to "wifi")
        assertCall("अगला गाना", T.MEDIA_CONTROL, "action" to "next")
        assertCall("२ मिनट का टाइमर", T.SET_TIMER, "seconds" to 120)
    }

    // ---------------------------------------------------------------- Hinglish (romanised)
    @Test fun hinglishCommands() {
        assertCall("youtube kholo", T.OPEN_APP, "app_name" to "youtube")
        assertCall("WhatsApp khol do", T.OPEN_APP, "app_name" to "whatsapp")
        assertCall("torch on karo", T.FLASHLIGHT, "state" to "on")
        assertCall("torch band kar do", T.FLASHLIGHT, "state" to "off")
        assertCall("volume badhao", T.SET_VOLUME, "action" to "up")
        assertCall("awaaz kam karo", T.SET_VOLUME, "action" to "down")
        assertCall("10 minute ka timer lagao", T.SET_TIMER, "seconds" to 600)
        assertCall("do minute ka timer laga do", T.SET_TIMER, "seconds" to 120)
        assertCall("subah 6 baje ka alarm lagao", T.SET_ALARM, "hour" to 6, "minute" to 0)
        assertCall("shaam 7 baje alarm laga do", T.SET_ALARM, "hour" to 19, "minute" to 0)
        assertCall("saade 8 baje ka alarm", T.SET_ALARM, "hour" to 8, "minute" to 30)
        assertCall("battery kitni hai", T.BATTERY)
        assertCall("kitne baje hain", T.GET_TIME)
        assertCall("youtube pe minecraft videos dikhao", T.SEARCH_YOUTUBE, "query" to "minecraft videos")
        assertCall("arijit singh ke gaane bajao", T.PLAY_MUSIC, "query" to "arijit singh")
        assertCall("rahul ko message bhejo ki main late aaunga", T.DRAFT_WHATSAPP,
            "contact_name" to "rahul", "message" to "main late aaunga")
        assertCall("mummy ko call karo", T.DIAL, "contact_name" to "mummy")
        assertCall("screen pe kya hai", T.ANALYZE_SCREEN)
        assertCall("home jao", T.SYSTEM_ACTION, "action" to "home")
        assertCall("agla gaana", T.MEDIA_CONTROL, "action" to "next")
    }

    // ---------------------------------------------------------------- follow-ups
    @Test fun followUpConversationFromTheBrief() {
        val ctx = ConversationContext()
        val open = parse("Open YouTube", ctx)
        assertEquals(T.OPEN_APP, open.name)
        ctx.record(open, ToolResult.ok("Opening YouTube.", mapOf("app" to "YouTube")))

        val find = parse("Find Minecraft survival videos", ctx)
        assertEquals(T.SEARCH_YOUTUBE, find.name)
        assertEquals("minecraft survival videos", find.args["query"])
        ctx.record(find, ToolResult.ok("Searching."))

        val switch = parse("Actually, open Chrome instead.", ctx)
        assertEquals(T.OPEN_APP, switch.name)
        assertEquals("chrome", switch.args["app_name"])
        assertEquals(true, switch.args["switch"])
    }

    @Test fun genericSearchUsesTheAppYouAreIn() {
        val ctx = ConversationContext()
        assertEquals(T.WEB_SEARCH, parse("search for best budget phones", ctx).name)
        ctx.record(ToolCall(T.OPEN_APP, mapOf("app_name" to "youtube")), ToolResult.ok("ok", mapOf("app" to "YouTube")))
        val call = parse("search for lofi music", ctx)
        assertEquals(T.SEARCH_YOUTUBE, call.name)
        assertEquals("lofi music", call.args["query"])
    }

    @Test fun hinglishCorrection() {
        val call = parse("nahi, chrome kholo")
        assertEquals(T.OPEN_APP, call.name)
        assertEquals("chrome", call.args["app_name"])
        assertEquals(true, call.args["switch"])
    }

    // ---------------------------------------------------------------- things that belong to the AI
    @Test fun openQuestionsGoToTheAiBrain() {
        assertNull(LocalIntentParser.parse("What is the capital of France?"))
        assertNull(LocalIntentParser.parse("Tell me a joke"))
        assertNull(LocalIntentParser.parse("write a poem about the rain"))
        assertNull(LocalIntentParser.parse("explain quantum computing simply"))
        assertNull(LocalIntentParser.parse("mujhe ek kahani sunao jo bahut lambi ho aur jisme ek raja ho"))
        assertNull(LocalIntentParser.parse("Hey Jarvis"))
    }

    @Test fun stopCommands() {
        assertTrue(LocalIntentParser.isStopCommand("Stop"))
        assertTrue(LocalIntentParser.isStopCommand("Jarvis, stop."))
        assertTrue(LocalIntentParser.isStopCommand("bas karo"))
        assertTrue(LocalIntentParser.isStopCommand("रुको"))
        assertFalse(LocalIntentParser.isStopCommand("stop the music"))
    }

    @Test fun memoryCommands() {
        assertCall("remember that my favorite color is blue", T.REMEMBER, "key" to "favorite color", "value" to "blue")
        assertCall("yaad rakhna ki mera favourite game minecraft hai", T.REMEMBER)
        assertCall("forget my favorite color", T.FORGET, "key" to "favorite color")
    }
}
