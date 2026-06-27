package com.moseti.multitasker.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.WorkInfo
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.Constraints
import androidx.work.NetworkType
import java.util.concurrent.TimeUnit

/**
 * Runs in the background even if the app/Activity isn't open, as long as Android
 * allows it (subject to battery optimization / Doze, like any periodic background work).
 * This is what makes "auto sync" actually automatic rather than only firing when a
 * session happens to stop while the app is in the foreground.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val repository = com.moseti.multitasker.data.SessionRepository(applicationContext)
        val settings = repository.getSettings()
        if (!settings.autoUploadToSupabase) {
            return Result.success() // user turned auto-sync off; nothing to do
        }

        val syncManager = SyncManager(applicationContext)
        val ok = syncManager.syncNow()
        return if (ok) Result.success() else Result.retry()
    }

    companion object {
        private const val WORK_NAME = "periodic_supabase_sync"

        /** Call once, e.g. from MainActivity.onCreate or Application.onCreate. Safe to call
         *  every launch — ExistingPeriodicWorkPolicy.KEEP means it won't duplicate/reset
         *  an already-scheduled job. */
        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            // 15 minutes is the minimum interval WorkManager allows for periodic work.
            val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}