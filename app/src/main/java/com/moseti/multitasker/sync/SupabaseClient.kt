package com.moseti.multitasker.sync

import com.moseti.multitasker.data.Session
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/**
 * Thin wrapper around Supabase's auto-generated PostgREST API.
 *
 * No Supabase SDK needed — PostgREST exposes plain REST endpoints for every table,
 * so a normal Ktor HttpClient talking to /rest/v1/<table> is enough.
 */
class SupabaseClient(
    private val supabaseUrl: String,
    private val supabaseKey: String
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val client = HttpClient(CIO) {
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            requestTimeoutMillis = 15_000
            connectTimeoutMillis = 10_000
        }
    }

    /**
     * Upserts a session row. Uses the `Prefer: resolution=merge-duplicates` header so
     * re-syncing the same session id (e.g. after a task count changes) updates the row
     * instead of erroring on a primary-key conflict.
     */
    suspend fun upsertSession(session: Session, deviceId: String): Boolean {
        return try {
            val response = client.post("$supabaseUrl/rest/v1/sessions") {
                header("apikey", supabaseKey)
                header("Authorization", "Bearer $supabaseKey")
                header("Prefer", "resolution=merge-duplicates,return=minimal")
                contentType(ContentType.Application.Json)
                setBody(SupabaseSessionDto.fromSession(session, deviceId))
            }
            response.status.value in 200..299
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun fetchSessions(deviceId: String): List<Session>? {
        return try {
            val response = client.get("$supabaseUrl/rest/v1/sessions") {
                header("apikey", supabaseKey)
                header("Authorization", "Bearer $supabaseKey")
                url {
                    parameters.append("device_id", "eq.$deviceId")
                    parameters.append("order", "start_time.desc")
                }
            }
            val dtos = json.decodeFromString<List<SupabaseSessionDto>>(response.bodyAsText())
            dtos.map { it.toSession() }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun close() = client.close()
}

@kotlinx.serialization.Serializable
data class SupabaseSessionDto(
    val id: String,
    val device_id: String,
    val name: String,
    val platform: String,
    val duration_minutes: Int,
    val start_time: Long,
    val end_time: Long? = null,
    val status: String,
    val tasks_completed: Int,
    val updated_at: Long
) {
    fun toSession() = Session(
        id = id,
        name = name,
        platform = platform,
        durationMinutes = duration_minutes,
        startTime = start_time,
        endTime = end_time,
        status = com.moseti.multitasker.data.SessionStatus.valueOf(status),
        tasksCompleted = tasks_completed,
        synced = true,
        updatedAt = updated_at
    )

    companion object {
        fun fromSession(session: Session, deviceId: String) = SupabaseSessionDto(
            id = session.id,
            device_id = deviceId,
            name = session.name,
            platform = session.platform,
            duration_minutes = session.durationMinutes,
            start_time = session.startTime,
            end_time = session.endTime,
            status = session.status.name,
            tasks_completed = session.tasksCompleted,
            updated_at = session.updatedAt
        )
    }
}