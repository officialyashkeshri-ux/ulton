package com.jarvis.ai.screen

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.ServiceCompat
import com.jarvis.ai.service.JarvisNotifications
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Screen capture with Android's MediaProjection. The user approves every session in the
 * system dialog, Android shows its own capture indicator, and JARVIS shows a notification
 * with a Stop button for as long as the session lasts.
 */
object ScreenCaptureManager {
    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active.asStateFlow()

    @Volatile private var pendingConsent: CompletableDeferred<Boolean>? = null
    @Volatile private var projection: MediaProjection? = null
    @Volatile private var display: VirtualDisplay? = null
    @Volatile private var reader: ImageReader? = null
    private val lock = Any()
    private var latest: Image? = null

    /** Asks for consent if needed. Returns true when a capture session is running. */
    suspend fun ensureSession(context: Context, timeoutMs: Long = 45_000): Boolean {
        if (_active.value) return true
        val deferred = CompletableDeferred<Boolean>()
        pendingConsent = deferred
        context.startActivity(Intent(context, ProjectionPermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return withTimeoutOrNull(timeoutMs) { deferred.await() } ?: false
    }

    internal fun consentResult(granted: Boolean) {
        if (!granted) pendingConsent?.complete(false)
    }

    @SuppressLint("WrongConstant")
    internal fun start(context: Context, resultCode: Int, data: Intent) {
        val mpm = context.getSystemService(MediaProjectionManager::class.java)
        val mp = runCatching { mpm.getMediaProjection(resultCode, data) }.getOrNull()
        if (mp == null) { pendingConsent?.complete(false); return }
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() = release(context)
        }, Handler(Looper.getMainLooper()))

        val metrics = realMetrics(context)
        val scale = minOf(1f, 1280f / maxOf(metrics.widthPixels, metrics.heightPixels))
        val w = (metrics.widthPixels * scale).toInt().coerceAtLeast(1)
        val h = (metrics.heightPixels * scale).toInt().coerceAtLeast(1)
        val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3)
        r.setOnImageAvailableListener({ ir ->
            val img = runCatching { ir.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            synchronized(lock) { latest?.close(); latest = img }
        }, Handler(Looper.getMainLooper()))
        display = mp.createVirtualDisplay("jarvis-screen", w, h, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, null)
        reader = r
        projection = mp
        _active.value = true
        pendingConsent?.complete(true)
    }

    /** The most recent frame, or null if no frame has arrived yet. */
    fun capture(): Bitmap? = synchronized(lock) {
        val img = latest ?: return null
        val plane = img.planes[0]
        val rowPadding = plane.rowStride - plane.pixelStride * img.width
        val padded = Bitmap.createBitmap(img.width + rowPadding / plane.pixelStride, img.height, Bitmap.Config.ARGB_8888)
        plane.buffer.rewind()
        padded.copyPixelsFromBuffer(plane.buffer)
        Bitmap.createBitmap(padded, 0, 0, img.width, img.height).also { if (it !== padded) padded.recycle() }
    }

    fun release(context: Context) {
        synchronized(lock) { latest?.close(); latest = null }
        runCatching { display?.release() }
        runCatching { reader?.close() }
        val mp = projection
        projection = null; display = null; reader = null
        runCatching { mp?.stop() }
        _active.value = false
        context.stopService(Intent(context, ScreenCaptureService::class.java))
    }

    private fun realMetrics(context: Context): DisplayMetrics {
        val wm = context.getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.currentWindowMetrics.bounds
            DisplayMetrics().apply { widthPixels = b.width(); heightPixels = b.height(); densityDpi = context.resources.displayMetrics.densityDpi }
        } else {
            DisplayMetrics().also { @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(it) }
        }
    }
}

/** Invisible activity that shows the system "Start recording or casting?" consent dialog. */
class ProjectionPermissionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mpm = getSystemService(MediaProjectionManager::class.java)
        @Suppress("DEPRECATION")
        startActivityForResult(mpm.createScreenCaptureIntent(), REQUEST)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST && resultCode == RESULT_OK && data != null) {
            // Android 10+ requires a foreground service of type mediaProjection before capture starts.
            val svc = Intent(this, ScreenCaptureService::class.java)
                .putExtra(ScreenCaptureService.EXTRA_CODE, resultCode)
                .putExtra(ScreenCaptureService.EXTRA_DATA, data)
            startForegroundService(svc)
        } else {
            ScreenCaptureManager.consentResult(false)
        }
        finish()
    }

    companion object { private const val REQUEST = 7301 }
}

class ScreenCaptureService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            ScreenCaptureManager.release(applicationContext)
            stopSelf()
            return START_NOT_STICKY
        }
        val notification = JarvisNotifications.screenCapture(this)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0
        ServiceCompat.startForeground(this, JarvisNotifications.ID_SCREEN, notification, type)
        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        @Suppress("DEPRECATION")
        val data: Intent? = intent?.getParcelableExtra(EXTRA_DATA)
        if (data != null) ScreenCaptureManager.start(applicationContext, code, data)
        else { ScreenCaptureManager.consentResult(false); stopSelf() }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (ScreenCaptureManager.active.value) ScreenCaptureManager.release(applicationContext)
        super.onDestroy()
    }

    companion object {
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val ACTION_STOP = "com.jarvis.ai.STOP_SCREEN"
    }
}
