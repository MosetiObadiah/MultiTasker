package com.moseti.multitasker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.moseti.multitasker.data.SessionRepository
import com.moseti.multitasker.data.SessionStats
import com.moseti.multitasker.data.Settings
import com.moseti.multitasker.services.TimerService
import com.moseti.multitasker.sync.SyncManager
import com.moseti.multitasker.ui.HistoryPage
import com.moseti.multitasker.ui.HomePage
import com.moseti.multitasker.ui.SettingsPage
import com.moseti.multitasker.ui.theme.MultiTaskerTheme
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
object Home

@Serializable
object History

@Serializable
object SettingsScreen

@Serializable
object Leaderboard

class MainActivity : ComponentActivity() {

    private lateinit var repository: SessionRepository
    private lateinit var syncManager: SyncManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        repository = SessionRepository(this)
        syncManager = SyncManager(this)
        com.moseti.multitasker.sync.SyncWorker.schedule(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
            requestExactAlarmPermission()
        }

        setContent {
            MultiTaskerTheme {
                val navController = rememberNavController()

                val sessions by repository.allSessions.collectAsStateWithLifecycle(initialValue = emptyList())
                val settings by repository.settingsFlow.collectAsStateWithLifecycle(initialValue = Settings())
                val syncStatus by syncManager.status.collectAsStateWithLifecycle()
                var stats by remember { mutableStateOf(SessionStats()) }
                var leaderboardEntries by remember { mutableStateOf<List<com.moseti.multitasker.data.LeaderboardEntry>>(emptyList()) }
                var leaderboardLoading by remember { mutableStateOf(false) }
                val scope = androidx.compose.runtime.rememberCoroutineScope()

                // Recompute stats whenever the session list changes.
                androidx.compose.runtime.LaunchedEffect(sessions) {
                    stats = repository.getStats()
                }

                // One-time name prompt: settings start as Settings() (blank name) until
                // DataStore loads, so gate on having actually loaded settings at least once.
                var settingsLoaded by remember { mutableStateOf(false) }
                androidx.compose.runtime.LaunchedEffect(settings) { settingsLoaded = true }

                if (settingsLoaded && settings.displayName.isBlank()) {
                    com.moseti.multitasker.ui.NamePromptDialog(
                        onConfirm = { name ->
                            scope.launch { repository.saveSettings(settings.copy(displayName = name)) }
                        }
                    )
                }

                NavHost(navController = navController, startDestination = Home) {
                    composable<Home> {
                        HomePage(
                            stats = stats,
                            defaultDuration = settings.defaultDurationMinutes,
                            onStartTimer = { name, platform, duration ->
                                startTimerService(name, platform, duration)
                            },
                            onPause = { sendTimerAction(TimerService.ACTION_PAUSE) },
                            onResume = { sendTimerAction(TimerService.ACTION_RESUME) },
                            onStop = { sendTimerAction(TimerService.ACTION_STOP) },
                            onNavigateToHistory = { navController.navigate(History) },
                            onNavigateToSettings = { navController.navigate(SettingsScreen) },
                            onNavigateToLeaderboard = {
                                navController.navigate(Leaderboard)
                                leaderboardLoading = true
                                scope.launch {
                                    leaderboardEntries = syncManager.fetchLeaderboard() ?: emptyList()
                                    leaderboardLoading = false
                                }
                            }
                        )
                    }
                    composable<History> {
                        HistoryPage(
                            sessions = sessions,
                            syncStatus = syncStatus,
                            onSyncNow = {
                                syncManager.launchSync()
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable<SettingsScreen> {
                        SettingsPage(
                            initialSettings = settings,
                            onSave = { newSettings ->
                                scope.launch { repository.saveSettings(newSettings) }
                                navController.popBackStack()
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable<Leaderboard> {
                        com.moseti.multitasker.ui.LeaderboardPage(
                            entries = leaderboardEntries,
                            isLoading = leaderboardLoading,
                            currentUserName = settings.displayName,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }

    private fun startTimerService(name: String, platform: String, durationMinutes: Int) {
        val intent = Intent(this, TimerService::class.java).apply {
            action = TimerService.ACTION_START
            putExtra(TimerService.EXTRA_DURATION, durationMinutes * 60 * 1000L)
            putExtra(TimerService.EXTRA_SESSION_NAME, name)
            putExtra(TimerService.EXTRA_PLATFORM, platform.ifEmpty { "multimango" })
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun sendTimerAction(action: String) {
        val intent = Intent(this, TimerService::class.java).apply { this.action = action }
        startService(intent)
    }

    private fun requestExactAlarmPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (checkSelfPermission(Manifest.permission.SCHEDULE_EXACT_ALARM) != PackageManager.PERMISSION_GRANTED) {
                val intent = Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                startActivity(intent)
            }
        }
    }
}