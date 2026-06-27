package com.moseti.multitasker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.moseti.multitasker.data.Session
import com.moseti.multitasker.data.SessionStatus
import com.moseti.multitasker.data.Settings
import com.moseti.multitasker.services.TimerService
import com.moseti.multitasker.ui.theme.MultiTaskerTheme
import kotlinx.serialization.Serializable
import java.time.format.DateTimeFormatter

@kotlinx.serialization.Serializable
object Home

@kotlinx.serialization.Serializable
object History

@Serializable
object SettingsScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Request notification permission for Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                1
            )
            requestExactAlarmPermission()
        }

        setContent {
            MultiTaskerTheme() {
                val navController = rememberNavController()
                NavHost(
                    navController = navController,
                    startDestination = Home
                ) {
                    composable<Home> {
                        HomePage(
                            onStartTimer = { name, platform, duration ->
                                startTimerService(name, platform, duration)
                            },
                            onNavigateToHistory = {
                                navController.navigate(History)
                            },
                            onNavigateToSettings = {
                                navController.navigate(SettingsScreen)
                            }
                        )
                    }
                    composable<History> {
                        HistoryPage(
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable<SettingsScreen> {
                        SettingsPage(
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }

    private fun startTimerService(name: String, platform: String, duration: Int) {
        val intent = Intent(this, TimerService::class.java).apply {
            action = TimerService.ACTION_START
            putExtra(TimerService.EXTRA_DURATION, duration * 60 * 1000L)
            putExtra("SESSION_NAME", name)
            putExtra("PLATFORM", platform.ifEmpty { "multimango" }) // Default to multimango
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun requestExactAlarmPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Check if we already have the permission
            if (checkSelfPermission(Manifest.permission.SCHEDULE_EXACT_ALARM)
                != PackageManager.PERMISSION_GRANTED) {
                // Ask user to grant permission
                val intent = Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                startActivity(intent)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomePage(
    onStartTimer: (String, String, Int) -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    var yourName by remember { mutableStateOf("") }
    var platform by remember { mutableStateOf("") }
    var duration by remember { mutableStateOf(8) }
    val timerState by TimerService.timerState.collectAsState()
    val settings = remember { mutableStateOf(Settings()) }
    val context = LocalContext.current

    // Load settings
    LaunchedEffect(Unit) {
        // Load from datastore
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Timer") },
                actions = {
                    IconButton(onClick = onNavigateToHistory) {
                        Icon(painter = painterResource(R.drawable.history_log_manuscript_svgrepo_com), contentDescription = "History")
                    }
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(painter = painterResource(R.drawable.settings_minimalistic_svgrepo_com), contentDescription = "Settings")
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Timer Display
            Box(
                modifier = Modifier
                    .size(200.dp)
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                progress = {
                    if (timerState.totalDuration > 0)
                                        1f - (timerState.timeRemaining.toFloat() / timerState.totalDuration.toFloat())
                                    else 0f
                },
                modifier = Modifier.fillMaxSize(),
                color = ProgressIndicatorDefaults.circularColor,
                strokeWidth = 8.dp,
                trackColor = ProgressIndicatorDefaults.circularIndeterminateTrackColor,
                strokeCap = ProgressIndicatorDefaults.CircularDeterminateStrokeCap,
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (timerState.isRunning) {
                            val minutes = timerState.timeRemaining / 60000
                            val seconds = (timerState.timeRemaining % 60000) / 1000
                            String.format("%02d:%02d", minutes, seconds)
                        } else "08:00",
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (timerState.isRunning) "Running" else "Ready",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Tasks: ${timerState.tasksCompleted}",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Session Form
            OutlinedTextField(
                value = yourName,
                onValueChange = { yourName = it },
                label = { Text("Your Name") },
                modifier = Modifier.fillMaxWidth(),
                enabled = !timerState.isRunning
            )

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = platform,
                onValueChange = { platform = it },
                label = { Text("Platform") },
                modifier = Modifier.fillMaxWidth(),
                enabled = !timerState.isRunning
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = duration.toString(),
                    onValueChange = {
                        duration = it.toIntOrNull()?.coerceIn(1, 120) ?: 8
                    },
                    label = { Text("Duration (min)") },
                    modifier = Modifier.weight(1f),
                    enabled = !timerState.isRunning
                )

                Button(
                    onClick = {
                        if (yourName.isNotBlank() && platform.isNotBlank()) {
                            onStartTimer(yourName, platform, duration)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !timerState.isRunning
                ) {
                    Text("Start Session")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Quick Actions
            if (timerState.isRunning) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val intent = Intent(context, TimerService::class.java).apply {
                                action = TimerService.ACTION_PAUSE
                            }
                            context.startService(intent)
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary
                        )
                    ) {
                        Text(if (timerState.isPaused) "Resume" else "Pause")
                    }

                    Button(
                        onClick = {
                            val intent = Intent(context, TimerService::class.java).apply {
                                action = TimerService.ACTION_STOP
                            }
                            context.startService(intent)
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text("Stop")
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Stats Cards
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "Quick Stats",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        StatItem(
                            label = "Today",
                            value = "0",
                            subtitle = "sessions"
                        )
                        StatItem(
                            label = "This Week",
                            value = "0",
                            subtitle = "sessions"
                        )
                        StatItem(
                            label = "Total Tasks",
                            value = "0",
                            subtitle = "completed"
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StatItem(label: String, value: String, subtitle: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = subtitle,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryPage(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Session History") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painter = painterResource(R.drawable.baseline_arrow_back_24), contentDescription = "Back")
                    }
                }
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Sample data - replace with actual saved sessions
            items(listOf<Session>()) { session ->
                SessionCard(session = session)
            }
        }
    }
}

@Composable
fun SessionCard(session: Session) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = session.name,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = session.status.name,
                    color = when (session.status) {
                        SessionStatus.COMPLETED -> MaterialTheme.colorScheme.primary
                        SessionStatus.ACTIVE -> MaterialTheme.colorScheme.secondary
                        SessionStatus.CANCELLED -> MaterialTheme.colorScheme.error
                    }
                )
            }
            Text(
                text = "Platform: ${session.platform}",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Duration: ${session.durationMinutes}min | Tasks: ${session.tasksCompleted}",
                fontSize = 14.sp
            )
            Text(
                text = session.getDate().format(DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm")),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPage(onBack: () -> Unit) {
    var settings by remember { mutableStateOf(Settings()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painter = painterResource(R.drawable.baseline_arrow_back_24), contentDescription = "Back")
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp)
        ) {
            // Default Duration
            OutlinedTextField(
                value = settings.defaultDurationMinutes.toString(),
                onValueChange = {
                    settings = settings.copy(
                        defaultDurationMinutes = it.toIntOrNull()?.coerceIn(1, 120) ?: 8
                    )
                },
                label = { Text("Default Duration (minutes)") },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Toggle switches
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Sound Enabled")
                Switch(
                    checked = settings.soundEnabled,
                    onCheckedChange = {
                        settings = settings.copy(soundEnabled = it)
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Vibration Enabled")
                Switch(
                    checked = settings.vibrationEnabled,
                    onCheckedChange = {
                        settings = settings.copy(vibrationEnabled = it)
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Auto-upload to Supabase")
                Switch(
                    checked = settings.autoUploadToSupabase,
                    onCheckedChange = {
                        settings = settings.copy(autoUploadToSupabase = it)
                    }
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    // Save settings to datastore
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save Settings")
            }
        }
    }
}