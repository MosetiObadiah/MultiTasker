package com.moseti.multitasker.data

import android.content.Context
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDateTime

class StorageHelper(private val context: Context) {
    private val sessionsFile = File(context.filesDir, "sessions.json")
    private val settingsFile = File(context.filesDir, "settings.json")
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    suspend fun saveSession(session: Session) {
        val sessions = getSessions().toMutableList()
        sessions.add(session)
        sessionsFile.writeText(json.encodeToString(sessions))
    }

    suspend fun getSessions(): List<Session> {
        return if (sessionsFile.exists()) {
            try {
                json.decodeFromString(sessionsFile.readText())
            } catch (e: Exception) {
                emptyList()
            }
        } else emptyList()
    }

    suspend fun saveSettings(settings: Settings) {
        settingsFile.writeText(json.encodeToString(settings))
    }

    suspend fun getSettings(): Settings {
        return if (settingsFile.exists()) {
            try {
                json.decodeFromString(settingsFile.readText())
            } catch (e: Exception) {
                Settings()
            }
        } else Settings()
    }

    fun getStats(sessions: List<Session>): SessionStats {
        val now = LocalDateTime.now()
        val weekStart = now.minusDays(now.dayOfWeek.value.toLong() - 1)
            .withHour(8).withMinute(0).withSecond(0)

        val today = now.toLocalDate()
        val todaySessions = sessions.filter {
            it.getDate().toLocalDate() == today && it.status == SessionStatus.COMPLETED
        }

        val weekSessions = sessions.filter {
            it.getDate().isAfter(weekStart) && it.status == SessionStatus.COMPLETED
        }

        return SessionStats(
            totalSessions = sessions.count { it.status == SessionStatus.COMPLETED },
            totalTasks = sessions.sumOf { it.tasksCompleted },
            totalTimeMinutes = sessions.sumOf { it.durationMinutes.toLong() },
            dailyStats = sessions.groupBy { it.getDate().toLocalDate().toString() }
                .mapValues { (date, list) ->
                    DailyStats(
                        date = date,
                        sessions = list.count { it.status == SessionStatus.COMPLETED },
                        tasks = list.sumOf { it.tasksCompleted },
                        totalMinutes = list.sumOf { it.durationMinutes.toLong() }
                    )
                },
            weeklyStats = sessions.groupBy {
                val date = it.getDate()
                date.minusDays(date.dayOfWeek.value.toLong() - 1)
                    .withHour(8)
                    .withMinute(0)
                    .withSecond(0)
                    .withNano(0)
                    .toString()
            }.mapValues { entry ->
                WeeklyStats(
                    weekStart = entry.key,
                    sessions = entry.value.count { it.status == SessionStatus.COMPLETED },
                    tasks = entry.value.sumOf { it.tasksCompleted },
                    totalMinutes = entry.value.sumOf { it.durationMinutes.toLong() }
                )
            }
        )
    }
}