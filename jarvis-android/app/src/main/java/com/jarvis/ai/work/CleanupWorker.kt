package com.jarvis.ai.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.jarvis.ai.JarvisApp

/** Deletes conversation history and action logs older than the user's retention setting. */
class CleanupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as JarvisApp).container
        val s = container.settingsRepo.current()
        if (!s.historyEnabled) container.memory.clearHistory()
        container.memory.pruneOlderThan(s.historyRetentionDays)
        return Result.success()
    }
}
