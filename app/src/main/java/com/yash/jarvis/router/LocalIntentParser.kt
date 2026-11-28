package com.yash.jarvis.router

/**
 * Fast, offline understanding of common commands in English, Hindi (Devanagari) and Hinglish.
 * Anything it can't parse confidently goes to the Gemini brain.
 */
object LocalIntentParser {

    data class Context(val lastApp: String? = null)

    fun normalize(raw: String): String {
        var s = raw.lowercase().trim()
        // Devanagari digits -> ASCII
        s = s.map { c -> if (c in '०'..'९') ('0' + (c - '०')) else c }.joinToString("")
        s = s.replace(ure("""[,!?।"“”]"""), " ")
        s = s.replace(ure("""^(hey|hi|ok|okay|hello|ae|arey|are|अरे|हे)\s+"""), "")
        s = s.replace(ure("""^(jarvis|जार्विस|जारविस)\b\s*"""), "")
        s = s.replace(ure("""\b(please|plz|pls|zara|jara|ज़रा|जरा|kripya|कृपया)\b"""), " ")
        s = s.replace(ure("""^(actually|no|nahi|nahin|wait|arey|nope)\b\s*"""), "")
        s = s.replace(ure("""\b(instead|instead of that|uske bajaye)\b"""), " ")
        return s.replace(ure("""\s+"""), " ").trim().trimEnd('.')
    }

    fun parse(raw: String, ctx: Context = Context()): Command? {
        val t = normalize(raw)
        if (t.isEmpty()) return null

        parseStop(t)?.let { return it }
        parseScreen(t)?.let { return it }
        parseFlashlight(t)?.let { return it }
        parseVolume(t)?.let { return it }
        parseTimer(t)?.let { return it }
        parseAlarm(t)?.let { return it }
        parseBattery(t)?.let { return it }
        parseTime(t)?.let { return it }
        parseMedia(t)?.let { return it }
        parseNavigation(t)?.let { return it }
        parseSettings(t)?.let { return it }
        parseWhatsApp(t)?.let { return it }
        parseRemember(t)?.let { return it }
        parseYouTube(t, ctx)?.let { return it }
        parseWebSearch(t, ctx)?.let { return it }
        parseOpenApp(t)?.let { return it }
        return null
    }

    // ---------- individual intents ----------

    private val stopWords = setOf("stop", "ruko", "ruk jao", "bas", "chup", "chup raho", "cancel", "बस", "रुको", "चुप", "shut up", "stop it", "stop talking")
    private fun parseStop(t: String) = if (t in stopWords) Command.Stop else null

    private val onWords = ure("""\b(on|jalao|jala do|chalu|chalao|start|enable|kholo|ऑन|जलाओ|चालू|जला)\b|turn on|switch on|जला दो""")
    private val offWords = ure("""\b(off|band|bujhao|bujha do|disable|ऑफ|बंद|बुझाओ)\b|turn off|switch off""")

    private fun parseFlashlight(t: String): Command? {
        if (!ure("""torch|flash ?light|flash|टॉर्च|फ्लैश""").containsMatchIn(t)) return null
        return when {
            offWords.containsMatchIn(t) -> Command.Flashlight(false)
            onWords.containsMatchIn(t) -> Command.Flashlight(true)
            else -> Command.Flashlight(true)
        }
    }

    private fun parseVolume(t: String): Command? {
        val mentionsVolume = ure("""volume|awaaz|awaz|aawaz|aavaz|आवाज़|आवाज|वॉल्यूम|sound""").containsMatchIn(t)
        if (!mentionsVolume) {
            if (ure("""^(mute|unmute)( (the )?(phone|music|media))?$""").matches(t)) {
                return Command.Volume(if (t.startsWith("un")) VolumeAction.UNMUTE else VolumeAction.MUTE)
            }
            return null
        }
        ure("""(\d{1,3})\s*(%|percent|pratishat|प्रतिशत)?""").find(t)?.let { m ->
            val v = m.groupValues[1].toInt().coerceIn(0, 100)
            return Command.Volume(VolumeAction.SET, v)
        }
        return when {
            ure("""unmute""").containsMatchIn(t) -> Command.Volume(VolumeAction.UNMUTE)
            ure("""mute|silent|म्यूट""").containsMatchIn(t) -> Command.Volume(VolumeAction.MUTE)
            ure("""\b(max|maximum|full|poora|pura|पूरी|फुल)\b""").containsMatchIn(t) -> Command.Volume(VolumeAction.MAX)
            ure("""\b(down|decrease|lower|reduce|kam|ghatao|dheere|dheemi|kum|कम|धीमी|घटाओ)\b""").containsMatchIn(t) -> Command.Volume(VolumeAction.DOWN)
            ure("""\b(up|increase|raise|badhao|badha|tez|zyada|jyada|louder|बढ़ाओ|बढ़ा|तेज|ज़्यादा|ज्यादा)\b""").containsMatchIn(t) -> Command.Volume(VolumeAction.UP)
            else -> null
        }
    }

    private val durationRe = ure("""(\d+)\s*(seconds?|secs?|सेकंड|second|minutes?|mins?|मिनट|minat|hours?|hrs?|ghante|ghanta|घंटे|घंटा)""")

    fun parseDurationSeconds(t: String): Int? {
        var total = 0
        var found = false
        for (m in durationRe.findAll(t)) {
            found = true
            val n = m.groupValues[1].toInt()
            val unit = m.groupValues[2]
            total += when {
                unit.startsWith("h") || unit.startsWith("ghant") || unit.startsWith("घंट") -> n * 3600
                unit.startsWith("m") || unit.startsWith("मिनट") -> n * 60
                else -> n
            }
        }
        if (!found) {
            if (ure("""half an hour|aadha ghanta|आधा घंटा""").containsMatchIn(t)) return 1800
        }
        return if (found && total > 0) total else null
    }

    private fun parseTimer(t: String): Command? {
        if (!ure("""timer|टाइमर""").containsMatchIn(t)) return null
        val secs = parseDurationSeconds(t) ?: return null
        return Command.SetTimer(secs, null)
    }

    /** Parses "7:30 pm", "6 baje", "subah 6 baje", "raat 10:15", "सुबह 6 बजे". */
    fun parseClock(t: String): Pair<Int, Int>? {
        val m = ure("""(\d{1,2})(?:[:.\s](\d{2}))?\s*(a\.?m\.?|p\.?m\.?|baje|बजे)?""")
            .findAll(t)
            .firstOrNull { it.groupValues[2].isNotEmpty() || it.groupValues[3].isNotEmpty() }
            ?: return null
        var hour = m.groupValues[1].toInt()
        val minute = m.groupValues[2].ifEmpty { "0" }.toInt()
        if (hour > 23 || minute > 59) return null
        val suffix = m.groupValues[3]
        val isPm = suffix.startsWith("p") ||
            ure("""shaam|sham|raat|evening|night|dopahar|dopehar|afternoon|शाम|रात|दोपहर""").containsMatchIn(t)
        val isAm = suffix.startsWith("a") || ure("""subah|morning|सुबह|savere""").containsMatchIn(t)
        if (isPm && hour in 1..11) hour += 12
        if (isAm && hour == 12) hour = 0
        return hour to minute
    }

    private fun parseAlarm(t: String): Command? {
        if (!ure("""alarm|अलार्म|jagana|jaga dena|wake me""").containsMatchIn(t)) return null
        val (h, m) = parseClock(t) ?: return null
        return Command.SetAlarm(h, m, null)
    }

    private fun parseBattery(t: String) =
        if (ure("""battery|बैटरी|charge kitna|kitna charge|charging""").containsMatchIn(t)) Command.Battery else null

    private fun parseTime(t: String) =
        if (ure("""what time|time kya|kitne baje|samay kya|टाइम क्या|कितने बजे|current time|time batao""").containsMatchIn(t)) Command.Time else null

    private fun parseMedia(t: String): Command? {
        val music = ure("""song|music|gaana|gana|गाना|गाने|track|media|playback""").containsMatchIn(t)
        return when {
            ure("""\b(next|agla|skip|अगला)\b""").containsMatchIn(t) && (music || t.startsWith("next") || t.startsWith("skip")) -> Command.Media(MediaAction.NEXT)
            ure("""\b(previous|pichla|pichhla|last|पिछला)\b""").containsMatchIn(t) && music -> Command.Media(MediaAction.PREVIOUS)
            ure("""\b(pause|roko|rok do|stop|रोको|बंद)\b""").containsMatchIn(t) && music -> Command.Media(MediaAction.PAUSE)
            t == "pause" -> Command.Media(MediaAction.PAUSE)
            ure("""\b(resume|play|chalao|bajao|चलाओ|बजाओ)\b""").containsMatchIn(t) && music &&
                !ure("""youtube|on spotify""").containsMatchIn(t) -> Command.Media(MediaAction.PLAY)
            t == "resume" || t == "play" -> Command.Media(MediaAction.PLAY)
            else -> null
        }
    }

    private fun parseNavigation(t: String): Command? = when {
        ure("""^(go )?(to )?home( screen)?$|home (jao|par jao|pe jao|chalo)|होम (जाओ|स्क्रीन)|go to home|^home$""").containsMatchIn(t) -> Command.Navigate(NavAction.HOME)
        ure("""^(go )?back$|back (jao|karo)|peeche (jao|jaao)|पीछे जाओ|वापस जाओ|go back""").containsMatchIn(t) -> Command.Navigate(NavAction.BACK)
        ure("""recent apps|recents|recent screen|हाल के ऐप""").containsMatchIn(t) -> Command.Navigate(NavAction.RECENTS)
        ure("""quick settings|quick panel""").containsMatchIn(t) -> Command.Navigate(NavAction.QUICK_SETTINGS)
        ure("""notification (panel|bar|shade)|notifications? (kholo|dikhao|open|show)|(open|show)( my)? notifications|नोटिफिकेशन""").containsMatchIn(t) -> Command.Navigate(NavAction.NOTIFICATIONS)
        else -> null
    }

    private fun parseSettings(t: String): Command? {
        val wantsOpen = ure("""open|kholo|khol do|show|dikhao|settings?|सेटिंग|खोलो""").containsMatchIn(t)
        if (!wantsOpen) return null
        return when {
            ure("""wi-?fi|wifi|वाईफाई|वाई-फाई""").containsMatchIn(t) -> Command.OpenSettings(SettingsPanel.WIFI)
            ure("""bluetooth|ब्लूटूथ""").containsMatchIn(t) -> Command.OpenSettings(SettingsPanel.BLUETOOTH)
            ure("""mobile data|internet settings""").containsMatchIn(t) -> Command.OpenSettings(SettingsPanel.INTERNET)
            ure("""display|brightness|ब्राइटनेस""").containsMatchIn(t) && ure("""setting""").containsMatchIn(t) -> Command.OpenSettings(SettingsPanel.DISPLAY)
            ure("""sound settings|ringtone""").containsMatchIn(t) -> Command.OpenSettings(SettingsPanel.SOUND)
            ure("""battery settings""").containsMatchIn(t) -> Command.OpenSettings(SettingsPanel.BATTERY)
            ure("""location|gps""").containsMatchIn(t) && ure("""setting|kholo|open""").containsMatchIn(t) -> Command.OpenSettings(SettingsPanel.LOCATION)
            ure("""accessibility""").containsMatchIn(t) -> Command.OpenSettings(SettingsPanel.ACCESSIBILITY)
            ure("""^(open )?(phone )?settings?( kholo| open karo| app)?$|^settings? kholo$|सेटिंग्स? खोलो""").containsMatchIn(t) -> Command.OpenSettings(SettingsPanel.MAIN)
            else -> null
        }
    }

    private fun parseScreen(t: String): Command? {
        ure("""^(?:click|tap|press|dabao)\s+(?:on\s+)?(?:the\s+)?(.+?)(?:\s+button)?$""").find(t)?.let {
            return Command.ClickText(it.groupValues[1].trim())
        }
        ure("""^(.+?)\s+(?:button\s+)?(?:pe|par|पर|पे)\s+(?:click|tap|क्लिक)\s*(?:karo|kar do|करो)?$""").find(t)?.let {
            return Command.ClickText(it.groupValues[1].trim())
        }
        if (ure("""scroll (down|neeche)|neeche scroll|नीचे स्क्रॉल|scroll karo""").containsMatchIn(t)) return Command.Scroll(true)
        if (ure("""scroll up|upar scroll|ऊपर स्क्रॉल""").containsMatchIn(t)) return Command.Scroll(false)
        if (ure("""^help me navigate|navigate (karne|karo)|kaise jaun|kahan dabaun""").containsMatchIn(t)) return Command.DescribeScreen(t)
        val screenWords = ure("""screen|page|this text|ye text|yeh text|स्क्रीन|पेज|button kahan|find the button|which button""")
        if (screenWords.containsMatchIn(t) &&
            ure("""what|explain|read|describe|kya|batao|samjhao|padho|help|navigate|find|kahan|क्या|बताओ|पढ़ो|समझाओ""").containsMatchIn(t)
        ) return Command.DescribeScreen(t)
        return null
    }

    private fun parseWhatsApp(t: String): Command? {
        if (!ure("""whatsapp|whats app|व्हाट्सएप""").containsMatchIn(t)) return null
        ure("""(?:send\s+)?(?:a\s+)?(?:whatsapp|whats app)\s+(?:message\s+|msg\s+)?to\s+(.+?)\s+(?:saying|that|ki|:)\s+(.+)""").find(t)?.let {
            return Command.WhatsAppMessage(it.groupValues[1].trim(), it.groupValues[2].trim())
        }
        ure("""(.+?)\s+ko\s+(?:whatsapp|whats app)\s+(?:pe\s+|par\s+)?(?:message\s+|msg\s+)?(?:bhejo|karo|send karo|kar do)?\s*(?:ki\s+)?(.+)""").find(t)?.let {
            val msg = it.groupValues[2].replace(ure("""\s*(bhejo|bhej do|send karo)$"""), "").trim()
            if (msg.isNotEmpty()) return Command.WhatsAppMessage(it.groupValues[1].trim(), msg)
        }
        return null
    }

    private fun parseRemember(t: String): Command? {
        ure("""^(?:remember|yaad rakhna|yaad rakho|याद रखना|याद रखो)\s+(?:that\s+|ki\s+)?(.+)""").find(t)?.let {
            return Command.Remember(it.groupValues[1].trim())
        }
        return null
    }

    private fun parseYouTube(t: String, ctx: Context): Command? {
        val yt = ure("""youtube|you tube|यूट्यूब""")
        if (yt.containsMatchIn(t)) {
            ure("""(?:search|find|play|dhundo|chalao|lagao)\s+(?:for\s+)?(.+?)\s+(?:on|in|pe|par)\s+(?:youtube|you tube)""").find(t)?.let {
                return Command.YouTubeSearch(cleanQuery(it.groupValues[1]))
            }
            ure("""(?:youtube|you tube)\s+(?:pe|par|on)\s+(.+?)\s+(?:search|dhundo|chalao|lagao|dikhao)(?:\s+karo)?$""").find(t)?.let {
                return Command.YouTubeSearch(cleanQuery(it.groupValues[1]))
            }
            ure("""(?:open\s+)?(?:youtube|you tube)\s+(?:and\s+)?(?:search|find|play)\s+(?:for\s+)?(.+)""").find(t)?.let {
                return Command.YouTubeSearch(cleanQuery(it.groupValues[1]))
            }
            return null
        }
        // Follow-up: "find minecraft survival videos" right after opening YouTube
        val videos = ure("""videos?|वीडियो""").containsMatchIn(t)
        val searchVerb = ure("""^(find|search|show|play|dhundo|dikhao|lagao|chalao)\b|\b(dhundo|dikhao|search karo|lagao|chalao)$""")
        if (searchVerb.containsMatchIn(t) && (videos || ctx.lastApp?.contains("youtube") == true)) {
            val q = t.replace(ure("""^(find|search( for)?|show( me)?|play|dhundo|dikhao|lagao|chalao)\s+"""), "")
                .replace(ure("""\s+(dhundo|dikhao|search karo|lagao|chalao)$"""), "")
            if (q.isNotBlank()) return Command.YouTubeSearch(cleanQuery(q))
        }
        return null
    }

    private fun parseWebSearch(t: String, ctx: Context): Command? {
        ure("""^(?:google|search google for|search the web for|web search)\s+(.+)""").find(t)?.let {
            return Command.WebSearch(cleanQuery(it.groupValues[1]))
        }
        ure("""(.+?)\s+(?:google|chrome)\s+(?:pe|par)\s+(?:search|dhundo)""").find(t)?.let {
            return Command.WebSearch(cleanQuery(it.groupValues[1]))
        }
        if (ctx.lastApp?.contains("chrome") == true) {
            ure("""^(?:search|search for|find|dhundo)\s+(.+)""").find(t)?.let {
                return Command.WebSearch(cleanQuery(it.groupValues[1]))
            }
        }
        return null
    }

    private fun parseOpenApp(t: String): Command? {
        val patterns = listOf(
            ure("""^(?:open|launch|start|run|switch to|go to|chalu karo)\s+(?:the\s+)?(.+?)(?:\s+app(?:lication)?)?$"""),
            ure("""^(.+?)\s+(?:app\s+)?(?:kholo|khol do|open karo|open kar do|chalao|chalu karo|launch karo|start karo|खोलो|चलाओ|ओपन करो)$"""),
        )
        for (p in patterns) {
            val m = p.find(t) ?: continue
            val name = m.groupValues[1].trim().removeSuffix(" app").trim()
            if (name.isNotEmpty() && name.split(" ").size <= 4) return Command.OpenApp(name)
        }
        return null
    }

    private fun cleanQuery(q: String) = q.trim()
        .removeSuffix(" karo").removeSuffix(" videos dikhao")
        .trim()
}
