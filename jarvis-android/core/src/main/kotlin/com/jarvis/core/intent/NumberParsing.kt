package com.jarvis.core.intent

/** Number, duration and clock-time parsing for English, Hindi (Devanagari) and Hinglish. */
object NumberParsing {
    private val words: Map<String, Double> = buildMap {
        // English
        listOf(
            "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
            "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen", "twenty",
        ).forEachIndexed { i, w -> put(w, i.toDouble()) }
        put("thirty", 30.0); put("forty", 40.0); put("fifty", 50.0); put("sixty", 60.0)
        put("a", 1.0); put("an", 1.0); put("half", 0.5)
        // Hinglish (romanised Hindi)
        put("ek", 1.0); put("teen", 3.0); put("char", 4.0); put("chaar", 4.0); put("paanch", 5.0); put("panch", 5.0)
        put("chhe", 6.0); put("chhah", 6.0); put("saat", 7.0); put("aath", 8.0); put("nau", 9.0); put("das", 10.0)
        put("gyarah", 11.0); put("barah", 12.0); put("baarah", 12.0); put("pandrah", 15.0); put("bees", 20.0)
        put("pachees", 25.0); put("pachchis", 25.0); put("tees", 30.0); put("chalis", 40.0); put("chaalis", 40.0)
        put("pachas", 50.0); put("pachaas", 50.0); put("aadha", 0.5); put("adha", 0.5); put("dedh", 1.5); put("dhai", 2.5); put("dhaai", 2.5)
        // Hindi
        put("एक", 1.0); put("दो", 2.0); put("तीन", 3.0); put("चार", 4.0); put("पांच", 5.0); put("पाँच", 5.0)
        put("छह", 6.0); put("छः", 6.0); put("छे", 6.0); put("सात", 7.0); put("आठ", 8.0); put("नौ", 9.0); put("दस", 10.0)
        put("ग्यारह", 11.0); put("बारह", 12.0); put("पंद्रह", 15.0); put("पन्द्रह", 15.0); put("बीस", 20.0)
        put("पच्चीस", 25.0); put("तीस", 30.0); put("चालीस", 40.0); put("पचास", 50.0); put("साठ", 60.0)
        put("आधा", 0.5); put("आधे", 0.5); put("डेढ़", 1.5); put("डेढ", 1.5); put("ढाई", 2.5)
    }

    /** "do" (2 in Hindi) is also an English verb, so it only counts right before a unit. */
    private val ambiguous = mapOf("do" to 2.0)

    private val secondUnits = setOf("s", "sec", "secs", "second", "seconds", "sekand", "seconds", "सेकंड", "सेकेंड", "सेकण्ड")
    private val minuteUnits = setOf("m", "min", "mins", "minute", "minutes", "minat", "mint", "मिनट", "मिनिट")
    private val hourUnits = setOf("h", "hr", "hrs", "hour", "hours", "ghanta", "ghante", "ghanta", "घंटा", "घंटे", "घण्टे")
    private val clockUnits = setOf("baje", "bje", "बजे", "oclock", "o'clock")

    fun devanagariDigitsToAscii(text: String): String = buildString(text.length) {
        for (c in text) append(if (c in '०'..'९') '0' + (c - '०') else c)
    }

    private fun tokenValue(token: String, next: String?): Double? {
        token.toDoubleOrNull()?.let { return it }
        words[token]?.let { return it }
        ambiguous[token]?.let { v ->
            if (next != null && (next in secondUnits || next in minuteUnits || next in hourUnits || next in clockUnits)) return v
        }
        return null
    }

    /** Splits "5min" into "5 min" so units glued to digits still parse. */
    private fun tokenize(text: String): List<String> =
        devanagariDigitsToAscii(text).lowercase()
            .replace(Regex("(\\d)([a-z\\u0900-\\u097F])"), "$1 $2")
            .split(Regex("\\s+")).filter { it.isNotBlank() }

    /** Parses a spoken duration like "5 minutes", "1 hour 30 min", "aadha ghanta", "पांच मिनट". */
    fun parseDurationSeconds(text: String): Int? {
        val tokens = tokenize(text)
        var total = 0.0
        var found = false
        var i = 0
        while (i < tokens.size) {
            val value = tokenValue(tokens[i], tokens.getOrNull(i + 1))
            if (value != null) {
                // Allow "an hour", "half an hour", "dedh ghanta", "1 and a half hours"
                var j = i + 1
                var v = value
                if (tokens.getOrNull(j) == "and" && tokens.getOrNull(j + 1) == "a" && tokens.getOrNull(j + 2) == "half") {
                    v += 0.5; j += 3
                }
                if (v == 0.5 && (tokens.getOrNull(j) == "an" || tokens.getOrNull(j) == "a")) j++
                val unit = tokens.getOrNull(j)
                val mult = when (unit) {
                    in secondUnits -> 1
                    in minuteUnits -> 60
                    in hourUnits -> 3600
                    else -> 0
                }
                if (mult > 0) {
                    total += v * mult
                    found = true
                    i = j + 1
                    continue
                }
            }
            i++
        }
        return if (found && total >= 1) total.toInt() else null
    }

    data class ClockTime(val hour: Int, val minute: Int) {
        fun spoken(): String {
            val h12 = when { hour == 0 -> 12; hour > 12 -> hour - 12; else -> hour }
            val ampm = if (hour < 12) "AM" else "PM"
            return "%d:%02d %s".format(h12, minute, ampm)
        }
    }

    private val amWords = setOf("am", "a.m", "morning", "subah", "savere", "sawere", "सुबह", "सवेरे")
    private val pmWords = setOf("pm", "p.m", "evening", "afternoon", "night", "tonight", "shaam", "sham", "raat", "dopahar", "dopehar",
        "शाम", "रात", "दोपहर")

    /** Parses "7:30 am", "7 pm", "subah 7 baje", "saade 6 baje", "सुबह सात बजे", "6 45". */
    fun parseClockTime(text: String): ClockTime? {
        val raw = devanagariDigitsToAscii(text).lowercase().replace("a. m.", "am").replace("p. m.", "pm")
            .replace("a.m.", "am").replace("p.m.", "pm")
            .replace(Regex("(^|\\s)a m(\\s|$)"), " am ").replace(Regex("(^|\\s)p m(\\s|$)"), " pm ")
        val tokens = tokenize(raw.replace(Regex("(\\d)[:.](\\d{2})"), "$1 : $2"))
        var hour: Int? = null
        var minute = 0
        var i = 0
        while (i < tokens.size && hour == null) {
            val t = tokens[i]
            val next = tokens.getOrNull(i + 1)
            val v = tokenValue(t, next)
            if (v != null && v >= 0 && v <= 24 && v == Math.floor(v)) {
                val prev = tokens.getOrNull(i - 1)
                val isClock = next == ":" || next in clockUnits || next in amWords || next in pmWords ||
                    prev == "at" || prev in amWords || prev in pmWords || prev in setOf("saade", "sade", "sava", "sawa", "paune", "pone", "साढ़े", "सवा", "पौने") ||
                    (next?.toIntOrNull()?.let { it in 0..59 } == true && tokens.getOrNull(i + 2) !in minuteUnits)
                if (isClock) {
                    hour = v.toInt()
                    when {
                        next == ":" -> { minute = tokens.getOrNull(i + 2)?.toIntOrNull() ?: 0 }
                        next?.toIntOrNull() != null && next.toInt() in 0..59 -> minute = next.toInt()
                    }
                    when (prev) {
                        "saade", "sade", "साढ़े" -> minute = 30
                        "sava", "sawa", "सवा" -> minute = 15
                        "paune", "pone", "पौने" -> { minute = 45; hour = (hour!! + 23) % 24 }
                    }
                }
            }
            i++
        }
        if (hour == null) {
            // "alarm for 7" -> the first bare number that can be an hour
            hour = tokens.firstOrNull { it.toIntOrNull() in 0..23 }?.toInt()
        }
        val h = hour ?: return null
        if (minute !in 0..59) return null
        val isPm = tokens.any { it in pmWords }
        val isAm = tokens.any { it in amWords }
        val nightEarly = tokens.any { it == "raat" || it == "रात" } && h in 1..4
        val adjusted = when {
            nightEarly -> h
            isPm && h in 1..11 -> h + 12
            isAm && h == 12 -> 0
            else -> h
        }
        if (adjusted !in 0..23) return null
        return ClockTime(adjusted, minute)
    }

    fun spokenDuration(seconds: Int): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        val parts = buildList {
            if (h > 0) add("$h hour" + if (h > 1) "s" else "")
            if (m > 0) add("$m minute" + if (m > 1) "s" else "")
            if (s > 0) add("$s second" + if (s > 1) "s" else "")
        }
        return parts.joinToString(" ")
    }
}
