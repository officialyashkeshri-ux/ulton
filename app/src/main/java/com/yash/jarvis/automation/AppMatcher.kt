package com.yash.jarvis.automation

/** Pure matching logic (unit-tested) for turning a spoken app name into an installed package. */
object AppMatcher {

    data class AppEntry(val label: String, val packageName: String)

    /** Spoken names (English/Hindi/Hinglish) → well-known packages. */
    val aliases: Map<String, List<String>> = mapOf(
        "youtube" to listOf("com.google.android.youtube"),
        "यूट्यूब" to listOf("com.google.android.youtube"),
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "whats app" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "व्हाट्सएप" to listOf("com.whatsapp"),
        "chrome" to listOf("com.android.chrome"),
        "क्रोम" to listOf("com.android.chrome"),
        "google" to listOf("com.google.android.googlequicksearchbox"),
        "play store" to listOf("com.android.vending"),
        "playstore" to listOf("com.android.vending"),
        "gmail" to listOf("com.google.android.gm"),
        "maps" to listOf("com.google.android.apps.maps"),
        "google maps" to listOf("com.google.android.apps.maps"),
        "instagram" to listOf("com.instagram.android"),
        "insta" to listOf("com.instagram.android"),
        "spotify" to listOf("com.spotify.music"),
        "telegram" to listOf("org.telegram.messenger"),
        "facebook" to listOf("com.facebook.katana"),
        "snapchat" to listOf("com.snapchat.android"),
        "photos" to listOf("com.google.android.apps.photos"),
        "gallery" to listOf("com.google.android.apps.photos", "com.miui.gallery", "com.sec.android.gallery3d", "com.oneplus.gallery"),
        "calculator" to listOf("com.google.android.calculator", "com.miui.calculator", "com.sec.android.app.popupcalculator"),
        "clock" to listOf("com.google.android.deskclock", "com.android.deskclock", "com.sec.android.app.clockpackage"),
        "calendar" to listOf("com.google.android.calendar"),
        "files" to listOf("com.google.android.apps.nbu.files"),
        "free fire" to listOf("com.dts.freefireth", "com.dts.freefiremax"),
        "minecraft" to listOf("com.mojang.minecraftpe"),
        "capcut" to listOf("com.lemon.lvoverseas"),
        "termux" to listOf("com.termux"),
        "paytm" to listOf("net.one97.paytm"),
        "phonepe" to listOf("com.phonepe.app"),
        "gpay" to listOf("com.google.android.apps.nbu.paisa.user"),
        "google pay" to listOf("com.google.android.apps.nbu.paisa.user"),
    )

    fun normalize(name: String) = name.lowercase()
        .replace(Regex("""\b(app|application|the|my)\b"""), " ")
        .replace(Regex("""\s+"""), " ").trim()

    fun match(spoken: String, installed: List<AppEntry>): AppEntry? {
        val q = normalize(spoken)
        if (q.isEmpty()) return null
        val byPackage = installed.associateBy { it.packageName }

        aliases[q]?.firstNotNullOfOrNull { byPackage[it] }?.let { return it }

        val labeled = installed.map { it to normalize(it.label) }
        labeled.firstOrNull { it.second == q }?.let { return it.first }
        labeled.firstOrNull { it.second.replace(" ", "") == q.replace(" ", "") }?.let { return it.first }
        labeled.filter { it.second.startsWith(q) }.minByOrNull { it.second.length }?.let { return it.first }
        labeled.filter { it.second.contains(q) && q.length >= 3 }.minByOrNull { it.second.length }?.let { return it.first }

        // Typos from speech recognition ("you tube", "insta gram", "watsapp")
        val compactQ = q.replace(" ", "")
        val best = labeled.map { it.first to levenshtein(compactQ, it.second.replace(" ", "")) }
            .minByOrNull { it.second }
        if (best != null) {
            val allowed = when {
                compactQ.length <= 4 -> 1
                compactQ.length <= 8 -> 2
                else -> 3
            }
            if (best.second <= allowed) return best.first
        }
        return null
    }

    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }
}
