package com.jarvis.ai

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.jarvis.ai.service.JarvisNotifications
import com.jarvis.ai.work.CleanupWorker
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class JarvisApp : Application() {
    lateinit var container: AppContainer
        private set

    private val started = AtomicInteger(0)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this) { started.get() }
        JarvisNotifications.createChannels(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) { started.incrementAndGet() }
            override fun onActivityStopped(activity: Activity) { started.decrementAndGet() }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
        // Daily privacy clean-up of old history and action logs (battery friendly, runs when idle).
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "jarvis-cleanup", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<CleanupWorker>(1, TimeUnit.DAYS).build(),
        )
    }
}
