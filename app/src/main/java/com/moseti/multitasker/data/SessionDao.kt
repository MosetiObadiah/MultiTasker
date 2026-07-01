package com.moseti.multitasker.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {

    // Flow makes the UI reactive automatically: Room emits a new list any time the
    // underlying table changes, so Compose recomposes without any manual StateFlow wiring.
    @Query("SELECT * FROM sessions ORDER BY startTime DESC")
    fun getAllSessions(): Flow<List<Session>>

    @Query("SELECT * FROM sessions WHERE id = :id LIMIT 1")
    suspend fun getSessionById(id: String): Session?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: Session)

    @Update
    suspend fun update(session: Session)

    @Query("SELECT * FROM sessions WHERE synced = 0")
    suspend fun getUnsyncedSessions(): List<Session>

    @Query("UPDATE sessions SET synced = 1 WHERE id = :id")
    suspend fun markSynced(id: String)

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM sessions WHERE startTime >= :since AND status = 'COMPLETED'")
    suspend fun getCompletedSince(since: Long): List<Session>

    @Query("SELECT * FROM sessions WHERE userId = :userId ORDER BY startTime DESC")
    fun getAllSessionsForUser(userId: String): Flow<List<Session>>

    @Query("UPDATE sessions SET remoteCreated = 1 WHERE id = :id")
    suspend fun markRemoteCreated(id: String)

    @Query("DELETE FROM sessions WHERE userId != :userId")
    suspend fun clearOtherUsersSessions(userId: String)
}