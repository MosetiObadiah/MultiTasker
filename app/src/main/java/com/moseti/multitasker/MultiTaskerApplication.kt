package com.moseti.multitasker

import android.app.Application
import com.moseti.multitasker.sync.SyncManager
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

class MultiTaskerApplication : Application() {

    override fun onCreate() {
        super.onCreate()

        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                // Best-effort, time-boxed sync attempt before the process dies.
                // No guarantee this completes — the JVM is unwinding from a crash,
                // and a hung network call here would just delay the crash report.
                // 3 seconds is enough for a quick PATCH/upsert on a healthy connection,
                // not enough to make crash reporting noticeably slower if it fails.
                runBlocking {
                    withTimeoutOrNull(3000) {
                        val syncManager = SyncManager(applicationContext)
                        syncManager.syncNow()
                    }
                }
            } catch (e: Exception) {
                // swallow — we're already in a crash handler, must not throw further
            } finally {
                // Always hand off to the previous handler so crash reporting /
                // default crash dialog behavior is preserved.
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
    }
}