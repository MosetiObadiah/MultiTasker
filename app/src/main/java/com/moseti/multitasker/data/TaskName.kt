package com.moseti.multitasker.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Local mirror of the shared Supabase `task_names` table — single source of truth
 * for the task picker on Home and the management list in Settings. `synced` follows
 * the same dirty-flag pattern as Session: write locally first, sync opportunistically,
 * fall back to SyncWorker/reconnect if offline.
 */
@Entity(tableName = "task_names")
data class TaskName(
    @PrimaryKey
    val name: String,
    val synced: Boolean = false,
    /** True once we know this name exists remotely — mirrors Session.remoteCreated,
     *  so a failed remote delete doesn't get silently retried against a row that's
     *  already gone, and so we know whether a pending delete needs special handling. */
    val pendingDelete: Boolean = false
)