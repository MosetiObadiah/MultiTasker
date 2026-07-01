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
    private val userDao = AppDatabase.getInstance(context).userDao()
    private val taskNameDao = AppDatabase.getInstance(context).taskNameDao()
    /** Reactive, offline-first, single source of truth for the task picker + Settings list. */
    val taskNames: Flow<List<TaskName>> = taskNameDao.getActiveTaskNames()

    /** Emits this user's sessions only. Emits empty list if nobody's logged in yet. */
    fun sessionsForCurrentUser(userId: String): Flow<List<Session>> =
        dao.getAllSessionsForUser(userId)

    suspend fun saveSession(session: Session) = dao.upsert(session)

    suspend fun updateSession(session: Session) = dao.update(session)

    suspend fun getUnsyncedSessions(): List<Session> = dao.getUnsyncedSessions()

    suspend fun markSynced(id: String) = dao.markSynced(id)

    suspend fun markRemoteCreated(id: String) = dao.markRemoteCreated(id)

    suspend fun deleteSession(id: String) = dao.delete(id)

    suspend fun getCurrentUser(): User? = userDao.getCurrentUser()

    /** Computes daily/weekly/total stats. Week starts Monday 08:00, per the spec. */
    suspend fun getStats(userId: String): SessionStats {
        val sessions = sessionsForCurrentUser(userId).first()
        val completed = sessions.filter { it.status == SessionStatus.COMPLETED }

        val now = LocalDateTime.now()
        val today = now.toLocalDate()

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
            totalTimeMinutes = completed.sumOf { it.getElapsedMinutes() }.toLong(),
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
    }

    val settingsFlow: Flow<Settings> = context.dataStore.data.map { prefs ->
        Settings(
            defaultDurationMinutes = prefs[Keys.DURATION] ?: 8,
            soundEnabled = prefs[Keys.SOUND] ?: true,
            vibrationEnabled = prefs[Keys.VIBRATION] ?: true,
            autoUploadToSupabase = prefs[Keys.AUTO_UPLOAD] ?: true
        )
    }

    suspend fun saveSettings(settings: Settings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DURATION] = settings.defaultDurationMinutes
            prefs[Keys.SOUND] = settings.soundEnabled
            prefs[Keys.VIBRATION] = settings.vibrationEnabled
            prefs[Keys.AUTO_UPLOAD] = settings.autoUploadToSupabase
        }
    }

    suspend fun getSettings(): Settings = settingsFlow.first()

    suspend fun fetchAllSessionsFromSupabase(): List<SessionDetail> {
        val dtos = supabaseClient.fetchAllSessions() ?: emptyList()
        return dtos
            .filter { it.status == "COMPLETED" }
            .map { dto ->
                val elapsedMs = (dto.end_time ?: dto.start_time) - dto.start_time
                SessionDetail(
                    displayName = dto.display_name.ifBlank { "Unknown" },
                    sessionName = dto.name,
                    tasksCompleted = dto.tasks_completed,
                    elapsedMinutes = elapsedMs / 60000.0,
                    startTime = dto.start_time,
                    status = SessionStatus.valueOf(dto.status)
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

    suspend fun getSessionSnapshot(id: String): Session? = dao.getSessionById(id)

    /** Adds a task name: write locally first (works offline), try remote immediately. */
    suspend fun addTaskName(rawName: String) {
        val name = rawName.trim().uppercase()
        if (name.isBlank()) return
        taskNameDao.upsert(TaskName(name = name, synced = false))
        val ok = supabaseClient.addTaskName(name)
        if (ok) taskNameDao.markSynced(name)
        // if it fails (offline), the row stays synced=false — SyncWorker/manual sync
        // and the addTaskName retry path below pick it up later.
    }

    /** Removes a task name: hide locally immediately, defer the actual remote delete if offline. */
    suspend fun removeTaskName(name: String) {
        val ok = supabaseClient.removeTaskName(name)
        if (ok) {
            taskNameDao.deleteLocal(name)
        } else {
            taskNameDao.markPendingDelete(name)
        }
    }

    /** Called by SyncWorker/SyncManager: pushes any names added or removed while offline. */
    suspend fun syncTaskNames() {
        for (taskName in taskNameDao.getUnsyncedNew()) {
            if (supabaseClient.addTaskName(taskName.name)) {
                taskNameDao.markSynced(taskName.name)
            }
        }
        for (taskName in taskNameDao.getPendingDeletes()) {
            if (supabaseClient.removeTaskName(taskName.name)) {
                taskNameDao.deleteLocal(taskName.name)
            }
        }
    }

    /** Pulls the full shared list down — called on login and periodically by sync. */
    suspend fun refreshTaskNamesFromRemote() {
        val remoteNames = supabaseClient.fetchAllTaskNames() ?: return
        for (name in remoteNames) {
            taskNameDao.upsert(TaskName(name = name, synced = true))
        }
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