package com.moseti.multitasker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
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
import com.moseti.multitasker.data.AuthRepository
import com.moseti.multitasker.data.SessionDetail
import com.moseti.multitasker.data.SessionRepository
import com.moseti.multitasker.data.SessionStats
import com.moseti.multitasker.data.Settings
import com.moseti.multitasker.data.User
import com.moseti.multitasker.services.TimerService
import com.moseti.multitasker.sync.SupabaseClient
import com.moseti.multitasker.sync.SupabaseConfig
import com.moseti.multitasker.sync.SyncManager
import com.moseti.multitasker.sync.SyncWorker
import com.moseti.multitasker.ui.HistoryPage
import com.moseti.multitasker.ui.HomePage
import com.moseti.multitasker.ui.LeaderboardPage
import com.moseti.multitasker.ui.LoginScreen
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
    private lateinit var authRepository: AuthRepository
    private lateinit var supabaseClient: SupabaseClient

    private val supabaseUrl = "https://asstmcgoszlzyvgeuqmf.supabase.co"
    private val supabaseAnonKey = "sb_publishable_u8vKQT_sCq8wO2F_J_Ym8w_OdwPqyik"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        supabaseClient = SupabaseClient(supabaseUrl, supabaseAnonKey)
        repository = SessionRepository(this, supabaseClient)
        syncManager = SyncManager(this)
        authRepository = AuthRepository(this, supabaseClient)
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
                val taskNames by repository.taskNames.collectAsStateWithLifecycle(initialValue = emptyList())

                // ---- Auth gate ----
                var currentUser by remember { mutableStateOf<User?>(null) }
                var authChecked by remember { mutableStateOf(false) }

                LaunchedEffect(Unit) {
                    currentUser = authRepository.getCurrentUser()
                    authChecked = true
                }

                if (!authChecked) {
                    // brief splash while we check Room for an existing logged-in user
                    Box(modifier = androidx.compose.ui.Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    return@MultiTaskerTheme
                }

                if (currentUser == null) {
                    LoginScreen(
                        authRepository = authRepository,
                        onLoginSuccess = {
                            scope.launch {
                                currentUser = authRepository.getCurrentUser()
                                // Pull this user's history down from Supabase right after login,
                                // per the "redownload history on existing account" requirement.
                                currentUser?.let { user ->
                                    syncManager.pullHistoryForUser(user.id)
                                }
                            }
                        }
                    )
                    return@MultiTaskerTheme
                }

                val user = currentUser!!

                // Best-effort sync on launch — catches anything that built up while the app was closed.
                LaunchedEffect(user.id) {
                    syncManager.launchSync()
                }

                // ---- State ----
                val localSessions by repository.sessionsForCurrentUser(user.id)
                    .collectAsStateWithLifecycle(initialValue = emptyList())

                var supabaseSessions by remember { mutableStateOf<List<SessionDetail>>(emptyList()) }
                var isFetchingSessions by remember { mutableStateOf(false) }

                val settings by repository.settingsFlow.collectAsStateWithLifecycle(initialValue = Settings())
                val syncStatus by syncManager.status.collectAsStateWithLifecycle()

                var stats by remember { mutableStateOf(SessionStats()) }

                LaunchedEffect(localSessions) {
                    stats = repository.getStats(user.id)
                }

                val refreshSessions: () -> Unit = {
                    scope.launch {
                        isFetchingSessions = true
                        supabaseSessions = repository.fetchAllSessionsFromSupabase()
                        isFetchingSessions = false
                    }
                }

                // ---- Navigation ----
                NavHost(navController = navController, startDestination = Home) {
                    composable<Home> {
                        HomePage(
                            stats = stats,
                            defaultDuration = settings.defaultDurationMinutes,
                            onStartTimer = { name, platform, duration ->
                                startTimerService(name, platform, duration, user.id)
                            },
                            onPause = { sendTimerAction(TimerService.ACTION_PAUSE) },
                            onResume = { sendTimerAction(TimerService.ACTION_RESUME) },
                            onStop = { sendTimerAction(TimerService.ACTION_STOP) },
                            onNavigateToHistory = { navController.navigate(History) },
                            onNavigateToSettings = { navController.navigate(SettingsScreen) },
                            onNavigateToLeaderboard = { navController.navigate(Leaderboard) },
                            taskNames = taskNames.map { it.name }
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
                            repository = repository,
                            onSave = { newSettings ->
                                scope.launch { repository.saveSettings(newSettings) }
                                navController.popBackStack()
                            },
                            onBack = { navController.popBackStack() },
                            onLogout = {
                                scope.launch {
                                    authRepository.logout(syncManager)
                                    currentUser = null
                                    navController.navigate(Home) {
                                        popUpTo(0) // clear back stack so Settings/History aren't reachable post-logout
                                    }
                                }
                            }
                        )
                    }
                    composable<Leaderboard> {
                        LeaderboardPage(
                            sessions = supabaseSessions,
                            isLoading = isFetchingSessions,
                            currentUserName = user.displayName,
                            onBack = { navController.popBackStack() },
                            onRefresh = refreshSessions
                        )
                    }
                }
            }
        }
    }

    private fun startTimerService(name: String, platform: String, durationMinutes: Int, userId: String) {
        val intent = Intent(this, TimerService::class.java).apply {
            action = TimerService.ACTION_START
            putExtra(TimerService.EXTRA_DURATION, durationMinutes * 60 * 1000L)
            putExtra(TimerService.EXTRA_SESSION_NAME, name)
            putExtra(TimerService.EXTRA_PLATFORM, platform.ifEmpty { "multimango" })
            putExtra(TimerService.EXTRA_USER_ID, userId)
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

    override fun onStop() {
        super.onStop()
        // Best-effort: fires a sync attempt whenever the activity stops (backgrounded,
        // navigated away from, or about to be destroyed). Not guaranteed to complete —
        // the 15-min SyncWorker and on-stop-session sync remain the real safety net.
        if (::syncManager.isInitialized) {
            syncManager.launchSync()
        }
    }
}