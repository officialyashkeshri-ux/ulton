package com.yash.jarvis

import com.yash.jarvis.router.Command
import com.yash.jarvis.router.LocalIntentParser
import com.yash.jarvis.router.LocalIntentParser.Context
import com.yash.jarvis.router.MediaAction
import com.yash.jarvis.router.NavAction
import com.yash.jarvis.router.SettingsPanel
import com.yash.jarvis.router.VolumeAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalIntentParserTest {
    private fun p(s: String, ctx: Context = Context()) = LocalIntentParser.parse(s, ctx)

    // ---------- English ----------
    @Test fun openYoutube() = assertEquals(Command.OpenApp("youtube"), p("Hey Jarvis, open YouTube"))
    @Test fun openChromeInstead() = assertEquals(Command.OpenApp("chrome"), p("Actually, open Chrome instead"))
    @Test fun followUpYoutubeSearch() = assertEquals(
        Command.YouTubeSearch("minecraft survival videos"),
        p("Find Minecraft survival videos", Context(lastApp = "youtube"))
    )
    @Test fun youtubeSearchInline() = assertEquals(Command.YouTubeSearch("lofi music"), p("search lofi music on youtube"))
    @Test fun torchOn() = assertEquals(Command.Flashlight(true), p("turn on the flashlight"))
    @Test fun torchOff() = assertEquals(Command.Flashlight(false), p("turn off torch"))
    @Test fun volumeUp() = assertEquals(Command.Volume(VolumeAction.UP), p("volume up"))
    @Test fun volumeSet() = assertEquals(Command.Volume(VolumeAction.SET, 40), p("set volume to 40 percent"))
    @Test fun mute() = assertEquals(Command.Volume(VolumeAction.MUTE), p("mute"))
    @Test fun nextSong() = assertEquals(Command.Media(MediaAction.NEXT), p("next song"))
    @Test fun pauseMusic() = assertEquals(Command.Media(MediaAction.PAUSE), p("pause the music"))
    @Test fun alarmPm() = assertEquals(Command.SetAlarm(19, 30, null), p("set an alarm for 7:30 pm"))
    @Test fun alarmAm() = assertEquals(Command.SetAlarm(6, 0, null), p("wake me up at 6 am alarm"))
    @Test fun timerMinutes() = assertEquals(Command.SetTimer(300, null), p("set a timer for 5 minutes"))
    @Test fun timerMixed() = assertEquals(Command.SetTimer(90, null), p("timer 1 minute 30 seconds"))
    @Test fun battery() = assertEquals(Command.Battery, p("what's my battery percentage"))
    @Test fun wifiSettings() = assertEquals(Command.OpenSettings(SettingsPanel.WIFI), p("open wifi settings"))
    @Test fun bluetooth() = assertEquals(Command.OpenSettings(SettingsPanel.BLUETOOTH), p("open bluetooth settings"))
    @Test fun settingsMain() = assertEquals(Command.OpenSettings(SettingsPanel.MAIN), p("open settings"))
    @Test fun home() = assertEquals(Command.Navigate(NavAction.HOME), p("go home"))
    @Test fun notifications() = assertEquals(Command.Navigate(NavAction.NOTIFICATIONS), p("open notification panel"))
    @Test fun screen() = assertEquals(Command.DescribeScreen("what is on my screen"), p("What is on my screen?"))
    @Test fun explainPage() = assertEquals(Command.DescribeScreen("explain this page"), p("Explain this page"))
    @Test fun tap() = assertEquals(Command.ClickText("subscribe"), p("tap on subscribe button"))
    @Test fun whatsappEn() = assertEquals(Command.WhatsAppMessage("rahul", "i will be late"), p("send whatsapp message to Rahul saying I will be late"))
    @Test fun remember() = assertEquals(Command.Remember("i like lofi music"), p("remember that I like lofi music"))
    @Test fun stop() = assertEquals(Command.Stop, p("stop"))
    @Test fun chatGoesToAi() = assertNull(p("who won the cricket world cup in 2011"))
    @Test fun jokeGoesToAi() = assertNull(p("tell me a joke"))

    // ---------- Hinglish ----------
    @Test fun hinglishOpen() = assertEquals(Command.OpenApp("whatsapp"), p("whatsapp kholo"))
    @Test fun hinglishTorch() = assertEquals(Command.Flashlight(true), p("torch jalao"))
    @Test fun hinglishTorchOff() = assertEquals(Command.Flashlight(false), p("torch band karo"))
    @Test fun hinglishVolume() = assertEquals(Command.Volume(VolumeAction.UP), p("awaaz badhao"))
    @Test fun hinglishVolumeDown() = assertEquals(Command.Volume(VolumeAction.DOWN), p("volume kam karo"))
    @Test fun hinglishAlarm() = assertEquals(Command.SetAlarm(6, 0, null), p("subah 6 baje ka alarm laga do"))
    @Test fun hinglishAlarmNight() = assertEquals(Command.SetAlarm(22, 15, null), p("raat 10:15 ka alarm lagao"))
    @Test fun hinglishTimer() = assertEquals(Command.SetTimer(600, null), p("10 minute ka timer lagao"))
    @Test fun hinglishYoutube() = assertEquals(Command.YouTubeSearch("minecraft survival"), p("youtube pe minecraft survival search karo"))
    @Test fun hinglishNextSong() = assertEquals(Command.Media(MediaAction.NEXT), p("agla gaana chalao"))
    @Test fun hinglishHome() = assertEquals(Command.Navigate(NavAction.HOME), p("home pe jao"))
    @Test fun hinglishScreen() = assertEquals(Command.DescribeScreen("screen pe kya hai"), p("screen pe kya hai"))
    @Test fun hinglishWhatsapp() = assertEquals(Command.WhatsAppMessage("mummy", "main 10 minute mein aa raha hoon"), p("mummy ko whatsapp pe message bhejo ki main 10 minute mein aa raha hoon"))
    @Test fun hinglishStop() = assertEquals(Command.Stop, p("ruko"))

    // ---------- Hindi (Devanagari) ----------
    @Test fun hindiOpen() = assertEquals(Command.OpenApp("यूट्यूब"), p("यूट्यूब खोलो"))
    @Test fun hindiTorch() = assertEquals(Command.Flashlight(true), p("टॉर्च जलाओ"))
    @Test fun hindiTorchOff() = assertEquals(Command.Flashlight(false), p("टॉर्च बंद करो"))
    @Test fun hindiVolume() = assertEquals(Command.Volume(VolumeAction.UP), p("आवाज़ बढ़ाओ"))
    @Test fun hindiAlarm() = assertEquals(Command.SetAlarm(6, 30, null), p("सुबह 6:30 बजे का अलार्म लगाओ"))
    @Test fun hindiDigits() = assertEquals(Command.SetTimer(300, null), p("५ मिनट का टाइमर लगाओ"))
    @Test fun hindiBattery() = assertEquals(Command.Battery, p("बैटरी कितनी है"))
    @Test fun hindiStop() = assertEquals(Command.Stop, p("रुको"))
}
