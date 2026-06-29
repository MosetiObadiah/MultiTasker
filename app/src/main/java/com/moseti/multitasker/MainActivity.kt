package com.moseti.multitasker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.moseti.multitasker.data.SessionDetail
import com.moseti.multitasker.data.SessionRepository
import com.moseti.multitasker.data.SessionStats
import com.moseti.multitasker.data.Settings
import com.moseti.multitasker.services.TimerService
import com.moseti.multitasker.sync.SupabaseClient
import com.moseti.multitasker.sync.SyncManager
import com.moseti.multitasker.sync.SyncWorker
import com.moseti.multitasker.ui.HistoryPage
import com.moseti.multitasker.ui.HomePage
import com.moseti.multitasker.ui.LeaderboardPage
import com.moseti.multitasker.ui.NamePromptDialog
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

    private val supabaseUrl = "https://asstmcgoszlzyvgeuqmf.supabase.co"
    private val supabaseAnonKey = "sb_publishable_u8vKQT_sCq8wO2F_J_Ym8w_OdwPqyik"
    private val supabaseClient = SupabaseClient(supabaseUrl, supabaseAnonKey)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        repository = SessionRepository(this, supabaseClient)
        syncManager = SyncManager(this)
        SyncWorker.schedule(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
            requestExactAlarmPermission()
        }

        setContent {
            MultiTaskerTheme {
                val navController = rememberNavController()
                val scope = rememberCoroutineScope()

                // ---- State ----
                // Local Room sessions for HistoryPage
                val localSessions by repository.allSessions.collectAsStateWithLifecycle(initialValue = emptyList())

                // Supabase sessions for LeaderboardPage
                var supabaseSessions by remember { mutableStateOf<List<SessionDetail>>(emptyList()) }
                var isFetchingSessions by remember { mutableStateOf(false) }

                val settings by repository.settingsFlow.collectAsStateWithLifecycle(initialValue = Settings())
                val syncStatus by syncManager.status.collectAsStateWithLifecycle()

                var stats by remember { mutableStateOf(SessionStats()) }

                // Recompute stats whenever local sessions change
                LaunchedEffect(localSessions) {
                    stats = repository.getStats()
                }

                // One-time name prompt
                var settingsLoaded by remember { mutableStateOf(false) }
                LaunchedEffect(settings) { settingsLoaded = true }
                if (settingsLoaded && settings.displayName.isBlank()) {
                    NamePromptDialog(
                        onConfirm = { name ->
                            scope.launch { repository.saveSettings(settings.copy(displayName = name)) }
                        }
                    )
                }

                // Supabase fetch function
                val refreshSessions: () -> Unit = {
                    scope.launch {
                        isFetchingSessions = true
                        supabaseSessions = repository.fetchAllSessionsFromSupabase()
                        isFetchingSessions = false
                    }
                }

                // Auto-fetch when app starts (optional – but we'll do it for Leaderboard on first open)
                // Actually, LeaderboardPage will auto-fetch via LaunchedEffect, so we don't need to fetch here.
                // But to keep the data ready, we could fetch once. It's fine either way.
                // We'll just define the function and let LeaderboardPage call it.

                // ---- Navigation ----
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
                            onNavigateToLeaderboard = { navController.navigate(Leaderboard) },
                            taskNames = settings.taskNames
                        )
                    }
                    composable<History> {
                        HistoryPage(
                            sessions = localSessions,
                            syncStatus = syncStatus,
                            onSyncNow = { syncManager.launchSync() },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable<SettingsScreen> {
                        SettingsPage(
                            initialSettings = settings,
                            repository = repository,   // add this
                            onSave = { newSettings ->
                                scope.launch { repository.saveSettings(newSettings) }
                                navController.popBackStack()
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable<Leaderboard> {
                        LeaderboardPage(
                            sessions = supabaseSessions,
                            isLoading = isFetchingSessions,
                            currentUserName = settings.displayName,
                            onBack = { navController.popBackStack() },
                            onRefresh = refreshSessions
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
        startForegroundService(intent)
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