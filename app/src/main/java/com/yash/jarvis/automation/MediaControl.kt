package com.yash.jarvis.automation

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.KeyEvent
import com.yash.jarvis.router.ActionResult
import com.yash.jarvis.router.MediaAction

/** Lets JARVIS see which app is playing media (only when the user grants notification access). */
class JarvisNotificationListener : NotificationListenerService()

class MediaControl(private val context: Context) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    fun hasNotificationAccess(): Boolean {
        val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
        return flat.contains(context.packageName)
    }

    private fun activeController(): MediaController? {
        if (!hasNotificationAccess()) return null
        return runCatching {
            val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val sessions = msm.getActiveSessions(ComponentName(context, JarvisNotificationListener::class.java))
            sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: sessions.firstOrNull()
        }.getOrNull()
    }

    fun control(action: MediaAction): ActionResult {
        val controller = activeController()
        if (controller != null) {
            val t = controller.transportControls
            val appName = runCatching {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(controller.packageName, 0)).toString()
            }.getOrDefault(controller.packageName)
            when (action) {
                MediaAction.PLAY -> t.play()
                MediaAction.PAUSE -> t.pause()
                MediaAction.NEXT -> t.skipToNext()
                MediaAction.PREVIOUS -> t.skipToPrevious()
                MediaAction.TOGGLE ->
                    if (controller.playbackState?.state == PlaybackState.STATE_PLAYING) t.pause() else t.play()
            }
            val title = controller.metadata?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE)
            return ActionResult(true, verb(action) + " in $appName" + (title?.let { " — $it" } ?: "") + ".")
        }
        // Fallback: system media key, works with most players without any special access.
        val code = when (action) {
            MediaAction.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
            MediaAction.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
            MediaAction.TOGGLE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            MediaAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            MediaAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        }
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
        return ActionResult(true, verb(action) + ".")
    }

    private fun verb(a: MediaAction) = when (a) {
        MediaAction.PLAY -> "Playing"
        MediaAction.PAUSE -> "Paused"
        MediaAction.TOGGLE -> "Toggled playback"
        MediaAction.NEXT -> "Skipping to the next track"
        MediaAction.PREVIOUS -> "Going to the previous track"
    }
}
