package com.moseti.multitasker.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.moseti.multitasker.data.SessionDetail
import com.moseti.multitasker.data.SessionStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// ---- Constants ----
private const val HOURLY_RATE = 17.0

private fun calculateEarnings(elapsedMinutes: Double): Double =
    elapsedMinutes * (HOURLY_RATE / 60.0)
private val dateFormatter = DateTimeFormatter.ofPattern("MMM d, HH:mm").withZone(ZoneId.systemDefault())

// ---- Helpers ----
private fun formatMoney(amount: Double): String =
    "$${String.format(Locale.ROOT, "%.2f", amount)}"

private fun calculateEarnings(minutes: Long): Double =
    minutes.toDouble() * (HOURLY_RATE / 60.0)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeaderboardPage(
    sessions: List<SessionDetail>,
    isLoading: Boolean,
    currentUserName: String,
    onBack: () -> Unit,
    onRefresh: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { onRefresh() }

    // Hard gate: regardless of what onRefresh() or the caller supplies, only
    // COMPLETED sessions are ever allowed to flow into earnings/task math below.
    // This is intentionally redundant with the server-side and repository-level
    // filters — money calculations should never depend on a single point of failure.
    val completedSessions = remember(sessions) { sessions.filter { it.status == SessionStatus.COMPLETED } }

    val filteredSessions = remember(completedSessions, searchQuery) {
        if (searchQuery.isBlank()) completedSessions
        else completedSessions.filter { it.displayName.contains(searchQuery, ignoreCase = true) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Task Log", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh, enabled = !isLoading) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        Box(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            when {
                // Initial load: full‑screen spinner
                isLoading && completedSessions.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                completedSessions.isEmpty() -> {
                    EmptyState(
                        icon = Icons.Filled.Group,
                        title = "No completed sessions yet",
                        subtitle = "Finish a session and sync to see it here"
                    )
                }

                // Data available
                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp)
                    ) {
                        // Search field
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Filter by name...") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                        )

                        // No matches after filtering
                        if (filteredSessions.isEmpty()) {
                            EmptyState(icon = null, title = "No matching sessions", subtitle = "Try a different name")
                        } else {
                            // Scrollable session list + summary
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(bottom = 24.dp)
                            ) {
                                item { SummarySection(completedSessions, completedSessions, filteredSessions, currentUserName, searchQuery) }
                                itemsIndexed(filteredSessions) { index, session ->
                                    SessionRow(
                                        index = index + 1,
                                        session = session,
                                        isCurrentUser = session.displayName.equals(currentUserName, ignoreCase = true)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---- Empty state helper ----
@Composable
private fun EmptyState(icon: androidx.compose.ui.graphics.vector.ImageVector?, title: String, subtitle: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            icon?.let {
                Icon(it, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
            }
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---- Single session row ----
@Composable
private fun SessionRow(
    index: Int,
    session: SessionDetail,
    isCurrentUser: Boolean
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isCurrentUser) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RankBadge(rank = index)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.displayName + if (isCurrentUser) " (you)" else "",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = session.sessionName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${dateFormatter.format(Instant.ofEpochMilli(session.startTime))} · ${"%.0f".format(session.elapsedMinutes)} min",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${session.tasksCompleted} task${if (session.tasksCompleted == 1) "" else "s"}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = formatMoney(calculateEarnings(session.elapsedMinutes)),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "earned",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ---- Summary card logic ----
@Composable
private fun SummarySection(
    allSessions: List<SessionDetail>,
    completedSessions: List<SessionDetail>,
    filteredSessions: List<SessionDetail>,
    currentUserName: String,
    searchQuery: String
) {
    // Your total (all your completed sessions, not just the filtered/searched view)
    val filteredEarnings = filteredSessions.sumOf { calculateEarnings(it.elapsedMinutes) }

    val yourEarnings = allSessions
        .filter { it.displayName.equals(currentUserName, ignoreCase = true) }
        .sumOf { calculateEarnings(it.elapsedMinutes) }
        .takeIf { it > 0.0 }

    // Searched user total (only if query matches exactly one distinct person and not you)
    val searchedUserName = if (searchQuery.isNotBlank()) {
        val distinct = filteredSessions.map { it.displayName }.distinct()
        if (distinct.size == 1 && !distinct.first().equals(currentUserName, ignoreCase = true)) distinct.first()
        else null
    } else null

    val searchedEarnings = searchedUserName?.let { name ->
        filteredSessions
            .filter { it.displayName.equals(name, ignoreCase = true) }
            .sumOf { calculateEarnings(it.elapsedMinutes) }
    }

    // Grand total
    val accountTotal = completedSessions.sumOf { calculateEarnings(it.elapsedMinutes) }

    SummaryCard(
        yourEarnings = yourEarnings,
        searchedEarnings = searchedEarnings,
        searchedUserName = searchedUserName,
        accountTotal = accountTotal
    )
}

// ---- Summary card UI ----
@Composable
private fun SummaryCard(
    yourEarnings: Double?,
    searchedEarnings: Double?,
    searchedUserName: String?,
    accountTotal: Double
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Earnings Summary", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))

            if (yourEarnings != null) {
                SummaryRow(label = "Your earnings", amount = yourEarnings)
            }

            if (searchedEarnings != null && searchedUserName != null) {
                Spacer(Modifier.height(4.dp))
                SummaryRow(label = "$searchedUserName’s earnings", amount = searchedEarnings)
            }

            Spacer(Modifier.height(8.dp))
            HorizontalDivider(Modifier, DividerDefaults.Thickness, DividerDefaults.color)
            Spacer(Modifier.height(8.dp))
            SummaryRow(
                label = "Total account money",
                amount = accountTotal,
                isBold = true,
                amountColor = MaterialTheme.colorScheme.primary
            )
        }
    }
}

// ---- Row inside summary ----
@Composable
private fun SummaryRow(
    label: String,
    amount: Double,
    isBold: Boolean = false,
    amountColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal
        )
        Text(
            text = formatMoney(amount),
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.SemiBold,
            color = amountColor
        )
    }
}

// ---- Rank badge (order in the list) ----
@Composable
private fun RankBadge(rank: Int) {
    val (bg, fg) = when (rank) {
        1 -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.surface to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        if (rank == 1) {
            Icon(
                Icons.Filled.EmojiEvents,
                contentDescription = "1st place",
                tint = fg,
                modifier = Modifier.size(18.dp)
            )
        } else {
            Text(rank.toString(), color = fg, fontWeight = FontWeight.Bold)
        }
    }
}