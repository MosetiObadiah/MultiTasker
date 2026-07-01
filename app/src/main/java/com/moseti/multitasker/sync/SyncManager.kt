package com.moseti.multitasker.sync

import android.content.Context
import com.moseti.multitasker.data.AppDatabase
import com.moseti.multitasker.data.SessionRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch


enum class SyncStatus { IDLE, SYNCING, SUCCESS, ERROR }
class SyncManager(private val context: Context) {

    private val supabaseClient = SupabaseClient(SupabaseConfig.SUPABASE_URL, SupabaseConfig.SUPABASE_ANON_KEY)
    private val repository = SessionRepository(context, supabaseClient)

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
        return try {
            val pushOk = pushLocalChanges()
            repository.syncTaskNames()
            val user = repository.getCurrentUser()
            val pullOk = if (user != null) pullRemoteChanges(user.id) else true
            _status.value = if (pushOk && pullOk) SyncStatus.SUCCESS else SyncStatus.ERROR
            pushOk && pullOk
        } catch (e: Exception) {
            android.util.Log.e("SyncManager", "syncNow() threw", e)
            _status.value = SyncStatus.ERROR
            false
        }
    }

    private suspend fun pushLocalChanges(): Boolean {
        val unsynced = repository.getUnsyncedSessions()
        val user = repository.getCurrentUser() ?: return true // nobody logged in, nothing to push
        var allOk = true
        for (session in unsynced) {
            val ok = supabaseClient.upsertSession(session, session.userId, user.displayName)
            if (ok) {
                repository.markSynced(session.id)
                if (!session.remoteCreated) repository.markRemoteCreated(session.id)
            } else {
                allOk = false
            }
        }
        return allOk
    }

    /** Pulls this user's sessions from Supabase, merging by updatedAt (last-write-wins). */
    private suspend fun pullRemoteChanges(userId: String): Boolean {
        val remoteSessions = supabaseClient.fetchSessionsForUser(userId) ?: return false
        val dao = AppDatabase.getInstance(context).sessionDao()
        for (remote in remoteSessions) {
            val local = dao.getSessionById(remote.id)
            if (local == null || remote.updatedAt > local.updatedAt) {
                dao.upsert(remote.copy(synced = true, remoteCreated = true))
            }
        }
        return true
    }


    suspend fun pullHistoryForUser(userId: String): Boolean {
        return try {
            repository.refreshTaskNamesFromRemote()
            pullRemoteChanges(userId)
        } catch (e: Exception) {
            android.util.Log.e("SyncManager", "pullHistoryForUser threw", e)
            false
        }
    }

    suspend fun fetchLeaderboard(): List<com.moseti.multitasker.data.LeaderboardEntry>? {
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