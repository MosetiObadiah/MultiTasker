package com.moseti.multitasker.auth

import java.security.MessageDigest

/** Matches the SQL-side scheme exactly: encode(digest(salt || input, 'sha256'), 'hex') */
object PasswordHasher {
    fun hash(salt: String, input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest((salt + input).toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}