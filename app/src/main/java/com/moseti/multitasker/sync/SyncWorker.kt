package com.moseti.multitasker.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.moseti.multitasker.data.SessionRepository
import java.util.concurrent.TimeUnit

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // Create a Supabase client just for this worker invocation
        val supabaseClient = SupabaseClient(SupabaseConfig.SUPABASE_URL, SupabaseConfig.SUPABASE_ANON_KEY)
        val repository = SessionRepository(applicationContext, supabaseClient)
        val settings = repository.getSettings()

        if (!settings.autoUploadToSupabase) {
            supabaseClient.close()
            return Result.success()
        }

        // SyncManager already handles push/pull – reuse it
        val syncManager = SyncManager(applicationContext)
        val ok = syncManager.syncNow()

        // Clean up the temporary client (SyncManager has its own)
        supabaseClient.close()

        return if (ok) Result.success() else Result.retry()
    }

    companion object {
        private const val WORK_NAME = "periodic_supabase_sync"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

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