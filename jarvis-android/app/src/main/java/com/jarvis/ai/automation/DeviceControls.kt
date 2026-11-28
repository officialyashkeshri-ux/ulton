package com.jarvis.ai.automation

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.ContactsContract
import android.telephony.TelephonyManager
import android.view.KeyEvent
import com.jarvis.ai.notifications.JarvisNotificationListener
import com.jarvis.core.intent.AppMatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/** Flashlight through CameraManager. No camera permission is needed for torch mode. */
class TorchController(context: Context) {
    private val cm = context.getSystemService(CameraManager::class.java)
    private val state = MutableStateFlow<Boolean?>(null)
    private val cameraId: String? = runCatching {
        cm.cameraIdList.firstOrNull { id ->
            val c = cm.getCameraCharacteristics(id)
            c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
    }.getOrNull()

    init {
        runCatching {
            cm.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(id: String, enabled: Boolean) { if (id == cameraId) state.value = enabled }
                override fun onTorchModeUnavailable(id: String) { if (id == cameraId) state.value = null }
            }, Handler(Looper.getMainLooper()))
        }
    }

    val hasFlash: Boolean get() = cameraId != null
    val isOn: Boolean get() = state.value == true

    sealed interface Outcome {
        data class Done(val on: Boolean, val verified: Boolean) : Outcome
        data class Failed(val reason: String) : Outcome
    }

    suspend fun set(on: Boolean): Outcome {
        val id = cameraId ?: return Outcome.Failed("This phone has no flashlight.")
        return try {
            cm.setTorchMode(id, on)
            // STEP 7: confirm through the system torch callback.
            val confirmed = withTimeoutOrNull(1000) { state.first { it == on } } != null
            Outcome.Done(on, confirmed)
        } catch (e: CameraAccessException) {
            Outcome.Failed("The flashlight is unavailable because another app is using the camera.")
        } catch (e: IllegalArgumentException) {
            Outcome.Failed("The flashlight could not be controlled.")
        }
    }
}

/** Media volume and playback. */
class MediaControls(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)

    fun volumePercent(): Int {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return (audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / max).roundToInt()
    }

    fun isMuted(): Boolean = audio.isStreamMute(AudioManager.STREAM_MUSIC)

    /** Applies the change and returns the volume read back from the system. */
    fun setVolume(action: String, level: Int?): Int {
        val stream = AudioManager.STREAM_MUSIC
        val max = audio.getStreamMaxVolume(stream)
        val flags = AudioManager.FLAG_SHOW_UI
        when (action) {
            "up" -> repeat(2) { audio.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, if (it == 1) flags else 0) }
            "down" -> repeat(2) { audio.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, if (it == 1) flags else 0) }
            "mute" -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, flags)
            "unmute" -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, flags)
            "max" -> audio.setStreamVolume(stream, max, flags)
            "set" -> audio.setStreamVolume(stream, ((level ?: 50).coerceIn(0, 100) / 100f * max).roundToInt(), flags)
            else -> throw IllegalArgumentException("Unknown volume action '$action'")
        }
        return volumePercent()
    }

    data class MediaOutcome(val handledBy: String, val playing: Boolean?)

    /** Uses the active media session when notification access is on, else media key events. */
    suspend fun control(action: String): MediaOutcome {
        val controller = JarvisNotificationListener.mediaControllers(context).firstOrNull()
        if (controller != null) {
            val t = controller.transportControls
            val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
            when (action) {
                "play" -> t.play()
                "pause" -> t.pause()
                "toggle" -> if (playing) t.pause() else t.play()
                "next" -> t.skipToNext()
                "previous" -> t.skipToPrevious()
                "stop" -> t.stop()
            }
            delay(600)
            val label = runCatching {
                context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(controller.packageName, 0)).toString()
            }.getOrDefault(controller.packageName)
            return MediaOutcome(label, controller.playbackState?.state == PlaybackState.STATE_PLAYING)
        }
        val code = when (action) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "toggle" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> throw IllegalArgumentException("Unknown media action '$action'")
        }
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
        delay(600)
        return MediaOutcome("the active media app", audio.isMusicActive)
    }
}

object Battery {
    data class Status(val percent: Int, val charging: Boolean)

    fun read(context: Context): Status {
        val bm = context.getSystemService(BatteryManager::class.java)
        var pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (pct !in 0..100 && sticky != null) {
            val level = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            pct = (level * 100f / scale).roundToInt()
        }
        val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return Status(pct.coerceIn(0, 100), charging)
    }
}

/** Contact lookup (read only) with fuzzy name matching. */
class ContactsLookup(private val context: Context) {
    data class Contact(val name: String, val number: String)

    fun search(name: String, limit: Int = 5): List<Contact> {
        val q = name.trim()
        if (q.isEmpty()) return emptyList()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        val all = mutableListOf<Contact>()
        context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, projection, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val n = c.getString(0) ?: continue
                val num = c.getString(1) ?: continue
                all += Contact(n, num)
            }
        }
        val wanted = q.lowercase()
        return all.distinctBy { it.name.lowercase() to it.number.filter(Char::isDigit).takeLast(10) }
            .map { it to score(wanted, it.name.lowercase()) }
            .filter { it.second >= 0.6 }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    private fun score(wanted: String, name: String): Double = when {
        name == wanted -> 1.0
        name.split(' ').any { it == wanted } -> 0.95
        name.startsWith(wanted) -> 0.9
        name.contains(wanted) -> 0.8
        else -> maxOf(AppMatcher.similarity(wanted, name), name.split(' ').maxOf { AppMatcher.similarity(wanted, it) })
    }
}

object PhoneNumbers {
    private val callingCodes = mapOf(
        "in" to "91", "us" to "1", "ca" to "1", "gb" to "44", "ae" to "971", "au" to "61", "sg" to "65", "np" to "977",
        "bd" to "880", "pk" to "92", "lk" to "94", "de" to "49", "fr" to "33", "sa" to "966", "my" to "60", "za" to "27",
    )

    fun looksLikeNumber(text: String): Boolean = text.count(Char::isDigit) >= 7 && text.all { it.isDigit() || it in "+-() " }

    /** International digits for wa.me links (WhatsApp needs the country code). */
    fun international(raw: String, context: Context): String {
        val trimmed = raw.trim()
        val digits = trimmed.filter(Char::isDigit)
        if (trimmed.startsWith("+")) return digits
        if (digits.startsWith("00")) return digits.drop(2)
        val iso = runCatching {
            val tm = context.getSystemService(TelephonyManager::class.java)
            (tm.simCountryIso.ifBlank { tm.networkCountryIso }).lowercase()
        }.getOrDefault("").ifBlank { context.resources.configuration.locales[0].country.lowercase() }
        val cc = callingCodes[iso] ?: return digits.trimStart('0')
        val national = digits.trimStart('0')
        return if (national.startsWith(cc) && national.length > 10) national else cc + national
    }
}
