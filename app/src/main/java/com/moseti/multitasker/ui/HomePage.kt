package com.moseti.multitasker.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moseti.multitasker.data.SessionStats
import com.moseti.multitasker.services.TimerService
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomePage(
    stats: SessionStats,
    defaultDuration: Int,
    onStartTimer: (String, String, Int) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToLeaderboard: () -> Unit,
    taskNames: List<String> ,
) {
    var yourName by remember { mutableStateOf("") }
    var platform by remember { mutableStateOf("multimango") }
    var duration by remember(defaultDuration) { mutableIntStateOf(defaultDuration) }
    val timerState by TimerService.timerState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text("Timer", fontWeight = FontWeight.SemiBold)
                },
                actions = {
                    IconButton(onClick = onNavigateToLeaderboard) {
                        Icon(Icons.Filled.Leaderboard, contentDescription = "Leaderboard")
                    }
                    IconButton(onClick = onNavigateToHistory) {
                        Icon(Icons.Filled.History, contentDescription = "History")
                    }
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp)
        ) {
            item {
                Spacer(Modifier.height(8.dp))
                TimerRing(timerState = timerState)
                Spacer(Modifier.height(28.dp))
            }

            item {
                AnimatedVisibility(
                    visible = !timerState.isRunning,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    SessionForm(
                        sessionName = yourName,
                        onNameChange = { yourName = it },
                        platform = platform,
                        onPlatformChange = { platform = it },
                        duration = duration,
                        onDurationChange = { duration = it },
                        onStart = {
                            if (yourName.isNotBlank()) {
                                onStartTimer(yourName, platform.ifBlank { "multimango" }, duration)
                            }
                        },
                        taskNames = taskNames,
                    )
                }

                AnimatedVisibility(
                    visible = timerState.isRunning,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = timerState.sessionName,
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = timerState.platform,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(20.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            FilledTonalButton(
                                onClick = if (timerState.isPaused) onResume else onPause,
                                modifier = Modifier.weight(1f).height(52.dp),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Icon(
                                    if (timerState.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(if (timerState.isPaused) "Resume" else "Pause")
                            }
                            Button(
                                onClick = onStop,
                                modifier = Modifier.weight(1f).height(52.dp),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                )
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Stop")
                            }
                        }
                    }
                }

                Spacer(Modifier.height(28.dp))
                StatsRow(stats = stats)
            }
        }
    }
}

/** The signature element: a thick, warm-toned progress ring with a tabular countdown inside. */
@Composable
private fun TimerRing(timerState: TimerService.TimerState) {
    val progress = if (timerState.totalDuration > 0) {
        1f - (timerState.timeRemaining.toFloat() / timerState.totalDuration.toFloat())
    } else 0f

    Box(
        modifier = Modifier.size(232.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            progress = { 1f },
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surfaceVariant,
            strokeWidth = 10.dp,
            strokeCap = StrokeCap.Round
        )
        CircularProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.primary,
            strokeWidth = 10.dp,
            strokeCap = StrokeCap.Round,
            trackColor = Color.Transparent
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val minutes = timerState.timeRemaining / 60000
            val seconds = (timerState.timeRemaining % 60000) / 1000
            Text(
                text = if (timerState.isRunning || timerState.timeRemaining > 0)
                    String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
                else "00:00",
                style = MaterialTheme.typography.displayLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = if (timerState.isRunning && !timerState.isPaused)
                    MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = when {
                        timerState.isPaused -> "Paused"
                        timerState.isRunning -> "Tasking"
                        else -> "Ready"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (timerState.isRunning && !timerState.isPaused)
                        MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "${timerState.tasksCompleted} task${if (timerState.tasksCompleted == 1) "" else "s"} done",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionForm(
    sessionName: String,
    onNameChange: (String) -> Unit,
    platform: String,
    onPlatformChange: (String) -> Unit,
    duration: Int,
    onDurationChange: (Int) -> Unit,
    taskNames: List<String>,
    onStart: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        var expanded by remember { mutableStateOf(false) }

        // Auto-select the first available task name once the list loads, so
        // Start is valid immediately without requiring an explicit tap — only
        // runs while nothing's been picked yet or the prior pick disappeared
        // (e.g. it was removed in Settings while this screen was open).
        LaunchedEffect(taskNames) {
            if (taskNames.isNotEmpty() && sessionName !in taskNames) {
                onNameChange(taskNames.first())
            }
        }

        val isValidSelection = taskNames.any { it.equals(sessionName, ignoreCase = true) }

        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { if (taskNames.isNotEmpty()) expanded = !expanded }
        ) {
            OutlinedTextField(
                value = sessionName,
                onValueChange = { /* no-op — read-only, selection happens via dropdown items only */ },
                readOnly = true,
                label = { Text("Session name") },
                placeholder = { Text(if (taskNames.isEmpty()) "No task names yet — add one in Settings" else "") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) }
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                taskNames.forEach { name ->
                    DropdownMenuItem(
                        text = { Text(name) },
                        onClick = {
                            onNameChange(name)
                            expanded = false
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = platform,
            onValueChange = onPlatformChange,
            label = { Text("Platform") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))

        var durationText by remember { mutableStateOf(duration.toString()) }
        LaunchedEffect(durationText) {
            val parsed = durationText.toIntOrNull()
            if (parsed != null && parsed in 1..120) {
                onDurationChange(parsed)
            }
        }
        OutlinedTextField(
            value = durationText,
            onValueChange = { newText ->
                if (newText.isEmpty() || newText.all { it.isDigit() }) {
                    durationText = newText
                }
            },
            label = { Text("Interval (minutes)") },
            supportingText = { Text("Default from settings: $duration min") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(20.dp))

        Button(
            onClick = onStart,
            enabled = isValidSelection,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Start session", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun StatsRow(stats: SessionStats) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        StatCard(label = "Today", value = stats.todayTasks.toString(), subtitle = "tasks", modifier = Modifier.weight(1f))
        StatCard(label = "This week", value = stats.weekTasks.toString(), subtitle = "tasks", modifier = Modifier.weight(1f))
        StatCard(label = "All time", value = stats.totalTasks.toString(), subtitle = "tasks", modifier = Modifier.weight(1f))
    }
}

@Composable
private fun StatCard(label: String, value: String, subtitle: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(
            modifier = Modifier.padding(vertical = 16.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(2.dp))
            Text(text = label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}