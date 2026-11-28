package com.jarvis.ai.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.jarvis.ai.JarvisApp
import com.jarvis.ai.MainActivity
import com.jarvis.ai.R
import com.jarvis.ai.screen.ScreenCaptureService

object JarvisNotifications {
    const val CHANNEL = "jarvis_assistant"
    const val ID_LISTEN = 41
    const val ID_SCREEN = 42

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.channel_assistant), NotificationManager.IMPORTANCE_LOW).apply {
                description = context.getString(R.string.channel_assistant_desc)
                setShowBadge(false)
            },
        )
    }

    private fun openApp(context: Context) = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun serviceAction(context: Context, action: String, req: Int) = PendingIntent.getService(
        context, req, Intent(context, JarvisListeningService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun listening(context: Context, status: String): Notification =
        NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("JARVIS is on standby")
            .setContentText(status)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(context))
            .addAction(0, "Talk now", serviceAction(context, JarvisListeningService.ACTION_LISTEN_NOW, 1))
            .addAction(0, "Stop listening", serviceAction(context, JarvisListeningService.ACTION_STOP, 2))
            .build()

    fun screenCapture(context: Context): Notification =
        NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("JARVIS can see your screen")
            .setContentText("Screen capture is on because you asked. Tap Stop to end it.")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(context))
            .addAction(0, "Stop", PendingIntent.getService(
                context, 3, Intent(context, ScreenCaptureService::class.java).setAction(ScreenCaptureService.ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ))
            .build()
}

/**
 * Foreground service (type microphone) that keeps JARVIS able to hear "Hey Jarvis" while the
 * user is in other apps. It only runs when the user turns background listening on, and its
 * notification stays visible the whole time, alongside Android's own microphone indicator.
 */
class JarvisListeningService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val engine = (application as JarvisApp).container.engine
        when (intent?.action) {
            ACTION_STOP -> {
                engine.setBackgroundListening(false, fromService = true)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_LISTEN_NOW -> {
                if (!startInForeground()) return START_NOT_STICKY
                engine.startListening(fromWake = false)
                return START_STICKY
            }
            else -> {
                if (!startInForeground()) return START_NOT_STICKY
                engine.onServiceRunning(true)
                return START_STICKY
            }
        }
    }

    private fun startInForeground(): Boolean {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            stopSelf(); return false
        }
        return try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
            ServiceCompat.startForeground(this, JarvisNotifications.ID_LISTEN,
                JarvisNotifications.listening(this, "Say \"Hey Jarvis\" any time. Tap Stop to turn this off."), type)
            true
        } catch (e: Exception) {
            // Android 12+ refuses to start a microphone service while the app is in the background.
            (application as JarvisApp).container.engine.reportBackgroundRestriction(e.message)
            stopSelf(); false
        }
    }

    override fun onDestroy() {
        (application as JarvisApp).container.engine.onServiceRunning(false)
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.jarvis.ai.START_LISTENING_SERVICE"
        const val ACTION_STOP = "com.jarvis.ai.STOP_LISTENING_SERVICE"
        const val ACTION_LISTEN_NOW = "com.jarvis.ai.LISTEN_NOW"

        fun start(context: Context) = ContextCompat.startForegroundService(
            context, Intent(context, JarvisListeningService::class.java).setAction(ACTION_START),
        )

        fun stop(context: Context) { context.stopService(Intent(context, JarvisListeningService::class.java)) }
    }
}
