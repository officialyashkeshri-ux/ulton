package com.jarvis.core.intent

import com.jarvis.core.safety.TextNormalizer

data class AppEntry(val label: String, val packageName: String)

/** Matches a spoken app name ("यूट्यूब", "whats app", "yt") to an installed app. */
object AppMatcher {
    /** Spoken forms -> canonical English name. */
    private val aliases: Map<String, String> = mapOf(
        "yt" to "youtube", "you tube" to "youtube", "यूट्यूब" to "youtube", "यू ट्यूब" to "youtube", "youtub" to "youtube",
        "whats app" to "whatsapp", "watsapp" to "whatsapp", "whatsup" to "whatsapp", "व्हाट्सएप" to "whatsapp",
        "व्हाट्सऐप" to "whatsapp", "वॉट्सऐप" to "whatsapp", "वाट्सएप" to "whatsapp",
        "google chrome" to "chrome", "क्रोम" to "chrome", "browser" to "chrome", "ब्राउज़र" to "chrome",
        "setting" to "settings", "सेटिंग" to "settings", "सेटिंग्स" to "settings", "सेटिंग्ज़" to "settings",
        "insta" to "instagram", "इंस्टाग्राम" to "instagram", "fb" to "facebook", "फेसबुक" to "facebook",
        "कैमरा" to "camera", "camra" to "camera", "gallery" to "gallery", "गैलरी" to "gallery", "photos" to "photos",
        "फोटोज" to "photos", "play store" to "play store", "प्ले स्टोर" to "play store", "maps" to "maps",
        "google maps" to "maps", "मैप्स" to "maps", "gmail" to "gmail", "जीमेल" to "gmail", "mail" to "gmail",
        "calculator" to "calculator", "कैलकुलेटर" to "calculator", "clock" to "clock", "घड़ी" to "clock",
        "calendar" to "calendar", "कैलेंडर" to "calendar", "phone" to "phone", "dialer" to "phone", "फोन" to "phone",
        "messages" to "messages", "sms" to "messages", "मैसेज" to "messages", "contacts" to "contacts",
        "spotify" to "spotify", "स्पॉटिफाई" to "spotify", "telegram" to "telegram", "टेलीग्राम" to "telegram",
        "youtube music" to "youtube music", "yt music" to "youtube music", "files" to "files", "फाइल्स" to "files",
        "netflix" to "netflix", "नेटफ्लिक्स" to "netflix", "amazon" to "amazon", "अमेज़न" to "amazon",
        "paytm" to "paytm", "पेटीएम" to "paytm", "phonepe" to "phonepe", "phone pe" to "phonepe", "gpay" to "gpay",
        "google pay" to "gpay", "snapchat" to "snapchat", "twitter" to "x", "x" to "x", "jarvis" to "jarvis ai",
    )

    /** Well-known packages, preferred when installed. */
    val knownPackages: Map<String, List<String>> = mapOf(
        "youtube" to listOf("com.google.android.youtube"),
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "chrome" to listOf("com.android.chrome", "com.chrome.beta"),
        "settings" to listOf("com.android.settings"),
        "instagram" to listOf("com.instagram.android"),
        "facebook" to listOf("com.facebook.katana"),
        "play store" to listOf("com.android.vending"),
        "maps" to listOf("com.google.android.apps.maps"),
        "gmail" to listOf("com.google.android.gm"),
        "photos" to listOf("com.google.android.apps.photos"),
        "spotify" to listOf("com.spotify.music"),
        "telegram" to listOf("org.telegram.messenger"),
        "youtube music" to listOf("com.google.android.apps.youtube.music"),
        "gpay" to listOf("com.google.android.apps.nbu.paisa.user"),
        "x" to listOf("com.twitter.android"),
    )

    private val noise = TextNormalizer.wordRegex("the|app|application|my|please|ऐप|एप|एप्लीकेशन")

    fun canonical(spoken: String): String {
        val n = TextNormalizer.normalize(spoken).replace(noise, " ").replace(Regex("\\s+"), " ").trim()
        return aliases[n] ?: n
    }

    private fun squash(s: String) = TextNormalizer.normalize(s).replace(" ", "")

    fun match(spokenName: String, apps: List<AppEntry>): AppEntry? {
        if (apps.isEmpty()) return null
        val name = canonical(spokenName)
        if (name.isBlank()) return null
        knownPackages[name]?.forEach { pkg -> apps.firstOrNull { it.packageName == pkg }?.let { return it } }
        val q = squash(name)
        apps.firstOrNull { squash(it.label) == q }?.let { return it }
        apps.filter { squash(it.label).startsWith(q) }.minByOrNull { it.label.length }?.let { return it }
        apps.filter { q.length >= 4 && squash(it.label).contains(q) }.minByOrNull { it.label.length }?.let { return it }
        val best = apps.map { it to similarity(q, squash(it.label)) }.maxByOrNull { it.second }
        return best?.takeIf { it.second >= 0.75 }?.first
    }

    fun similarity(a: String, b: String): Double {
        if (a.isEmpty() && b.isEmpty()) return 1.0
        val d = levenshtein(a, b)
        return 1.0 - d.toDouble() / maxOf(a.length, b.length)
    }

    private fun levenshtein(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val tmp = dp[j]
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return dp[b.length]
    }
}
