package com.moseti.multitasker.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Room entity for a work session.
 *
 * `synced` tracks whether this row has been pushed to Supabase yet — this is what makes
 * cloud sync resumable/idempotent instead of re-uploading everything every time.
 */
@Entity(tableName = "sessions")
@Serializable
data class Session(
    @PrimaryKey
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val platform: String = "multimango",
    val durationMinutes: Int = 8,
    val startTime: Long = System.currentTimeMillis(),
    val endTime: Long? = null,
    val status: SessionStatus = SessionStatus.ACTIVE,
    val tasksCompleted: Int = 0,
    val synced: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun getTotalTime(): Long = endTime?.let { it - startTime } ?: 0L

    fun getDate(): LocalDateTime = LocalDateTime.ofInstant(
        java.time.Instant.ofEpochMilli(startTime),
        ZoneId.systemDefault()
    )
}

@Serializable
enum class SessionStatus {
    ACTIVE, COMPLETED, CANCELLED
}

@Serializable
data class Settings(
    val defaultDurationMinutes: Int = 8,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val autoUploadToSupabase: Boolean = true,
    val displayName: String = "",
    val taskNames: List<String> = emptyList()
)

data class SessionStats(
    val totalSessions: Int = 0,
    val totalTasks: Int = 0,
    val totalTimeMinutes: Long = 0,
    val todaySessions: Int = 0,
    val todayTasks: Int = 0,
    val weekSessions: Int = 0,
    val weekTasks: Int = 0
)

data class SessionDetail(
    val displayName: String,       // who did the session
    val sessionName: String,       // e.g. "Text 2 Image Compare"
    val tasksCompleted: Int,       // tasks finished in that session
    val durationMinutes: Long,     // actual length of the session in minutes
    val startTime: Long            // epoch millis, for sorting
)

/** One row in the cross-friend leaderboard — aggregated from Supabase, not local Room. */
data class LeaderboardEntry(
    val displayName: String,
    val totalTasks: Int,
    val totalSessions: Int,
    val totalMinutes: Long,
    val weekTasks: Int
)