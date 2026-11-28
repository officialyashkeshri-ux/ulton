package com.jarvis.core.safety

import com.jarvis.core.model.LanguageMode

/** Works out which language to answer in when the mode is AUTO. */
object LanguageDetector {
    private val hinglishMarkers = setOf(
        "kholo", "khol", "karo", "kar", "hai", "hain", "ko", "ka", "ki", "ke", "mujhe", "kya", "kitni", "kitna",
        "chalao", "chala", "bajao", "lagao", "laga", "badhao", "kam", "band", "chalu", "bhejo", "bhej", "batao",
        "dikhao", "dhundho", "yaad", "rakhna", "mera", "meri", "mere", "aur", "nahi", "haan", "baje", "subah",
        "shaam", "raat", "abhi", "zara", "jara", "wala", "wali", "pe", "par", "se", "tum", "aap",
    )

    fun resolve(mode: LanguageMode, userText: String): LanguageMode {
        if (mode != LanguageMode.AUTO) return mode
        if (TextNormalizer.containsDevanagari(userText)) return LanguageMode.HINDI
        val words = TextNormalizer.normalize(userText).split(' ')
        val hits = words.count { it in hinglishMarkers }
        return if (hits >= 1 && words.size <= 4 || hits >= 2) LanguageMode.HINGLISH else LanguageMode.ENGLISH
    }
}

/** Short spoken replies for the offline command path, in English, Hindi and Hinglish. */
object Phrases {
    private fun pick(lang: LanguageMode, en: String, hi: String, hinglish: String) = when (lang) {
        LanguageMode.HINDI -> hi
        LanguageMode.HINGLISH -> hinglish
        else -> en
    }

    fun listening(l: LanguageMode) = pick(l, "Yes, I'm listening.", "जी, मैं सुन रहा हूँ।", "Haan, main sun raha hoon.")
    fun opening(l: LanguageMode, app: String) = pick(l, "Opening $app.", "$app खोल रहा हूँ।", "$app khol raha hoon.")
    fun switching(l: LanguageMode, app: String) = pick(l, "Switching to $app.", "$app पर स्विच कर रहा हूँ।", "$app pe switch kar raha hoon.")
    fun searchingYoutube(l: LanguageMode, q: String) =
        pick(l, "Searching YouTube for $q.", "YouTube पर $q खोज रहा हूँ।", "YouTube pe $q search kar raha hoon.")
    fun searchingWeb(l: LanguageMode, q: String) =
        pick(l, "Searching for $q.", "$q खोज रहा हूँ।", "$q search kar raha hoon.")
    fun playing(l: LanguageMode, q: String) = pick(l, "Playing $q.", "$q चला रहा हूँ।", "$q chala raha hoon.")
    fun torch(l: LanguageMode, on: Boolean) = if (on) pick(l, "Flashlight is on.", "टॉर्च चालू है।", "Torch on kar di.")
    else pick(l, "Flashlight is off.", "टॉर्च बंद है।", "Torch band kar di.")
    fun volume(l: LanguageMode, percent: Int) =
        pick(l, "Media volume is at $percent percent.", "वॉल्यूम $percent प्रतिशत है।", "Volume ab $percent percent hai.")
    fun muted(l: LanguageMode) = pick(l, "Media is muted.", "आवाज़ बंद कर दी।", "Mute kar diya.")
    fun alarm(l: LanguageMode, time: String) = pick(l, "Alarm set for $time.", "$time का अलार्म लगा दिया।", "$time ka alarm laga diya.")
    fun timer(l: LanguageMode, duration: String) =
        pick(l, "Timer set for $duration.", "$duration का टाइमर लगा दिया।", "$duration ka timer laga diya.")
    fun battery(l: LanguageMode, pct: Int, charging: Boolean) = when (l) {
        LanguageMode.HINDI -> "बैटरी $pct प्रतिशत है" + if (charging) ", और चार्ज हो रही है।" else "।"
        LanguageMode.HINGLISH -> "Battery $pct percent hai" + if (charging) ", aur charge ho rahi hai." else "."
        else -> "Battery is at $pct percent" + if (charging) " and charging." else "."
    }
    fun time(l: LanguageMode, time: String, date: String) =
        pick(l, "It's $time, $date.", "अभी $time बजे हैं, $date।", "Abhi $time baje hain, $date.")
    fun cancelled(l: LanguageMode) = pick(l, "Okay, cancelled.", "ठीक है, रद्द कर दिया।", "Theek hai, cancel kar diya.")
    fun stopped(l: LanguageMode) = pick(l, "Stopped.", "रोक दिया।", "Ruk gaya.")
    fun done(l: LanguageMode) = pick(l, "Done.", "हो गया।", "Ho gaya.")
    fun didntCatch(l: LanguageMode) =
        pick(l, "Sorry, I didn't catch that.", "माफ़ कीजिए, मैं समझ नहीं पाया।", "Sorry, samajh nahi aaya.")
    fun needsAi(l: LanguageMode) = pick(
        l,
        "I can do phone commands offline, but for that I need my Gemini brain. Add an API key in AI Brain settings.",
        "फ़ोन कमांड मैं ऑफ़लाइन कर सकता हूँ, पर इसके लिए Gemini API key चाहिए। AI Brain सेटिंग्स में key जोड़ें।",
        "Phone commands offline chal jaate hain, par iske liye Gemini API key chahiye. AI Brain settings mein key daalo.",
    )
    fun aiUnavailable(l: LanguageMode, reason: String) = pick(
        l,
        "I couldn't reach Gemini: $reason. Simple phone commands still work offline.",
        "Gemini से संपर्क नहीं हो पाया: $reason। आसान फ़ोन कमांड अब भी काम करेंगे।",
        "Gemini se connect nahi ho paya: $reason. Simple phone commands abhi bhi chalenge.",
    )
    fun confirmWhatsApp(l: LanguageMode, contact: String, message: String) = pick(
        l,
        "Should I send \"$message\" to $contact on WhatsApp? Say yes or no.",
        "क्या मैं $contact को WhatsApp पर \"$message\" भेज दूँ? हाँ या नहीं बोलिए।",
        "Kya main $contact ko WhatsApp pe \"$message\" bhej doon? Haan ya nahi bolo.",
    )
    fun confirmTap(l: LanguageMode, target: String) = pick(
        l,
        "\"$target\" looks like it could buy, send or delete something. Should I tap it?",
        "\"$target\" से कुछ खरीदा, भेजा या मिटाया जा सकता है। क्या मैं इसे दबाऊँ?",
        "\"$target\" se kuch buy, send ya delete ho sakta hai. Kya main ise tap karoon?",
    )
    fun confirmType(l: LanguageMode) = pick(
        l,
        "That text looks like a code or password. Should I type it anyway?",
        "यह किसी कोड या पासवर्ड जैसा लग रहा है। फिर भी टाइप करूँ?",
        "Ye code ya password jaisa lag raha hai. Phir bhi type karoon?",
    )
    fun confirmGeneric(l: LanguageMode) = pick(l, "Should I go ahead?", "क्या मैं आगे बढ़ूँ?", "Kya main aage badhoon?")
    fun stillWaiting(l: LanguageMode, prompt: String) = pick(
        l, "Please say yes or no. $prompt", "कृपया हाँ या नहीं बोलिए। $prompt", "Please haan ya nahi bolo. $prompt",
    )
}
