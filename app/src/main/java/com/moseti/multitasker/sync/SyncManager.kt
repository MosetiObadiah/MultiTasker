package com.moseti.multitasker.sync

import android.content.Context
import com.moseti.multitasker.data.AppDatabase
import com.moseti.multitasker.data.SessionRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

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

    suspend fun syncNow(): Boolean {
        _status.value = SyncStatus.SYNCING
        val client = SupabaseClient(SupabaseConfig.SUPABASE_URL, SupabaseConfig.SUPABASE_ANON_KEY)

        return try {
            val pushOk = pushLocalChanges(client)
            val pullOk = pullRemoteChanges(client)
            _status.value = if (pushOk && pullOk) SyncStatus.SUCCESS else SyncStatus.ERROR
            pushOk && pullOk
        } catch (e: Exception) {
            e.printStackTrace()
            _status.value = SyncStatus.ERROR
            false
        } finally {
            client.close()
        }
    }

    private suspend fun pushLocalChanges(client: SupabaseClient): Boolean {
        val unsynced = repository.getUnsyncedSessions()
        var allOk = true
        for (session in unsynced) {
            val ok = client.upsertSession(session, deviceId)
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
}