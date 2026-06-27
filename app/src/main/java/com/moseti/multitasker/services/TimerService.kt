package com.moseti.multitasker.services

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
import androidx.core.app.NotificationCompat
import com.moseti.multitasker.R
import com.moseti.multitasker.data.Settings
import com.moseti.multitasker.data.StorageHelper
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
        const val ACTION_TASK_COMPLETE = "TASK_COMPLETE"
        const val EXTRA_DURATION = "EXTRA_DURATION"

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
        val platform: String = "multimango" // Default platform
    )

    private var countDownTimer: CountDownTimer? = null
    private var currentSessionId: String = ""
    private var currentSessionName: String = ""
    private var currentPlatform: String = "multimango"
    private var settings = Settings()
    private lateinit var storageHelper: StorageHelper
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var isServiceStarted = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        // Initialize storage helper - this is safe to do here
        try {
            storageHelper = StorageHelper(this)
            loadSettings()
        } catch (e: Exception) {
            e.printStackTrace()
            // If storage fails, use default settings
            settings = Settings()
        }
    }

    private fun loadSettings() {
        serviceScope.launch {
            try {
                settings = storageHelper.getSettings()
            } catch (e: Exception) {
                e.printStackTrace()
                // Keep default settings
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            when (intent?.action) {
                ACTION_START -> {
                    val duration = intent.getLongExtra(EXTRA_DURATION, 8 * 60 * 1000)
                    currentSessionName = intent.getStringExtra("SESSION_NAME") ?: "Unnamed Session"
                    currentPlatform = intent.getStringExtra("PLATFORM") ?: "multimango"
                    startTimer(duration)
                }
                ACTION_PAUSE -> pauseTimer()
                ACTION_RESUME -> resumeTimer()
                ACTION_STOP -> stopTimer()
                ACTION_TASK_COMPLETE -> completeTask()
                else -> {
                    // If no action, just start the service with default
                    if (!isServiceStarted) {
                        startTimer(8 * 60 * 1000)
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            // If something goes wrong, stop the service gracefully
            stopSelf()
        }
        return START_STICKY
    }

    private fun startTimer(duration: Long) {
        try {
            currentSessionId = java.util.UUID.randomUUID().toString()
            _timerState.value = TimerState(
                isRunning = true,
                isPaused = false,
                timeRemaining = duration,
                totalDuration = duration,
                tasksCompleted = 0,
                sessionId = currentSessionId,
                sessionName = currentSessionName,
                platform = currentPlatform
            )

            val notification = createNotification(duration / 1000)

            // Start foreground service with proper handling
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                // Android 14+
                try {
                    startForeground(NOTIFICATION_ID, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                } catch (e: Exception) {
                    // If startForeground fails, try without type
                    startForeground(NOTIFICATION_ID, notification)
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                // Android 10-13
                startForeground(NOTIFICATION_ID, notification)
            } else {
                // Android 9 and below
                startForeground(NOTIFICATION_ID, notification)
            }

            isServiceStarted = true

            countDownTimer = object : CountDownTimer(duration, 1000) {
                override fun onTick(millisUntilFinished: Long) {
                    _timerState.value = _timerState.value.copy(
                        timeRemaining = millisUntilFinished
                    )
                    updateNotification(millisUntilFinished / 1000)
                }

                override fun onFinish() {
                    completeTask()
                    // Auto-restart timer for next task
                    startTimer(duration)
                }
            }.start()
        } catch (e: Exception) {
            e.printStackTrace()
            stopSelf()
        }
    }

    private fun pauseTimer() {
        try {
            countDownTimer?.cancel()
            _timerState.value = _timerState.value.copy(
                isRunning = false,
                isPaused = true
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun resumeTimer() {
        try {
            val state = _timerState.value
            if (state.timeRemaining <= 0) {
                // If time is 0, restart
                startTimer(state.totalDuration)
                return
            }

            countDownTimer = object : CountDownTimer(state.timeRemaining, 1000) {
                override fun onTick(millisUntilFinished: Long) {
                    _timerState.value = _timerState.value.copy(
                        timeRemaining = millisUntilFinished,
                        isRunning = true,
                        isPaused = false
                    )
                    updateNotification(millisUntilFinished / 1000)
                }

                override fun onFinish() {
                    completeTask()
                    startTimer(state.totalDuration)
                }
            }.start()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun stopTimer() {
        try {
            countDownTimer?.cancel()
            _timerState.value = TimerState()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
            isServiceStarted = false
            stopSelf()
        } catch (e: Exception) {
            e.printStackTrace()
            stopSelf()
        }
    }

    private fun completeTask() {
        try {
            val state = _timerState.value
            _timerState.value = state.copy(
                tasksCompleted = state.tasksCompleted + 1
            )

            // Play notification based on settings
            playNotification()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun playNotification() {
        try {
            // Play sound if enabled
            if (settings.soundEnabled) {
                playSound()
            }

            // Vibrate if enabled
            if (settings.vibrationEnabled) {
                vibrateDevice()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun playSound() {
        try {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            // Create a separate channel for task completion sounds
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    "$CHANNEL_ID.task",
                    "Task Notifications",
                    NotificationManager.IMPORTANCE_HIGH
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
            val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator
            if (vibrator == null || !vibrator.hasVibrator()) {
                return
            }

            if (checkSelfPermission(android.Manifest.permission.VIBRATE) == PackageManager.PERMISSION_GRANTED) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val pattern = longArrayOf(0, 500, 200, 500)
                    vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(1000)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun createNotificationChannel() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Timer Service",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows timer progress"
                    setSound(null, null)
                }
                val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                notificationManager.createNotificationChannel(channel)
            }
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
            .setContentText("$timeString remaining • Platform: ${_timerState.value.platform}")
            .setSmallIcon(R.drawable.ic_timer)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(seconds: Long) {
        try {
            val notification = createNotification(seconds)
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.notify(NOTIFICATION_ID, notification)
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