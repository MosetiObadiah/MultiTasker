package com.moseti.multitasker.data

import kotlinx.serialization.Serializable
import java.time.LocalDateTime
import java.time.ZoneId

@Serializable
data class Session(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val platform: String = "MultiMango",
    val durationMinutes: Int = 8,
    val startTime: Long = System.currentTimeMillis(),
    val endTime: Long? = null,
    val status: SessionStatus = SessionStatus.ACTIVE,
    val tasksCompleted: Int = 0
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
data class SessionStats(
    val totalSessions: Int = 0,
    val totalTasks: Int = 0,
    val totalTimeMinutes: Long = 0,
    val dailyStats: Map<String, DailyStats> = emptyMap(),
    val weeklyStats: Map<String, WeeklyStats> = emptyMap()
)

@Serializable
data class DailyStats(
    val date: String,
    val sessions: Int = 0,
    val tasks: Int = 0,
    val totalMinutes: Long = 0
)

@Serializable
data class WeeklyStats(
    val weekStart: String,
    val sessions: Int = 0,
    val tasks: Int = 0,
    val totalMinutes: Long = 0
)

@Serializable
data class Settings(
    val defaultDurationMinutes: Int = 8,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val autoUploadToSupabase: Boolean = false
)