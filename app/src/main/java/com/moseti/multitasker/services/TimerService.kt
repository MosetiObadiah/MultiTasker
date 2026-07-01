package com.moseti.multitasker.services

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.CountDownTimer
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.moseti.multitasker.R
import com.moseti.multitasker.data.AppDatabase
import com.moseti.multitasker.data.Session
import com.moseti.multitasker.data.SessionRepository
import com.moseti.multitasker.data.SessionStatus
import com.moseti.multitasker.data.Settings
import com.moseti.multitasker.sync.SupabaseClient
import com.moseti.multitasker.sync.SupabaseConfig
import com.moseti.multitasker.sync.SyncManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.Locale

class TimerService : Service() {

    companion object {
        const val CHANNEL_ID = "timer_channel"
        const val NOTIFICATION_ID = 1
        const val ACTION_START = "START_TIMER"
        const val ACTION_PAUSE = "PAUSE_TIMER"
        const val ACTION_RESUME = "RESUME_TIMER"
        const val ACTION_STOP = "STOP_TIMER"
        const val EXTRA_DURATION = "EXTRA_DURATION"
        const val EXTRA_SESSION_NAME = "SESSION_NAME"
        const val EXTRA_PLATFORM = "PLATFORM"
        const val EXTRA_USER_ID = "USER_ID"

        private val _timerState = MutableStateFlow(TimerState())
        val timerState: StateFlow<TimerState> = _timerState
    }

    data class TimerState(
        val isRunning: Boolean = false,
        val isPaused: Boolean = false,
        val timeRemaining: Long = 0,
        val totalDuration: Long = 0,
        val tasksCompleted: Int = 0,
        val sessionId: String = "",
        val sessionName: String = "",
        val platform: String = "multimango",
        val userId: String = ""
    )

    private var countDownTimer: CountDownTimer? = null
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var isServiceStarted = false
    private lateinit var repository: SessionRepository
    private lateinit var supabaseClient: SupabaseClient
    private var settings = Settings()

    override fun onCreate() {
        supabaseClient = SupabaseClient(
            SupabaseConfig.SUPABASE_URL,
            SupabaseConfig.SUPABASE_ANON_KEY
        )
        super.onCreate()
        createNotificationChannel()
        repository = SessionRepository(this, supabaseClient)
        loadSettings()
    }

    private fun loadSettings() {
        serviceScope.launch {
            try {
                settings = repository.getSettings()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            when (intent?.action) {
                ACTION_START -> {
                    val duration = intent.getLongExtra(EXTRA_DURATION, 8 * 60 * 1000)
                    val name = intent.getStringExtra(EXTRA_SESSION_NAME) ?: "Unnamed Session"
                    val platform = intent.getStringExtra(EXTRA_PLATFORM) ?: "multimango"
                    val userId = intent.getStringExtra(EXTRA_USER_ID) ?: ""
                    beginNewSession(name, platform, duration, userId)
                }
                ACTION_PAUSE -> pauseTimer()
                ACTION_RESUME -> resumeTimer()
                ACTION_STOP -> stopTimer()
                else -> {
                    if (!isServiceStarted) {
                        // No userId available here — this only fires if the service is
                        // restarted by the system without an explicit intent (rare). We
                        // can't safely start a session with no logged-in user, so just stop.
                        stopSelf()
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            stopSelf()
        }
        return START_STICKY
    }

    /**
     * Starts a brand new session: new id, task count reset to 0, persisted as ACTIVE.
     * This is ONLY called from a user action (Start Session button) — never from the
     * countdown's onFinish, which is the bug that was wiping tasksCompleted before.
     */
    private fun beginNewSession(name: String, platform: String, duration: Long, userId: String) {
        val sessionId = java.util.UUID.randomUUID().toString()

        _timerState.value = TimerState(
            isRunning = true,
            isPaused = false,
            timeRemaining = duration,
            totalDuration = duration,
            tasksCompleted = 0,
            sessionId = sessionId,
            sessionName = name,
            platform = platform,
            userId = userId
        )

        serviceScope.launch {
            repository.saveSession(
                Session(
                    id = sessionId,
                    userId = userId,
                    name = name,
                    platform = platform,
                    durationMinutes = (duration / 60000).toInt(),
                    startTime = System.currentTimeMillis(),
                    status = SessionStatus.ACTIVE,
                    tasksCompleted = 0
                )
            )
            // Try to create the row remotely right away. If it succeeds, mark
            // remoteCreated so completeTask() can use cheap PATCHes from here on.
            // If it fails (offline), remoteCreated stays false and the existing
            // dirty-flag sync (on stop / 15-min worker) will create it later via upsert.
            val displayName = repository.getCurrentUser()?.displayName ?: ""
            val created = supabaseClient.upsertSession(
                repository.getSessionSnapshot(sessionId) ?: return@launch,
                userId,
                displayName
            )
            if (created) {
                repository.markRemoteCreated(sessionId)
            }
        }

        startForegroundNotification(duration)
        isServiceStarted = true
        runCountdown(duration)
    }

    /**
     * Advances to the NEXT interval within the SAME session — this is what onFinish
     * should call, since it must preserve sessionId/name/platform/tasksCompleted
     * (which was already incremented by completeTask() just before this runs).
     */
    private fun restartIntervalForSameSession() {
        val state = _timerState.value
        _timerState.value = state.copy(
            isRunning = true,
            isPaused = false,
            timeRemaining = state.totalDuration
        )
        updateNotification(state.totalDuration / 1000)
        runCountdown(state.totalDuration)
    }

    private fun runCountdown(duration: Long) {
        countDownTimer?.cancel()
        countDownTimer = object : CountDownTimer(duration, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                _timerState.value = _timerState.value.copy(timeRemaining = millisUntilFinished)
                updateNotification(millisUntilFinished / 1000)
            }

            override fun onFinish() {
                completeTask()
                restartIntervalForSameSession()
            }
        }.start()
    }

    private fun startForegroundNotification(duration: Long) {
        val notification = createNotification(duration / 1000)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun pauseTimer() {
        try {
            countDownTimer?.cancel()
            _timerState.value = _timerState.value.copy(isRunning = false, isPaused = true)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun resumeTimer() {
        try {
            val state = _timerState.value
            if (state.timeRemaining <= 0) {
                restartIntervalForSameSession()
                return
            }
            _timerState.value = state.copy(isRunning = true, isPaused = false)
            countDownTimer?.cancel()
            countDownTimer = object : CountDownTimer(state.timeRemaining, 1000) {
                override fun onTick(millisUntilFinished: Long) {
                    _timerState.value = _timerState.value.copy(timeRemaining = millisUntilFinished)
                    updateNotification(millisUntilFinished / 1000)
                }

                override fun onFinish() {
                    completeTask()
                    restartIntervalForSameSession()
                }
            }.start()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun stopTimer() {
        try {
            val state = _timerState.value
            countDownTimer?.cancel()

            if (state.sessionId.isNotEmpty()) {
                serviceScope.launch {
                    val currentSettings = repository.getSettings()

                    val dao = AppDatabase.getInstance(applicationContext).sessionDao()
                    val existing = dao.getSessionById(state.sessionId)
                    existing?.let {
                        val finalSession = it.copy(
                            endTime = System.currentTimeMillis(),
                            status = SessionStatus.COMPLETED,
                            tasksCompleted = state.tasksCompleted,
                            synced = false,
                            updatedAt = System.currentTimeMillis()
                        )
                        repository.updateSession(finalSession)

                        if (currentSettings.autoUploadToSupabase) {
                            SyncManager(applicationContext).syncNow()
                        }
                    }
                }
            }

            _timerState.value = TimerState()
            stopForeground(STOP_FOREGROUND_REMOVE)   // works API 24+
            isServiceStarted = false
            stopSelf()
        } catch (e: Exception) {
            e.printStackTrace()
            stopSelf()
        }
    }

    /** Increments the in-memory task count AND persists it to Room immediately. */
    private fun completeTask() {
        try {
            val state = _timerState.value
            val newCount = state.tasksCompleted + 1
            _timerState.value = state.copy(tasksCompleted = newCount)

            serviceScope.launch {
                val dao = com.moseti.multitasker.data.AppDatabase.getInstance(applicationContext).sessionDao()
                val existing = dao.getSessionById(state.sessionId)
                if (existing != null) {
                    val updated = existing.copy(
                        tasksCompleted = newCount,
                        synced = false,
                        updatedAt = System.currentTimeMillis()
                    )
                    dao.update(updated)

                    // Live sync attempt: only PATCH if we know the row exists remotely
                    // (remoteCreated == true). If it doesn't exist yet (e.g. started
                    // offline), don't attempt anything — the dirty `synced=false` flag
                    // above is enough for the normal on-stop / 15-min sync to catch it
                    // later via a full upsert, which is always correct since it carries
                    // the whole current state, not an increment.
                    if (updated.remoteCreated) {
                        val patched = supabaseClient.patchTaskCount(
                            sessionId = updated.id,
                            tasksCompleted = newCount,
                            updatedAt = updated.updatedAt
                        )
                        if (patched) {
                            dao.markSynced(updated.id)
                        }
                        // if patch fails (no connectivity etc), synced stays false,
                        // normal sync machinery picks it up — no special-casing needed.
                    }
                }
            }

            playNotification()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun playNotification() {
        try {
            if (settings.soundEnabled) playSound()
            if (settings.vibrationEnabled) vibrateDevice()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun playSound() {
        try {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    "$CHANNEL_ID.task", "Task Notifications", NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Task completion notifications"
                    enableVibration(false)
                }
                notificationManager.createNotificationChannel(channel)
            }

            val notification = NotificationCompat.Builder(this, "$CHANNEL_ID.task")
                .setContentTitle("✓ Task Complete!")
                .setContentText("${_timerState.value.tasksCompleted} tasks completed for ${_timerState.value.sessionName}")
                .setSmallIcon(R.drawable.ic_timer)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_VIBRATE)
                .setAutoCancel(true)
                .build()

            notificationManager.notify(NOTIFICATION_ID + 100, notification)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun vibrateDevice() {
        try {
            if (checkSelfPermission(Manifest.permission.VIBRATE) != PackageManager.PERMISSION_GRANTED) return

            val effect = VibrationEffect.createWaveform(longArrayOf(0, 500, 200, 500), -1)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vibratorManager?.defaultVibrator?.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                vibrator?.vibrate(effect)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun createNotificationChannel() {
        try {
            val channel = NotificationChannel(
                CHANNEL_ID, "Timer Service", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows timer progress"
                setSound(null, null)
            }
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun createNotification(seconds: Long): Notification {
        val minutes = seconds / 60
        val secs = seconds % 60
        val timeString = String.format(Locale.ROOT, "%02d:%02d", minutes, secs)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Session: ${_timerState.value.sessionName}")
            .setContentText("$timeString remaining • Platform: ${_timerState.value.platform} • Tasks: ${_timerState.value.tasksCompleted}")
            .setSmallIcon(R.drawable.ic_timer)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(seconds: Long) {
        try {
            val notification = createNotification(seconds)
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .notify(NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            serviceScope.cancel()
            countDownTimer?.cancel()
            countDownTimer = null
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}