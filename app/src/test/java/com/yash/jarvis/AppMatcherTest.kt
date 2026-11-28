package com.yash.jarvis

import com.yash.jarvis.automation.AppMatcher
import com.yash.jarvis.automation.AppMatcher.AppEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppMatcherTest {
    private val apps = listOf(
        AppEntry("YouTube", "com.google.android.youtube"),
        AppEntry("WhatsApp", "com.whatsapp"),
        AppEntry("Chrome", "com.android.chrome"),
        AppEntry("Instagram", "com.instagram.android"),
        AppEntry("Google Pay", "com.google.android.apps.nbu.paisa.user"),
        AppEntry("Spotify: Music and Podcasts", "com.spotify.music"),
        AppEntry("Calculator", "com.google.android.calculator"),
    )

    private fun m(s: String) = AppMatcher.match(s, apps)?.packageName

    @Test fun exact() = assertEquals("com.android.chrome", m("chrome"))
    @Test fun alias() = assertEquals("com.google.android.youtube", m("you tube"))
    @Test fun hindiAlias() = assertEquals("com.google.android.youtube", m("यूट्यूब"))
    @Test fun prefix() = assertEquals("com.spotify.music", m("spotify"))
    @Test fun typo() = assertEquals("com.whatsapp", m("watsapp"))
    @Test fun withAppWord() = assertEquals("com.instagram.android", m("the instagram app"))
    @Test fun gpay() = assertEquals("com.google.android.apps.nbu.paisa.user", m("gpay"))
    @Test fun unknown() = assertNull(m("netflix"))
    @Test fun lev() = assertEquals(2, AppMatcher.levenshtein("kitten", "sitten") + 1)
}
