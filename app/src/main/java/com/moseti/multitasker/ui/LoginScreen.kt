package com.moseti.multitasker.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.moseti.multitasker.data.AuthRepository
import com.moseti.multitasker.data.LoginResult
import kotlinx.coroutines.launch

/**
 * Single-page progressive login flow:
 * 1. Team code field. On submit, verifies against Supabase.
 * 2. Once verified, username/password fields appear below.
 * 3. On submit: existing user -> login. Unknown username -> confirm-to-create prompt.
 */
@Composable
fun LoginScreen(
    authRepository: AuthRepository,
    onLoginSuccess: () -> Unit
) {
    val scope = rememberCoroutineScope()

    var teamCode by remember { mutableStateOf("") }
    var ownerId by remember { mutableStateOf<String?>(null) }
    var teamCheckInProgress by remember { mutableStateOf(false) }
    var teamError by remember { mutableStateOf<String?>(null) }

    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var loginInProgress by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf<String?>(null) }

    // When attemptLogin reports UnknownUsername, we surface a confirm-to-create step
    // instead of silently registering — avoids the typo-creates-empty-account problem.
    var pendingNewUsername by remember { mutableStateOf<String?>(null) }
    var creatingAccount by remember { mutableStateOf(false) }

    fun verifyTeamCode() {
        if (teamCode.isBlank()) return
        teamCheckInProgress = true
        teamError = null
        scope.launch {
            val result = authRepository.verifyTeam(teamCode.trim())
            teamCheckInProgress = false
            if (result == null) {
                teamError = "That team code wasn't recognized."
            } else {
                ownerId = result
            }
        }
    }

    fun submitLogin() {
        val oid = ownerId ?: return
        if (username.isBlank() || password.isBlank()) return
        loginInProgress = true
        loginError = null
        scope.launch {
            when (val result = authRepository.attemptLogin(oid, username.trim(), password)) {
                is LoginResult.Success -> {
                    loginInProgress = false
                    onLoginSuccess()
                }
                is LoginResult.WrongPassword -> {
                    loginInProgress = false
                    loginError = "Wrong password for '${result.username}'."
                }
                is LoginResult.UnknownUsername -> {
                    loginInProgress = false
                    pendingNewUsername = result.username
                }
                is LoginResult.NetworkError -> {
                    loginInProgress = false
                    loginError = "Couldn't reach the server. Check your connection and try again."
                }
                is LoginResult.InvalidTeamCode -> {
                    // Shouldn't happen here (we already verified), but handle defensively.
                    loginInProgress = false
                    loginError = "Session expired — re-enter your team code."
                    ownerId = null
                }
            }
        }
    }

    fun confirmCreateAccount() {
        val oid = ownerId ?: return
        val uname = pendingNewUsername ?: return
        creatingAccount = true
        scope.launch {
            when (val result = authRepository.register(oid, uname, password)) {
                is LoginResult.Success -> {
                    creatingAccount = false
                    pendingNewUsername = null
                    onLoginSuccess()
                }
                else -> {
                    creatingAccount = false
                    loginError = "Couldn't create the account. Try again."
                    pendingNewUsername = null
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("MultiTasker", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            "Sign in to track your sessions",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(32.dp))

        // ---- Step 1: team code ----
        OutlinedTextField(
            value = teamCode,
            onValueChange = { teamCode = it; teamError = null },
            label = { Text("Team code") },
            singleLine = true,
            enabled = ownerId == null,
            visualTransformation = PasswordVisualTransformation(),
            trailingIcon = {
                if (ownerId != null) {
                    Icon(Icons.Default.CheckCircle, contentDescription = "Verified", tint = MaterialTheme.colorScheme.secondary)
                }
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        teamError?.let {
            Spacer(Modifier.height(4.dp))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        if (ownerId == null) {
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = ::verifyTeamCode,
                enabled = teamCode.isNotBlank() && !teamCheckInProgress,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (teamCheckInProgress) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Text("Continue")
                }
            }
        }

        // ---- Step 2: username/password (only once team verified) ----
        if (ownerId != null && pendingNewUsername == null) {
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                value = username,
                onValueChange = { username = it; loginError = null },
                label = { Text("Username") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it; loginError = null },
                label = { Text("Password") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            loginError?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = ::submitLogin,
                enabled = username.isNotBlank() && password.isNotBlank() && !loginInProgress,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (loginInProgress) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Text("Log in")
                }
            }
        }

        // ---- Step 3: confirm-to-create, only when username genuinely never seen ----
        pendingNewUsername?.let { uname ->
            Spacer(Modifier.height(20.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "No account found for \"$uname\" on this team.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Create a new account with this username and password?",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { pendingNewUsername = null }) {
                            Text("Cancel")
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = ::confirmCreateAccount, enabled = !creatingAccount) {
                            if (creatingAccount) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Create account")
                            }
                        }
                    }
                }
            }
        }
    }
}