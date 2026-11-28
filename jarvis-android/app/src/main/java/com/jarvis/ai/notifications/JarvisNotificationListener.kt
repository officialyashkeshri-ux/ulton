package com.jarvis.ai.notifications

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import com.jarvis.core.safety.SensitiveDataFilter

/**
 * Gives JARVIS access to the active media sessions (to control and name what is playing)
 * and, only when the user enables it in the Privacy Center, to read recent notifications.
 */
class JarvisNotificationListener : NotificationListenerService() {

    companion object {
        @Volatile var instance: JarvisNotificationListener? = null
            private set

        fun isEnabled(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        fun component(context: Context) = ComponentName(context, JarvisNotificationListener::class.java)

        /** Active media controllers, most relevant (playing) first. Empty without notification access. */
        fun mediaControllers(context: Context): List<MediaController> = runCatching {
            val msm = context.getSystemService(MediaSessionManager::class.java)
            msm.getActiveSessions(component(context))
                .sortedByDescending { it.playbackState?.state == PlaybackState.STATE_PLAYING }
        }.getOrDefault(emptyList())

        fun describe(controller: MediaController, context: Context): String? {
            val md = controller.metadata ?: return null
            val title = md.getString(MediaMetadata.METADATA_KEY_TITLE) ?: return null
            val artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            val app = runCatching {
                context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(controller.packageName, 0)).toString()
            }.getOrDefault(controller.packageName)
            return buildString {
                append(title)
                if (!artist.isNullOrBlank()) append(" by ").append(artist)
                append(" on ").append(app)
            }
        }
    }

    data class NotificationSummary(val app: String, val title: String, val text: String, val postedAt: Long)

    override fun onListenerConnected() { instance = this }
    override fun onListenerDisconnected() { if (instance === this) instance = null }
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }

    /** Recent, non-ongoing notifications with one-time codes and card numbers hidden. */
    fun recent(limit: Int = 8): List<NotificationSummary> = runCatching {
        activeNotifications.orEmpty()
            .filter { !it.isOngoing && it.packageName != packageName }
            .sortedByDescending { it.postTime }
            .mapNotNull { sbn ->
                val extras = sbn.notification.extras
                val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
                if (title.isBlank() && text.isBlank()) return@mapNotNull null
                val app = runCatching {
                    packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
                }.getOrDefault(sbn.packageName)
                NotificationSummary(app, SensitiveDataFilter.redactCodes(title), SensitiveDataFilter.redactCodes(text).take(200), sbn.postTime)
            }
            .take(limit)
    }.getOrDefault(emptyList())
}
