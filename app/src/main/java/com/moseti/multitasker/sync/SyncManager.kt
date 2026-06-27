package com.moseti.multitasker.sync

import android.content.Context
import com.moseti.multitasker.data.AppDatabase
import com.moseti.multitasker.data.SessionRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

enum class SyncStatus { IDLE, SYNCING, SUCCESS, ERROR }

class SyncManager(private val context: Context) {

    // Provide a SupabaseClient for the repository
    private val supabaseClient = SupabaseClient(SupabaseConfig.SUPABASE_URL, SupabaseConfig.SUPABASE_ANON_KEY)
    private val repository = SessionRepository(context, supabaseClient)

    private val deviceId = SupabaseConfig.getDeviceId(context)

    private val _status = MutableStateFlow(SyncStatus.IDLE)
    val status: StateFlow<SyncStatus> = _status

    private val appScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
    )

    fun launchSync() {
        appScope.launch { syncNow() }
    }

    suspend fun syncNow(): Boolean {
        _status.value = SyncStatus.SYNCING
        // Reuse the same client (or create a new one – both fine)
        return try {
            val pushOk = pushLocalChanges(supabaseClient)
            val pullOk = pullRemoteChanges(supabaseClient)
            _status.value = if (pushOk && pullOk) SyncStatus.SUCCESS else SyncStatus.ERROR
            pushOk && pullOk
        } catch (e: Exception) {
            android.util.Log.e("SyncManager", "syncNow() threw", e)
            _status.value = SyncStatus.ERROR
            false
        }
    }

    private suspend fun pushLocalChanges(client: SupabaseClient): Boolean {
        val unsynced = repository.getUnsyncedSessions()
        val displayName = repository.getSettings().displayName
        var allOk = true
        for (session in unsynced) {
            val ok = client.upsertSession(session, deviceId, displayName)
            if (ok) {
                repository.markSynced(session.id)
            } else {
                allOk = false
            }
        }
        return allOk
    }

    private suspend fun pullRemoteChanges(client: SupabaseClient): Boolean {
        val remoteSessions = client.fetchSessions(deviceId) ?: return false
        val dao = AppDatabase.getInstance(context).sessionDao()
        for (remote in remoteSessions) {
            val local = dao.getSessionById(remote.id)
            if (local == null || remote.updatedAt > local.updatedAt) {
                dao.upsert(remote)
            }
        }
        return true
    }

    /** Fetches everyone's aggregated totals for the leaderboard screen. */
    suspend fun fetchLeaderboard(): List<com.moseti.multitasker.data.LeaderboardEntry>? {
        // We can still create a temporary client for this specific call or reuse the instance.
        // Reusing is fine because the client's close() is not called elsewhere.
        return try {
            supabaseClient.fetchLeaderboard(weekStartMillis())
        } catch (e: Exception) {
            android.util.Log.e("SyncManager", "fetchLeaderboard threw", e)
            null
        }
    }

    private fun weekStartMillis(): Long {
        val now = java.time.LocalDateTime.now()
        var weekStart = now.minusDays((now.dayOfWeek.value - 1).toLong())
            .withHour(8).withMinute(0).withSecond(0).withNano(0)
        if (now.isBefore(weekStart)) {
            weekStart = weekStart.minusWeeks(1)
        }
        return weekStart.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
}