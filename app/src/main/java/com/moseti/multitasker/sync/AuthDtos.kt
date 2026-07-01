package com.moseti.multitasker.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class OwnerDto(
    val id: String,
    val name: String,
    @SerialName("team_code_hash") val teamCodeHash: String,
    val salt: String
)

@Serializable
data class UserDto(
    val id: String,
    @SerialName("owner_id") val ownerId: String,
    val username: String,
    @SerialName("password_hash") val passwordHash: String,
    val salt: String,
    @SerialName("display_name") val displayName: String
)

/** Body sent when registering — server fills id/created_at, but we still need to send a salt. */
@Serializable
data class NewUserDto(
    @SerialName("owner_id") val ownerId: String,
    val username: String,
    @SerialName("password_hash") val passwordHash: String,
    val salt: String,
    @SerialName("display_name") val displayName: String
)