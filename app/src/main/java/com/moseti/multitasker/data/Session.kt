package com.moseti.multitasker.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import java.time.LocalDateTime
import java.time.ZoneId

@Entity(tableName = "sessions")
@Serializable
data class Session(
    @PrimaryKey
    val id: String = java.util.UUID.randomUUID().toString(),
    val userId: String = "",
    val name: String,
    val platform: String = "multimango",
    val durationMinutes: Int = 8,
    val startTime: Long = System.currentTimeMillis(),
    val endTime: Long? = null,
    val status: SessionStatus = SessionStatus.ACTIVE,
    val tasksCompleted: Int = 0,
    val synced: Boolean = false,
    /** True once this row has been successfully upserted to Supabase at least once.
     *  Gates whether live task-completion syncs use a cheap PATCH (row exists) or
     *  fall back to leaving it dirty for the normal upsert-based sync (row doesn't
     *  exist yet — e.g. session was started offline). */
    val remoteCreated: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun getTotalTime(): Long = endTime?.let { it - startTime } ?: (System.currentTimeMillis() - startTime)

    /** Real elapsed minutes — what should ALWAYS be used for pay calculations,
     *  never durationMinutes, which is just the interval-length setting. */
    fun getElapsedMinutes(): Double = getTotalTime() / 60000.0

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
    val autoUploadToSupabase: Boolean = true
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
    val displayName: String,
    val sessionName: String,
    val tasksCompleted: Int,
    val elapsedMinutes: Double,     // renamed from durationMinutes — this IS real elapsed time now
    val startTime: Long,
    val status: SessionStatus
)

/** One row in the cross-friend leaderboard — aggregated from Supabase, not local Room. */
data class LeaderboardEntry(
    val displayName: String,
    val totalTasks: Int,
    val totalSessions: Int,
    val totalMinutes: Long,
    val weekTasks: Int
)