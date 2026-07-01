package com.moseti.multitasker.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.moseti.multitasker.auth.PasswordHasher
import com.moseti.multitasker.sync.NewUserDto
import com.moseti.multitasker.sync.SupabaseClient
import kotlinx.coroutines.flow.first

sealed class LoginResult {
    data class Success(val user: User) : LoginResult()
    data class WrongPassword(val username: String) : LoginResult()
    data class UnknownUsername(val username: String, val ownerId: String) : LoginResult()
    object InvalidTeamCode : LoginResult()
    data class NetworkError(val message: String) : LoginResult()
}

private val Context.authDataStore by preferencesDataStore(name = "auth")

class AuthRepository(
    private val context: Context,
    private val supabaseClient: SupabaseClient
) {
    private val userDao = AppDatabase.getInstance(context).userDao()
    private val sessionDao = AppDatabase.getInstance(context).sessionDao()

    private object Keys {
        val OWNER_ID = stringPreferencesKey("owner_id")
    }

    /** Step 1: try the code against every team. Returns the matching ownerId, or null. */
    suspend fun verifyTeam(teamCode: String): String? {
        val owners = supabaseClient.findAllOwners()
        return owners.firstOrNull { owner ->
            PasswordHasher.hash(owner.salt, teamCode) == owner.teamCodeHash
        }?.id
    }

    /**
     * Step 2: attempt login for a username under a known-good ownerId.
     * Does NOT auto-create — caller decides whether to call register() based on
     * LoginResult.UnknownUsername, per the "only offer create if username never seen" rule.
     */
    suspend fun attemptLogin(ownerId: String, username: String, password: String): LoginResult {
        val remoteUser = try {
            supabaseClient.findUserByUsername(ownerId, username)
        } catch (e: Exception) {
            return LoginResult.NetworkError(e.message ?: "network error")
        } ?: return LoginResult.UnknownUsername(username, ownerId)

        val hash = PasswordHasher.hash(remoteUser.salt, password)
        if (hash != remoteUser.passwordHash) {
            return LoginResult.WrongPassword(username)
        }

        val user = User(
            id = remoteUser.id,
            ownerId = remoteUser.ownerId,
            username = remoteUser.username,
            displayName = remoteUser.displayName
        )
        completeLogin(user)
        return LoginResult.Success(user)
    }

    /** Called when UnknownUsername was returned and the user confirmed "yes, create it." */
    suspend fun register(ownerId: String, username: String, password: String): LoginResult {
        val salt = java.util.UUID.randomUUID().toString().replace("-", "")
        val hash = PasswordHasher.hash(salt, password)
        val created = supabaseClient.createUser(
            NewUserDto(
                ownerId = ownerId,
                username = username,
                passwordHash = hash,
                salt = salt,
                displayName = username
            )
        ) ?: return LoginResult.NetworkError("could not create account")

        val user = User(
            id = created.id,
            ownerId = created.ownerId,
            username = created.username,
            displayName = created.displayName
        )
        completeLogin(user)
        return LoginResult.Success(user)
    }

    /** Shared finish-up: clear any other user's local data, cache this user, persist ownerId. */
    private suspend fun completeLogin(user: User) {
        sessionDao.clearOtherUsersSessions(user.id)
        userDao.clear()
        userDao.upsert(user)
        context.authDataStore.edit { it[Keys.OWNER_ID] = user.ownerId }
    }

    suspend fun getCurrentUser(): User? = userDao.getCurrentUser()

    suspend fun logout(syncManager: com.moseti.multitasker.sync.SyncManager) {
        try {
            syncManager.syncNow()
        } catch (e: Exception) {
            // best-effort — don't block logout on a failed sync
        }
        userDao.clear()
        context.authDataStore.edit { it.remove(Keys.OWNER_ID) }
    }
}