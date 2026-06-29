package com.moseti.multitasker.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.moseti.multitasker.sync.SupabaseClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.LocalDateTime

private val Context.dataStore by preferencesDataStore(name = "settings")

/**
 * Single source of truth for sessions + settings. Activities/Composables/Service all
 * go through this instead of touching Room or DataStore directly.
 */
class SessionRepository(
    private val context: Context,
    private val supabaseClient: SupabaseClient
) {

    private val dao = AppDatabase.getInstance(context).sessionDao()

    // ---- Sessions ----

    val allSessions: Flow<List<Session>> = dao.getAllSessions()

    suspend fun saveSession(session: Session) = dao.upsert(session)

    suspend fun updateSession(session: Session) = dao.update(session)

    suspend fun getUnsyncedSessions(): List<Session> = dao.getUnsyncedSessions()

    suspend fun markSynced(id: String) = dao.markSynced(id)

    suspend fun deleteSession(id: String) = dao.delete(id)

    /** Computes daily/weekly/total stats. Week starts Monday 08:00, per the spec. */
    suspend fun getStats(): SessionStats {
        val sessions = allSessions.first()
        val completed = sessions.filter { it.status == SessionStatus.COMPLETED }

        val now = LocalDateTime.now()
        val today = now.toLocalDate()

        // Monday 08:00 of the current week. If "now" is before Monday 08:00, the
        // relevant week-start is still last Monday 08:00 (the week isn't over yet).
        var weekStart = now.minusDays((now.dayOfWeek.value - 1).toLong())
            .withHour(8).withMinute(0).withSecond(0).withNano(0)
        if (now.isBefore(weekStart)) {
            weekStart = weekStart.minusWeeks(1)
        }

        val todaySessions = completed.filter { it.getDate().toLocalDate() == today }
        val weekSessions = completed.filter { !it.getDate().isBefore(weekStart) }

        return SessionStats(
            totalSessions = completed.size,
            totalTasks = completed.sumOf { it.tasksCompleted },
            totalTimeMinutes = completed.sumOf { it.durationMinutes.toLong() },
            todaySessions = todaySessions.size,
            todayTasks = todaySessions.sumOf { it.tasksCompleted },
            weekSessions = weekSessions.size,
            weekTasks = weekSessions.sumOf { it.tasksCompleted }
        )
    }

    // ---- Settings (DataStore replaces the old settings.json) ----

    private object Keys {
        val DURATION = intPreferencesKey("default_duration_minutes")
        val SOUND = booleanPreferencesKey("sound_enabled")
        val VIBRATION = booleanPreferencesKey("vibration_enabled")
        val AUTO_UPLOAD = booleanPreferencesKey("auto_upload_to_supabase")
        val DISPLAY_NAME = stringPreferencesKey("display_name")

        val TASK_NAMES = stringPreferencesKey("task_names")
    }

    val settingsFlow: Flow<Settings> = context.dataStore.data.map { prefs ->
        val raw = prefs[Keys.TASK_NAMES] ?: ""
        val taskNames = if (raw.isBlank()) emptyList() else raw.split(",").map { it.trim().uppercase() }
        Settings(
            defaultDurationMinutes = prefs[Keys.DURATION] ?: 8,
            soundEnabled = prefs[Keys.SOUND] ?: true,
            vibrationEnabled = prefs[Keys.VIBRATION] ?: true,
            autoUploadToSupabase = prefs[Keys.AUTO_UPLOAD] ?: true,
            displayName = prefs[Keys.DISPLAY_NAME] ?: "",
            taskNames = taskNames
        )
    }

    suspend fun saveSettings(settings: Settings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DURATION] = settings.defaultDurationMinutes
            prefs[Keys.SOUND] = settings.soundEnabled
            prefs[Keys.VIBRATION] = settings.vibrationEnabled
            prefs[Keys.AUTO_UPLOAD] = settings.autoUploadToSupabase
            prefs[Keys.DISPLAY_NAME] = settings.displayName
            prefs[Keys.TASK_NAMES] = settings.taskNames.joinToString(",") { it.uppercase() }
        }
    }

    suspend fun getSettings(): Settings = settingsFlow.first()

    suspend fun fetchAllSessionsFromSupabase(): List<SessionDetail> {
        val dtos = supabaseClient.fetchAllSessions() ?: emptyList()
        return dtos.map { dto ->
            SessionDetail(
                displayName = dto.display_name.ifBlank { "Unknown" },
                sessionName = dto.name,
                tasksCompleted = dto.tasks_completed,
                durationMinutes = dto.duration_minutes.toLong(),
                startTime = dto.start_time
            )
        }
    }

    suspend fun fetchGlobalTaskNames(): List<String> {
        return supabaseClient.fetchAllTaskNames() ?: emptyList()
    }

    suspend fun addGlobalTaskName(name: String): Boolean {
        return supabaseClient.addTaskName(name)
    }

    suspend fun removeGlobalTaskName(name: String): Boolean {
        return supabaseClient.removeTaskName(name)
    }
}
@Serializable
data class SupabaseSession(
    @SerialName("id")
    val id: String,

    @SerialName("device_id")
    val deviceId: String,

    @SerialName("name")
    val name: String,

    @SerialName("platform")
    val platform: String,

    @SerialName("duration_minutes")
    val durationMinutes: Int,

    @SerialName("start_time")
    val startTime: Long,

    @SerialName("end_time")
    val endTime: Long?, // Correctly marked as nullable

    @SerialName("status")
    val status: String,

    @SerialName("tasks_completed")
    val tasksCompleted: Int,

    @SerialName("updated_at")
    val updatedAt: Long,

    @SerialName("display_name")
    val displayName: String? // Correctly marked as nullable
)