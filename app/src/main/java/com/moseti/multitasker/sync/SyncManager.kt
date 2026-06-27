package com.moseti.multitasker.sync

import android.content.Context
import com.moseti.multitasker.data.AppDatabase
import com.moseti.multitasker.data.SessionRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

enum class SyncStatus { IDLE, SYNCING, SUCCESS, ERROR }

/**
 * Orchestrates two-way sync between Room and Supabase.
 *
 * Push: any local session not yet marked `synced` gets upserted to Supabase.
 * Pull: remote sessions for this device get upserted into Room (REPLACE strategy),
 *       which is what lets a session edited on Device A show up correctly on Device B.
 *
 * This is "last write wins" via `updatedAt` rather than true conflict resolution —
 * fine for a single-user, single-active-session app like this one.
 */
class SyncManager(private val context: Context) {

    private val repository = SessionRepository(context)
    private val deviceId = SupabaseConfig.getDeviceId(context)

    private val _status = MutableStateFlow(SyncStatus.IDLE)
    val status: StateFlow<SyncStatus> = _status

    // A scope that lives as long as the process, NOT tied to any screen/composable.
    // Using rememberCoroutineScope() in a screen and launching sync from it is the
    // bug that caused "Job was cancelled" — navigating away cancels that scope's
    // children mid-flight. This scope only dies if the whole process dies, so a
    // user backing out of History no longer kills an in-flight sync.
    private val appScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
    )

    /** Fire-and-forget sync that survives navigation/screen changes. Prefer this over
     *  calling syncNow() directly from a UI coroutine scope. */
    fun launchSync() {
        appScope.launch { syncNow() }
    }

    suspend fun syncNow(): Boolean {
        _status.value = SyncStatus.SYNCING
        android.util.Log.d("SyncManager", "syncNow() starting, url=${SupabaseConfig.SUPABASE_URL}, deviceId=$deviceId")
        val client = SupabaseClient(SupabaseConfig.SUPABASE_URL, SupabaseConfig.SUPABASE_ANON_KEY)

        return try {
            val pushOk = pushLocalChanges(client)
            val pullOk = pullRemoteChanges(client)
            android.util.Log.d("SyncManager", "syncNow() finished: pushOk=$pushOk pullOk=$pullOk")
            _status.value = if (pushOk && pullOk) SyncStatus.SUCCESS else SyncStatus.ERROR
            pushOk && pullOk
        } catch (e: Exception) {
            android.util.Log.e("SyncManager", "syncNow() threw", e)
            _status.value = SyncStatus.ERROR
            false
        } finally {
            client.close()
        }
    }

    private suspend fun pushLocalChanges(client: SupabaseClient): Boolean {
        val unsynced = repository.getUnsyncedSessions()
        val displayName = repository.getSettings().displayName
        android.util.Log.d("SyncManager", "pushLocalChanges: ${unsynced.size} unsynced session(s), displayName='$displayName'")
        var allOk = true
        for (session in unsynced) {
            val ok = client.upsertSession(session, deviceId, displayName)
            android.util.Log.d("SyncManager", "upsert session id=${session.id} name=${session.name} -> ok=$ok")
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
            // Only overwrite if remote is newer — avoids clobbering an in-progress local edit.
            if (local == null || remote.updatedAt > local.updatedAt) {
                dao.upsert(remote)
            }
        }
        return true
    }

    /** Fetches everyone's aggregated totals for the leaderboard screen. */
    suspend fun fetchLeaderboard(): List<com.moseti.multitasker.data.LeaderboardEntry>? {
        val client = SupabaseClient(SupabaseConfig.SUPABASE_URL, SupabaseConfig.SUPABASE_ANON_KEY)
        return try {
            client.fetchLeaderboard(weekStartMillis())
        } finally {
            client.close()
        }
    }

    /** Monday 08:00 of the current week, in epoch millis — same rule used in SessionRepository. */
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