package com.moseti.multitasker.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Cached copy of the logged-in user's identity, mirroring the Supabase `users` row.
 * Only ever holds ONE row in practice (the currently logged-in account on this device) —
 * see AuthRepository for how it's read/written.
 */
@Entity(tableName = "users")
data class User(
    @PrimaryKey
    val id: String,
    val ownerId: String,
    val username: String,
    val displayName: String
)