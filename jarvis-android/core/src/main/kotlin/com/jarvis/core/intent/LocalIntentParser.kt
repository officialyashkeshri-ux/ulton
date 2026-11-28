package com.jarvis.core.intent

import com.jarvis.core.model.ToolCall
import com.jarvis.core.model.ToolResult
import com.jarvis.core.safety.TextNormalizer
import com.jarvis.core.tools.ToolCatalog as T

/** What JARVIS remembers about the current exchange, so follow-ups work without repeating everything. */
class ConversationContext {
    @Volatile var lastApp: String? = null
        private set
    @Volatile var lastCall: ToolCall? = null
        private set
    @Volatile var lastQuery: String? = null
        private set

    fun record(call: ToolCall, result: ToolResult) {
        if (!result.success) return
        lastCall = call
        when (call.name) {
            T.OPEN_APP -> lastApp = AppMatcher.canonical(result.data["app"]?.toString() ?: call.string("app_name").orEmpty())
            T.SEARCH_YOUTUBE -> { lastApp = "youtube"; lastQuery = call.string("query") }
            T.WEB_SEARCH -> { lastApp = "chrome"; lastQuery = call.string("query") }
            T.PLAY_MUSIC -> lastQuery = call.string("query")
        }
    }

    fun clear() { lastApp = null; lastCall = null; lastQuery = null }
}

/**
 * Fast, offline understanding of common phone commands in English, Hindi and Hinglish.
 * Anything it is not sure about returns null and goes to the Gemini brain instead.
 */
object LocalIntentParser {

    private fun w(alts: String) = TextNormalizer.wordRegex(alts)
    private fun Regex.matchEntire2(s: String) = this.matchEntire(s)

    private val wakePrefix = Regex("^(?:(?:hey|hi|ok|okay|hello|हे|ओके)\\s+)?(?:jarvis|jarwis|javis|जार्विस|जारविस)\\s*")
    private val politeWords = w("please|plz|pls|kindly|zara|jara|ज़रा|जरा|कृपया|can you|could you|will you|would you")
    private val leadingCorrection = Regex("^(?:actually|no|wait|sorry|nahi|nahin|नहीं|अरे)\\s+")
    private val spaces = Regex("\\s+")

    private val stopPhrases = setOf(
        "stop", "stop it", "stop talking", "be quiet", "quiet", "shut up", "silence", "cancel", "enough", "that's enough",
        "thats enough", "bas", "bas karo", "chup", "chup raho", "chup ho jao", "ruko", "ruk jao", "रुको", "बस", "बस करो",
        "चुप", "चुप रहो", "stop jarvis", "jarvis stop",
    )

    fun isStopCommand(text: String): Boolean = clean(text).first in stopPhrases

    /** Returns normalized text and whether the user is correcting a previous request. */
    private fun clean(text: String): Pair<String, Boolean> {
        var t = TextNormalizer.normalize(NumberParsing.devanagariDigitsToAscii(text))
        t = t.replace(wakePrefix, "")
        val correction = leadingCorrection.containsMatchIn(t) || w("instead|बजाय|balki").containsMatchIn(t)
        t = t.replace(leadingCorrection, "")
        t = t.replace(politeWords, " ").replace(w("instead|बजाय"), " ")
        t = t.replace(spaces, " ").trim()
        return t to correction
    }

    fun parse(text: String, ctx: ConversationContext = ConversationContext()): ToolCall? {
        val (t, correction) = clean(text)
        if (t.isBlank()) return null
        return messaging(t)
            ?: screen(t, text)
            ?: systemActions(t)
            ?: settings(t)
            ?: flashlight(t)
            ?: volume(t)
            ?: alarmOrTimer(t)
            ?: info(t)
            ?: media(t)
            ?: youtube(t, ctx)
            ?: music(t)
            ?: memory(t)
            ?: openApp(t, correction)
            ?: search(t, ctx)
    }

    private fun call(name: String, vararg args: Pair<String, Any?>) =
        ToolCall(name, args.filter { it.second != null }.toMap(), ToolCall.Source.LOCAL_PARSER)

    // ---------------------------------------------------------------- messaging & calls
    private val msgEn = listOf(
        Regex("^(?:send |write )?(?:a )?(?:whatsapp |sms |text )?(?:message|msg|text|whatsapp)(?: on whatsapp)? to (.+?) (?:on whatsapp |via whatsapp |on sms )?(?:saying|that says|that|telling|and say|:) (.+)$"),
        Regex("^(?:tell|message|text|whatsapp) (.+?) (?:on whatsapp |via whatsapp )?(?:saying|that) (.+)$"),
    )
    private val msgHinglish = Regex(
        "^(.+?) ko (?:whatsapp (?:pe |par )?)?(?:ek )?(?:message|msg|whatsapp|sms|text|massage) (?:bhejo|bhej do|karo|kar do|send karo|likho)?\\s*(?:ki|ke|that|kahan) (.+)$",
    )
    private val msgHinglish2 = Regex("^(.+?) ko (?:bolo|batao|bol do|kaho) ki (.+)$")
    private val msgHindi = Regex("^(.+?) को (?:व्हाट्सएप (?:पर )?)?(?:मैसेज|संदेश|मेसेज) (?:भेजो|भेज दो|करो|कर दो)?\\s*(?:कि)? (.+)$")
    private val callEn = Regex("^(?:call|dial|phone|ring|make a call to|place a call to) (.+)$")
    private val callHinglish = Regex("^(.+?) ko (?:call|phone|fon|kol) (?:karo|kar do|lagao|laga do|milao|karna)$")
    private val callHindi = Regex("^(.+?) को (?:कॉल|फ़ोन|फोन|कॉल) (?:करो|कर दो|लगाओ|मिलाओ)$")

    private fun messaging(t: String): ToolCall? {
        val sms = (w("sms|text message").containsMatchIn(t) || t.startsWith("text ")) && !w("whatsapp").containsMatchIn(t)
        val tool = if (sms) T.DRAFT_SMS else T.DRAFT_WHATSAPP
        for (r in msgEn) r.matchEntire(t)?.let { return call(tool, "contact_name" to it.groupValues[1].trim(), "message" to it.groupValues[2].trim()) }
        (msgHinglish.matchEntire(t) ?: msgHinglish2.matchEntire(t) ?: msgHindi.matchEntire(t))?.let {
            return call(tool, "contact_name" to it.groupValues[1].trim(), "message" to it.groupValues[2].trim())
        }
        (callEn.matchEntire(t) ?: callHinglish.matchEntire(t) ?: callHindi.matchEntire(t))?.let {
            val who = it.groupValues[1].replace(w("on whatsapp|now|abhi"), "").trim()
            if (who.isNotBlank()) return call(T.DIAL, "contact_name" to who)
        }
        return null
    }

    // ---------------------------------------------------------------- screen intelligence
    private val analyzeScreen = w(
        "whats on my screen|what is on my screen|whats on the screen|what is on the screen|what is this screen|" +
            "explain this page|explain this screen|explain the screen|explain what i am seeing|describe my screen|describe the screen|" +
            "describe this screen|what am i looking at|what am i seeing|help me navigate|look at my screen|see my screen|" +
            "screen pe kya hai|screen par kya hai|screen mein kya hai|ye screen kya hai|screen dekho|screen samjhao|page samjhao|" +
            "स्क्रीन पर क्या है|स्क्रीन में क्या है|यह पेज समझाओ|स्क्रीन देखो|स्क्रीन समझाओ",
    )
    private val findButton = Regex("^(?:find|where is|show me|locate) (?:the )?(.+?) (?:button|option|icon|link)$")
    private val readScreen = w(
        "read this text|read this page|read the screen|read my screen|read this|read the text|read it out|read what is on my screen|" +
            "read whats on my screen|ye padho|isko padho|padh ke sunao|padhkar sunao|screen padho|यह पढ़ो|इसे पढ़ो|पढ़कर सुनाओ|स्क्रीन पढ़ो",
    )
    private val clickEn = Regex("^(?:click|tap|press|select|hit) (?:on )?(?:the )?(.+?)(?: button| option| icon| link)?$")
    private val clickHinglish = Regex("^(.+?) (?:pe|par|per) (?:click|tap|press) (?:karo|kar do|karna)$|^(.+?) (?:dabao|daba do|dabaao)$")
    private val clickHindi = Regex("^(.+?) (?:पर क्लिक करो|पर टैप करो|दबाओ|दबा दो)$")
    private val scroll = Regex("^(?:scroll|swipe) (up|down|left|right)$|^(upar|neeche|niche|ऊपर|नीचे) (?:scroll|स्क्रॉल) (?:karo|करो|kar do)?$")
    private val typeText = Regex("^type (.+)$|^(.+?) (?:type karo|type kar do|टाइप करो)$")

    private fun screen(t: String, original: String): ToolCall? {
        if (analyzeScreen.containsMatchIn(t)) return call(T.ANALYZE_SCREEN, "question" to original.trim())
        findButton.matchEntire(t)?.let { return call(T.ANALYZE_SCREEN, "question" to "Where is the ${it.groupValues[1]} button on my screen, and how do I use it?") }
        if (readScreen.containsMatchIn(t) && !w("notification|notifications|नोटिफिकेशन").containsMatchIn(t)) return call(T.READ_SCREEN)
        scroll.matchEntire(t)?.let {
            val dir = (it.groupValues[1].ifBlank { it.groupValues[2] }).let { d ->
                when (d) { "upar", "ऊपर" -> "up"; "neeche", "niche", "नीचे" -> "down"; else -> d }
            }
            return call(T.SCROLL, "direction" to dir)
        }
        (clickEn.matchEntire(t) ?: clickHindi.matchEntire(t))?.let { return call(T.CLICK, "target" to it.groupValues[1].trim()) }
        clickHinglish.matchEntire(t)?.let {
            val target = it.groupValues[1].ifBlank { it.groupValues[2] }.trim()
            if (target.isNotBlank()) return call(T.CLICK, "target" to target)
        }
        typeText.matchEntire(t)?.let {
            val txt = it.groupValues[1].ifBlank { it.groupValues[2] }.trim()
            if (txt.isNotBlank() && !txt.startsWith("a message") && !txt.startsWith("message")) return call(T.TYPE_TEXT, "text" to txt)
        }
        return null
    }

    // ---------------------------------------------------------------- system navigation
    private fun systemActions(t: String): ToolCall? {
        val read = w("read|padho|sunao|batao|पढ़ो|सुनाओ|बताओ|what are|any new|kya hai|क्या है")
        val notif = w("notification|notifications|notification panel|नोटिफिकेशन|सूचनाएं|सूचना")
        if (notif.containsMatchIn(t)) {
            return if (read.containsMatchIn(t)) call(T.READ_NOTIFICATIONS) else call(T.SYSTEM_ACTION, "action" to "notifications")
        }
        val action = when {
            w("quick settings|quick setting|क्विक सेटिंग").containsMatchIn(t) -> "quick_settings"
            w("go home|home screen|go to home|go to the home screen|home jao|home pe jao|home par jao|home page pe jao|होम स्क्रीन|होम पर जाओ|होम जाओ").containsMatchIn(t) || t == "home" -> "home"
            w("go back|back jao|peeche jao|piche jao|wapas jao|vapas jao|वापस जाओ|पीछे जाओ").containsMatchIn(t) || t == "back" -> "back"
            w("recent apps|recents|recent screen|show recent|recent kholo|हाल के ऐप").containsMatchIn(t) -> "recents"
            w("lock the phone|lock my phone|lock phone|lock the screen|lock screen|phone lock karo|screen lock karo|फ़ोन लॉक करो|फोन लॉक करो").containsMatchIn(t) -> "lock_screen"
            w("take a screenshot|take screenshot|screenshot lo|screenshot le lo|screenshot|स्क्रीनशॉट").containsMatchIn(t) -> "screenshot"
            w("power menu|power options|power dialog|power button menu").containsMatchIn(t) -> "power_dialog"
            else -> null
        }
        return action?.let { call(T.SYSTEM_ACTION, "action" to it) }
    }

    // ---------------------------------------------------------------- settings pages
    private fun settings(t: String): ToolCall? {
        val mentionsSettings = w("settings|setting|सेटिंग|सेटिंग्स").containsMatchIn(t)
        val page = when {
            w("wifi|wi fi|wi-fi|वाईफाई|वाई फाई|वाईफ़ाई").containsMatchIn(t) -> "wifi"
            w("bluetooth|blue tooth|ब्लूटूथ").containsMatchIn(t) -> "bluetooth"
            w("airplane mode|flight mode|aeroplane mode|एयरप्लेन मोड|फ्लाइट मोड").containsMatchIn(t) -> "airplane"
            w("mobile data|data usage|cellular data|मोबाइल डेटा").containsMatchIn(t) -> "mobile_data"
            w("hotspot|internet|इंटरनेट").containsMatchIn(t) && (mentionsSettings || w("open|kholo|खोलो").containsMatchIn(t)) -> "internet"
            !mentionsSettings -> return null
            w("display|brightness|screen|डिस्प्ले|ब्राइटनेस").containsMatchIn(t) -> "display"
            w("sound|ringtone|आवाज़").containsMatchIn(t) -> "sound"
            w("battery|बैटरी").containsMatchIn(t) -> "battery"
            w("location|gps|लोकेशन").containsMatchIn(t) -> "location"
            w("apps|app|applications|ऐप्स").containsMatchIn(t) -> "apps"
            w("accessibility|एक्सेसिबिलिटी").containsMatchIn(t) -> "accessibility"
            w("storage|स्टोरेज").containsMatchIn(t) -> "storage"
            w("date|time").containsMatchIn(t) -> "date_time"
            w("developer").containsMatchIn(t) -> "developer"
            else -> "main"
        }
        return call(T.OPEN_SETTINGS, "page" to page)
    }

    // ---------------------------------------------------------------- flashlight
    private val torchWord = w("flashlight|flash light|torch|flash|टॉर्च|फ्लैशलाइट|फ़्लैशलाइट|फ्लैश लाइट|टार्च")
    private val onWord = w("on|chalu|chaalu|jala|jalao|jala do|start|enable|turn on|switch on|चालू|जलाओ|जला दो|ऑन|शुरू")
    private val offWord = w("off|band|bujha|bujhao|bujha do|disable|turn off|switch off|बंद|बुझाओ|बुझा दो|ऑफ")

    private fun flashlight(t: String): ToolCall? {
        if (!torchWord.containsMatchIn(t)) return null
        val state = when {
            offWord.containsMatchIn(t) -> "off"
            onWord.containsMatchIn(t) -> "on"
            else -> "toggle"
        }
        return call(T.FLASHLIGHT, "state" to state)
    }

    // ---------------------------------------------------------------- volume
    private fun volume(t: String): ToolCall? {
        val volWord = w("volume|awaaz|awaz|aawaz|avaaz|आवाज़|आवाज|वॉल्यूम|वोल्यूम|sound").containsMatchIn(t)
        val louder = w("louder|increase|raise|turn up|badhao|badha do|badhaao|tez|tez karo|zyada|jyada|up|बढ़ाओ|बढ़ा दो|तेज़|तेज|ज़्यादा|ज्यादा").containsMatchIn(t)
        val quieter = w("quieter|softer|lower|decrease|reduce|turn down|kam|kam karo|dheere|dheema|down|धीमा|धीमी|कम").containsMatchIn(t)
        if (!volWord && !w("louder|quieter|softer|mute|unmute|म्यूट").containsMatchIn(t)) return null
        val level = Regex("(\\d{1,3})").find(t)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0, 100)
        return when {
            w("unmute|un mute|अनम्यूट").containsMatchIn(t) -> call(T.SET_VOLUME, "action" to "unmute")
            w("mute|silent|chup|म्यूट").containsMatchIn(t) -> call(T.SET_VOLUME, "action" to "mute")
            w("max|maximum|full|poora|pura|पूरा|फुल").containsMatchIn(t) -> call(T.SET_VOLUME, "action" to "max")
            level != null -> call(T.SET_VOLUME, "action" to "set", "level" to level)
            quieter && !louder -> call(T.SET_VOLUME, "action" to "down")
            louder -> call(T.SET_VOLUME, "action" to "up")
            quieter -> call(T.SET_VOLUME, "action" to "down")
            else -> null
        }
    }

    // ---------------------------------------------------------------- alarms & timers
    private fun alarmOrTimer(t: String): ToolCall? {
        val timer = w("timer|countdown|टाइमर").containsMatchIn(t)
        val alarm = w("alarm|अलार्म|wake me up|wake me|jaga dena|utha dena|जगा देना|उठा देना").containsMatchIn(t)
        if (timer) {
            val secs = NumberParsing.parseDurationSeconds(t) ?: return null
            return call(T.SET_TIMER, "seconds" to secs.coerceIn(1, 86_400))
        }
        if (alarm) {
            val time = NumberParsing.parseClockTime(t) ?: return null
            return call(T.SET_ALARM, "hour" to time.hour, "minute" to time.minute)
        }
        return null
    }

    // ---------------------------------------------------------------- battery, time
    private fun info(t: String): ToolCall? {
        if (w("battery|बैटरी|charge kitna|charging kitni").containsMatchIn(t)) return call(T.BATTERY)
        val timeWord = w("time|samay|टाइम|समय|kitne baje|कितने बजे|kya baja|क्या बजा")
        val question = w("what|whats|tell|kya|kitne|kitna|क्या|कितने|बताओ|batao|current|abhi|अभी|is it")
        if (timeWord.containsMatchIn(t) && (question.containsMatchIn(t) || t == "time") &&
            !w("timer|alarm|youtube|video|screen time").containsMatchIn(t)
        ) return call(T.GET_TIME)
        if (w("what day is it|whats the date|what is the date|aaj kya date hai|aaj kaunsa din hai|आज क्या तारीख है|आज कौन सा दिन है").containsMatchIn(t)) return call(T.GET_TIME)
        return null
    }

    // ---------------------------------------------------------------- media controls
    private fun media(t: String): ToolCall? {
        if (w("whats playing|what is playing|what song is this|which song is this|kaunsa gaana|kaun sa gaana|konsa gana|कौन सा गाना").containsMatchIn(t)) return call(T.NOW_PLAYING)
        val mediaNoun = "(?: the)?(?: music| song| video| track| playback| gaana| gana| गाना)?"
        val action = when {
            Regex("^(?:pause|stop)$mediaNoun$").matches(t) || w("gaana roko|gana roko|music roko|music band karo|गाना रोको|गाना बंद करो|pause karo|पॉज़ करो|पॉज करो").containsMatchIn(t) -> "pause"
            Regex("^(?:next|skip)$mediaNoun(?: one| this)?$").matches(t) || Regex("^(?:play )?(?:the )?next (?:song|track|video)$").matches(t) ||
                w("agla gaana|agla gana|next gaana|next song lagao|अगला गाना|अगला").containsMatchIn(t) -> "next"
            Regex("^(?:previous|prev|back|last)$mediaNoun$").matches(t) || Regex("^(?:play )?(?:the )?(?:previous|last) (?:song|track|video)$").matches(t) ||
                w("pichla gaana|pichhla gaana|pichla gana|पिछला गाना").containsMatchIn(t) -> "previous"
            Regex("^(?:resume|play|continue|unpause)$mediaNoun$").matches(t) || w("gaana chalao|music chalao|resume karo|गाना चलाओ").containsMatchIn(t) && t.split(' ').size <= 3 -> "play"
            else -> null
        }
        return action?.let { call(T.MEDIA_CONTROL, "action" to it) }
    }

    // ---------------------------------------------------------------- YouTube
    private val ytEn = listOf(
        Regex("^(?:search|find|look up|look for|show me|play|search for|open) (.+?) (?:on|in) youtube$"),
        Regex("^youtube (?:search|play|find|search for) (.+)$"),
        Regex("^(?:search|find|show me|show|search for|look for) (?:some |me )?(.+? videos?)$"),
    )
    private val ytHinglish = listOf(
        Regex("^youtube (?:pe|par|per|mein|me|में|पर) (.+?) (?:search karo|search kar do|dhundho|dhundo|dhoondho|chalao|lagao|dikhao|khojo|खोजो|चलाओ|दिखाओ|सर्च करो)$"),
        Regex("^(.+?) youtube (?:pe|par|per|mein|me|में|पर) (?:search karo|search kar do|dhundho|dhundo|chalao|lagao|dikhao|khojo|खोजो|चलाओ|दिखाओ|सर्च करो)$"),
        Regex("^(?:यूट्यूब|youtube) (?:पर|में) (.+?) (?:खोजो|चलाओ|दिखाओ|सर्च करो|ढूंढो)$"),
        Regex("^(.+? (?:videos?|वीडियो)) (?:dikhao|dhundho|dhundo|search karo|lagao|दिखाओ|ढूंढो|खोजो)$"),
    )

    private fun youtube(t: String, ctx: ConversationContext): ToolCall? {
        for (r in ytEn + ytHinglish) r.matchEntire(t)?.let { m ->
            val q = m.groupValues[1].trim()
            if (q.isNotBlank() && q != "youtube") return call(T.SEARCH_YOUTUBE, "query" to q)
        }
        return null
    }

    // ---------------------------------------------------------------- music
    private val playEn = Regex("^(?:play|put on|listen to) (?:some |the song |song |music by |songs by )?(.+?)(?: on spotify| on youtube music| on my music app)?$")
    private val playHinglish = Regex("^(.+?) (?:ke |ka |ki )?(?:gaane |gane |gaana |gana |song |songs |music )?(?:bajao|baja do|chalao|chala do|lagao|laga do|sunao|play karo)$")
    private val playHindi = Regex("^(.+?) (?:के |का |की )?(?:गाने |गाना )?(?:बजाओ|बजा दो|सुनाओ|चलाओ)$")

    private fun music(t: String): ToolCall? {
        playEn.matchEntire(t)?.let { m ->
            val q = m.groupValues[1].trim()
            if (q.isNotBlank() && !w("video|videos").containsMatchIn(q)) return call(T.PLAY_MUSIC, "query" to q)
        }
        (playHinglish.matchEntire(t) ?: playHindi.matchEntire(t))?.let { m ->
            val q = m.groupValues[1].trim()
            if (q.isNotBlank() && q.split(' ').size <= 8 && !w("video|videos|वीडियो|torch|टॉर्च|youtube|यूट्यूब|timer|alarm").containsMatchIn(q)) {
                val music = w("gaane|gane|gaana|gana|song|songs|music|गाने|गाना|bajao|बजाओ|baja do|sunao").containsMatchIn(t)
                if (music) return call(T.PLAY_MUSIC, "query" to q)
            }
        }
        return null
    }

    // ---------------------------------------------------------------- memory
    private val rememberEn = Regex("^(?:remember|note|keep in mind|don't forget|dont forget) (?:that )?(.+)$")
    private val rememberHi = Regex("^(?:yaad rakhna|yaad rakho|yaad kar lo|याद रखना|याद रखो)(?: ki| कि)? (.+)$|^(.+?) (?:yaad rakhna|yaad rakho|याद रखना|याद रखो)$")
    private val forgetEn = Regex("^forget (?:about |that )?(?:my )?(.+)$|^(?:delete|remove) (?:the )?memory (?:about )?(.+)$")
    private val forgetHi = Regex("^(.+?) (?:bhool jao|bhul jao|bhool jaao|भूल जाओ)$")

    private fun memory(t: String): ToolCall? {
        (rememberEn.matchEntire(t) ?: rememberHi.matchEntire(t))?.let { m ->
            val fact = m.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.trim() ?: return null
            val (key, value) = MemoryKeys.split(fact)
            return call(T.REMEMBER, "key" to key, "value" to value)
        }
        (forgetEn.matchEntire(t) ?: forgetHi.matchEntire(t))?.let { m ->
            val key = m.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.trim() ?: return null
            return call(T.FORGET, "key" to key.removePrefix("my ").removePrefix("mera ").removePrefix("meri "))
        }
        return null
    }

    // ---------------------------------------------------------------- open apps
    private val openEn = Regex("^(?:open|launch|start|run|switch to|go to|take me to|show me|show) (?:the |my )?(.+?)(?: app| application)?(?: now)?$")
    private val openHinglish = Regex("^(.+?) (?:app |application )?(?:kholo|khol do|khol de|kholna|khol|open karo|open kar do|open kar|open|start karo|launch karo|chalu karo|pe jao|par jao|pe chalo|kholiye)$")
    private val openHindi = Regex("^(.+?) (?:ऐप |एप )?(?:खोलो|खोल दो|खोलें|खोलिए|खोलना|ओपन करो|ओपन कर दो|चालू करो|शुरू करो|पर जाओ)$")
    private val bareApp = Regex("^(.+?)$")

    private fun openApp(t: String, correction: Boolean): ToolCall? {
        val m = openEn.matchEntire(t) ?: openHinglish.matchEntire(t) ?: openHindi.matchEntire(t)
            ?: if (correction && t.split(' ').size <= 3) bareApp.matchEntire(t) else null
        m ?: return null
        val app = m.groupValues[1].trim()
        if (app.isBlank() || app.split(' ').size > 4) return null
        if (w("video|videos|song|music|website").containsMatchIn(app)) return null
        return call(T.OPEN_APP, "app_name" to app, "switch" to if (correction) true else null)
    }

    // ---------------------------------------------------------------- generic search
    private val searchEn = Regex("^(?:search|search for|google|look up|find|search the web for|search online for) (.+)$")
    private val searchHi = Regex("^(.+?) (?:search karo|search kar do|google karo|dhundho|dhundo|khojo|खोजो|सर्च करो|ढूंढो|गूगल करो)$")

    private fun search(t: String, ctx: ConversationContext): ToolCall? {
        val m = searchEn.matchEntire(t) ?: searchHi.matchEntire(t) ?: return null
        val q = m.groupValues[1].replace(Regex("^(?:for|about) "), "").replace(Regex(" (?:on google|online|on the web)$"), "").trim()
        if (q.isBlank()) return null
        return if (ctx.lastApp == "youtube") call(T.SEARCH_YOUTUBE, "query" to q) else call(T.WEB_SEARCH, "query" to q)
    }
}

/** Turns "my favorite color is blue" into key "favorite color" / value "blue". */
object MemoryKeys {
    fun split(fact: String): Pair<String, String> {
        val f = fact.trim()
        Regex("^(?:my |mera |meri |mere )?(.+?) (?:is|are|hai|hain|है) (.+)$").matchEntire(f)?.let {
            val key = it.groupValues[1].trim(); val value = it.groupValues[2].trim()
            if (key.split(' ').size <= 5) return key to value
        }
        Regex("^(?:mera |meri |mere )(.+?) (.+?) (?:hai|hain|है)$").matchEntire(f)?.let {
            return it.groupValues[1].trim() to it.groupValues[2].trim()
        }
        Regex("^i (like|love|prefer|hate|dislike|use) (.+)$").matchEntire(f)?.let {
            return "i ${it.groupValues[1]}" to it.groupValues[2].trim()
        }
        val words = f.split(' ')
        return words.take(4).joinToString(" ") to f
    }
}

/** Spots "Hey Jarvis" in a recognised phrase, tolerating common mis-hearings. */
object WakePhrase {
    private val pattern = Regex(
        "(?:^|\\s)(?:(?:hey|hi|ok|okay|hello|he|hay|a|हे|ओके|हाय)\\s+)?" +
            "(jarvis|jarviss|jarwis|jervis|javis|jarvas|jaavis|charvis|travis|जार्विस|जारविस|जर्विस|जार्वेस)(?=\\s|$)",
    )

    /** Null if no wake word; otherwise the command spoken after it (possibly empty). */
    fun detect(text: String): String? {
        val t = TextNormalizer.normalize(text)
        val m = pattern.find(t) ?: return null
        // "travis" alone is a real name; only accept it with a greeting in front.
        if (m.groupValues[1] == "travis" && !m.value.trim().contains(' ')) return null
        return t.substring(m.range.last + 1).trim()
    }
}
