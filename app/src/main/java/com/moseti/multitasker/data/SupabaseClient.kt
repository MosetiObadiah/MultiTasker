package com.moseti.multitasker.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString

class SupabaseClient(
    private val supabaseUrl: String,
    private val supabaseKey: String
) {
    private val client = HttpClient(CIO)
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun uploadSession(session: Session): Boolean {
        return try {
            val response = client.post("$supabaseUrl/rest/v1/sessions") {
                header("apikey", supabaseKey)
                header("Authorization", "Bearer $supabaseKey")
                header("Content-Type", "application/json")
                setBody(json.encodeToString(session))
            }
            response.status.value in 200..299
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun getSessions(userId: String): List<Session>? {
        return try {
            val response = client.post("$supabaseUrl/rest/v1/rpc/get_user_sessions") {
                header("apikey", supabaseKey)
                header("Authorization", "Bearer $supabaseKey")
                header("Content-Type", "application/json")
                setBody("""{"user_id": "$userId"}""")
            }
            json.decodeFromString(response.bodyAsText())
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}