package com.jarvis.ai.permissions

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.jarvis.ai.accessibility.JarvisAccessibilityService
import com.jarvis.ai.notifications.JarvisNotificationListener
import com.jarvis.ai.screen.ScreenCaptureManager
import com.jarvis.core.model.Capability

/** One row on the Permissions dashboard. */
data class PermissionStatus(
    val id: String,
    val title: String,
    val why: String,
    val granted: Boolean,
    val essential: Boolean,
    /** Runtime permissions to request, or null when a settings screen must be opened. */
    val runtime: List<String>? = null,
    val settingsIntent: Intent? = null,
    val capability: Capability? = null,
)

class PermissionCenter(private val context: Context) {

    fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun statuses(): List<PermissionStatus> = buildList {
        add(PermissionStatus("mic", "Microphone", "Hear your voice commands and the \"Hey Jarvis\" wake word.",
            granted(Manifest.permission.RECORD_AUDIO), essential = true, runtime = listOf(Manifest.permission.RECORD_AUDIO),
            capability = Capability.MICROPHONE))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(PermissionStatus("notify", "Notifications", "Show the visible notification while JARVIS listens in the background.",
                granted(Manifest.permission.POST_NOTIFICATIONS), essential = true, runtime = listOf(Manifest.permission.POST_NOTIFICATIONS)))
        }
        add(PermissionStatus("contacts", "Contacts (read only)", "Find people by name to draft WhatsApp messages, texts and calls.",
            granted(Manifest.permission.READ_CONTACTS), essential = false, runtime = listOf(Manifest.permission.READ_CONTACTS),
            capability = Capability.CONTACTS))
        add(PermissionStatus("a11y", "Accessibility service",
            "Go home/back, open the notification panel, tap buttons you name, scroll, type, read the screen, instant screenshots, and open apps from the background.",
            JarvisAccessibilityService.isConnected, essential = false,
            settingsIntent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), capability = Capability.ACCESSIBILITY))
        add(PermissionStatus("listener", "Notification access",
            "Control and name the music that is playing, and read notifications when you ask (off by default in Privacy Center).",
            JarvisNotificationListener.isEnabled(context), essential = false,
            settingsIntent = notificationListenerIntent(), capability = Capability.NOTIFICATION_ACCESS))
        add(PermissionStatus("projection", "Screen capture",
            "Used only when you ask about your screen and Accessibility screenshots are unavailable. Android asks you every session.",
            ScreenCaptureManager.active.value || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && JarvisAccessibilityService.isConnected),
            essential = false, capability = Capability.SCREEN_CAPTURE))
        add(PermissionStatus("overlay", "Display over other apps (optional)",
            "Another way to let JARVIS open apps while it is in the background, if you prefer not to enable Accessibility.",
            Settings.canDrawOverlays(context), essential = false,
            settingsIntent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))))
        add(PermissionStatus("battery", "Battery optimisation (optional)",
            "If the wake word stops after a while, exclude JARVIS from battery optimisation. This uses more battery.",
            isIgnoringBatteryOptimizations(), essential = false,
            settingsIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)))
        add(PermissionStatus("speech", "Speech recognition service",
            "Android's speech recogniser (usually the Google app). JARVIS cannot hear you without one.",
            SpeechRecognizer.isRecognitionAvailable(context), essential = true,
            settingsIntent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)))
    }

    fun forCapability(cap: Capability): PermissionStatus? = statuses().firstOrNull { it.capability == cap }

    private fun isIgnoringBatteryOptimizations(): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    private fun notificationListenerIntent(): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                ComponentName(context, JarvisNotificationListener::class.java).flattenToString(),
            )
        } else Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

    fun appDetailsIntent(): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
}
