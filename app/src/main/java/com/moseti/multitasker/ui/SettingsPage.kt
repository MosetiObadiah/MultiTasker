package com.moseti.multitasker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.moseti.multitasker.data.SessionRepository
import com.moseti.multitasker.data.Settings
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPage(
    initialSettings: Settings,
    repository: SessionRepository,
    onSave: (Settings) -> Unit,
    onBack: () -> Unit
) {
    var settings by remember(initialSettings) { mutableStateOf(initialSettings) }
    var durationText by remember(initialSettings) {
        mutableStateOf(initialSettings.defaultDurationMinutes.toString())
    }
    var newTaskName by remember { mutableStateOf("") }
    var globalTaskNames by remember { mutableStateOf<List<String>>(emptyList()) }
    var isLoadingTasks by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        isLoadingTasks = true
        globalTaskNames = repository.fetchGlobalTaskNames()
        isLoadingTasks = false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            SectionLabel("Your name")
            OutlinedTextField(
                value = settings.displayName,
                onValueChange = { settings = settings.copy(displayName = it) },
                label = { Text("Display name") },
                placeholder = { Text("Shown on the leaderboard") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(20.dp))
            SectionLabel("Timer")
            OutlinedTextField(
                value = durationText,
                onValueChange = {
                    durationText = it
                    it.toIntOrNull()?.coerceIn(1, 120)?.let { v ->
                        settings = settings.copy(defaultDurationMinutes = v)
                    }
                },
                label = { Text("Default interval (minutes)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(20.dp))
            SectionLabel("Task names (synced across all users)")
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newTaskName,
                    onValueChange = { newTaskName = it },
                    label = { Text("New task name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        val name = newTaskName.trim().uppercase()
                        if (name.isNotBlank()) {
                            scope.launch {
                                repository.addGlobalTaskName(name)
                                globalTaskNames = repository.fetchGlobalTaskNames()
                                newTaskName = ""
                            }
                        }
                    },
                    enabled = newTaskName.isNotBlank()
                ) {
                    Text("Add")
                }
            }
            Spacer(Modifier.height(8.dp))
            if (isLoadingTasks) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
            } else if (globalTaskNames.isNotEmpty()) {
                Column {
                    globalTaskNames.forEach { name ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                IconButton(onClick = {
                                    scope.launch {
                                        repository.removeGlobalTaskName(name)
                                        globalTaskNames = repository.fetchGlobalTaskNames()
                                    }
                                }) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove $name")
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            SectionLabel("Notifications")
            SettingsToggleRow(
                title = "Sound",
                subtitle = "Play a sound when a task completes",
                checked = settings.soundEnabled,
                onCheckedChange = { settings = settings.copy(soundEnabled = it) }
            )
            SettingsToggleRow(
                title = "Vibration",
                subtitle = "Vibrate when a task completes",
                checked = settings.vibrationEnabled,
                onCheckedChange = { settings = settings.copy(vibrationEnabled = it) }
            )

            Spacer(Modifier.height(20.dp))
            SectionLabel("Cloud sync")
            SettingsToggleRow(
                title = "Auto-sync to Supabase",
                subtitle = "Upload each completed session automatically",
                checked = settings.autoUploadToSupabase,
                onCheckedChange = { settings = settings.copy(autoUploadToSupabase = it) }
            )

            Spacer(Modifier.height(28.dp))
            Button(
                onClick = { onSave(settings) },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text("Save settings", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}