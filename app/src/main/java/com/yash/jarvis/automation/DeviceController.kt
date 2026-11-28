package com.yash.jarvis.automation

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.Settings
import com.yash.jarvis.router.ActionResult
import com.yash.jarvis.router.SettingsPanel
import com.yash.jarvis.router.VolumeAction
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DeviceController(private val context: Context) {

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    @Volatile var torchOn: Boolean = false
        private set

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == flashCameraId) torchOn = enabled
        }
    }

    private val flashCameraId: String? by lazy {
        runCatching {
            cameraManager.cameraIdList.firstOrNull { id ->
                val c = cameraManager.getCameraCharacteristics(id)
                c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
    }

    init {
        runCatching { cameraManager.registerTorchCallback(torchCallback, Handler(Looper.getMainLooper())) }
    }

    // ---------- Flashlight ----------
    suspend fun setFlashlight(on: Boolean): ActionResult {
        val id = flashCameraId ?: return ActionResult(false, "This phone doesn't have a flashlight I can control.")
        return try {
            cameraManager.setTorchMode(id, on)
            // Verify: wait briefly for the torch callback to confirm the new state.
            var waited = 0
            while (torchOn != on && waited < 600) { kotlinx.coroutines.delay(50); waited += 50 }
            if (torchOn == on) ActionResult(true, if (on) "Flashlight is on." else "Flashlight is off.", mapOf("torch" to on))
            else ActionResult(true, if (on) "Flashlight turned on." else "Flashlight turned off.", mapOf("torch" to on, "verified" to false))
        } catch (e: Exception) {
            ActionResult(false, "I couldn't switch the flashlight — the camera may be in use by another app.")
        }
    }

    // ---------- Volume ----------
    fun volume(action: VolumeAction, percent: Int?): ActionResult {
        val stream = AudioManager.STREAM_MUSIC
        val max = audio.getStreamMaxVolume(stream)
        return try {
            when (action) {
                VolumeAction.UP -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                VolumeAction.DOWN -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                VolumeAction.MUTE -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                VolumeAction.UNMUTE -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                VolumeAction.MAX -> audio.setStreamVolume(stream, max, AudioManager.FLAG_SHOW_UI)
                VolumeAction.SET -> {
                    val target = ((percent ?: 50).coerceIn(0, 100) * max + 50) / 100
                    audio.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI)
                }
            }
            val now = audio.getStreamVolume(stream)
            val pct = if (max == 0) 0 else now * 100 / max
            val msg = when (action) {
                VolumeAction.MUTE -> "Media muted."
                VolumeAction.UNMUTE -> "Media unmuted. Volume is $pct percent."
                else -> "Media volume is now $pct percent."
            }
            ActionResult(true, msg, mapOf("volume_percent" to pct))
        } catch (e: SecurityException) {
            ActionResult(false, "Android didn't allow changing the volume — Do Not Disturb may be on.")
        }
    }

    // ---------- Battery ----------
    fun battery(): ActionResult {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val msg = "Battery is at $level percent" + if (charging) " and charging." else "."
        return ActionResult(true, msg, mapOf("battery_percent" to level, "charging" to charging))
    }

    // ---------- Alarms & timers (through the phone's Clock app) ----------
    fun setAlarm(hour: Int, minute: Int, label: String?): ActionResult {
        if (hour !in 0..23 || minute !in 0..59) return ActionResult(false, "That time doesn't look valid.")
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (!label.isNullOrBlank()) intent.putExtra(AlarmClock.EXTRA_MESSAGE, label)
        return try {
            context.startActivity(intent)
            ActionResult(true, "Alarm set for ${formatTime(hour, minute)}.", mapOf("hour" to hour, "minute" to minute))
        } catch (e: ActivityNotFoundException) {
            ActionResult(false, "No clock app on this phone accepts alarms.")
        }
    }

    fun setTimer(seconds: Int, label: String?): ActionResult {
        if (seconds <= 0 || seconds > 24 * 3600) return ActionResult(false, "Timers must be between 1 second and 24 hours.")
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (!label.isNullOrBlank()) intent.putExtra(AlarmClock.EXTRA_MESSAGE, label)
        return try {
            context.startActivity(intent)
            ActionResult(true, "Timer set for ${formatDuration(seconds)}.", mapOf("seconds" to seconds))
        } catch (e: ActivityNotFoundException) {
            ActionResult(false, "No clock app on this phone accepts timers.")
        }
    }

    fun time(): ActionResult {
        val now = SimpleDateFormat("h:mm a, EEEE d MMMM", Locale.ENGLISH).format(Date())
        return ActionResult(true, "It's $now.", mapOf("time" to now))
    }

    // ---------- Settings screens ----------
    fun openSettings(panel: SettingsPanel): ActionResult {
        val action = when (panel) {
            SettingsPanel.WIFI -> Settings.ACTION_WIFI_SETTINGS
            SettingsPanel.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
            SettingsPanel.MAIN -> Settings.ACTION_SETTINGS
            SettingsPanel.DISPLAY -> Settings.ACTION_DISPLAY_SETTINGS
            SettingsPanel.SOUND -> Settings.ACTION_SOUND_SETTINGS
            SettingsPanel.BATTERY -> Intent.ACTION_POWER_USAGE_SUMMARY
            SettingsPanel.APPS -> Settings.ACTION_APPLICATION_SETTINGS
            SettingsPanel.LOCATION -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            SettingsPanel.ACCESSIBILITY -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            SettingsPanel.INTERNET ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_INTERNET_CONNECTIVITY
                else Settings.ACTION_WIRELESS_SETTINGS
        }
        return try {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ActionResult(true, "Opening ${panel.name.lowercase().replace('_', ' ')} settings.")
        } catch (e: ActivityNotFoundException) {
            try {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                ActionResult(true, "That settings page isn't available here, so I opened main Settings.")
            } catch (e2: Exception) {
                ActionResult(false, "I couldn't open Settings.")
            }
        }
    }

    companion object {
        fun formatTime(h: Int, m: Int): String {
            val ampm = if (h < 12) "AM" else "PM"
            val h12 = when { h == 0 -> 12; h > 12 -> h - 12; else -> h }
            return "%d:%02d %s".format(h12, m, ampm)
        }

        fun formatDuration(sec: Int): String {
            val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
            val parts = mutableListOf<String>()
            if (h > 0) parts += "$h hour" + if (h > 1) "s" else ""
            if (m > 0) parts += "$m minute" + if (m > 1) "s" else ""
            if (s > 0) parts += "$s second" + if (s > 1) "s" else ""
            return parts.joinToString(" ")
        }
    }
}
