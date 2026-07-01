package com.moseti.multitasker.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskNameDao {
    // Excludes rows pending deletion — they're "gone" from the user's perspective
    // even before the remote delete has actually synced.
    @Query("SELECT * FROM task_names WHERE pendingDelete = 0 ORDER BY name ASC")
    fun getActiveTaskNames(): Flow<List<TaskName>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(taskName: TaskName)

    @Query("SELECT * FROM task_names WHERE synced = 0 AND pendingDelete = 0")
    suspend fun getUnsyncedNew(): List<TaskName>

    @Query("SELECT * FROM task_names WHERE pendingDelete = 1")
    suspend fun getPendingDeletes(): List<TaskName>

    @Query("UPDATE task_names SET synced = 1 WHERE name = :name")
    suspend fun markSynced(name: String)

    @Query("UPDATE task_names SET pendingDelete = 1 WHERE name = :name")
    suspend fun markPendingDelete(name: String)

    @Query("DELETE FROM task_names WHERE name = :name")
    suspend fun deleteLocal(name: String)

    @Query("DELETE FROM task_names")
    suspend fun clearAll()
}