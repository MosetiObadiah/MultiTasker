package com.moseti.multitasker.sync

import com.moseti.multitasker.data.Session
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.delete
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
    suspend fun upsertSession(session: Session, deviceId: String, displayName: String): Boolean {
        return try {
            val response = client.post("$supabaseUrl/rest/v1/sessions") {
                header("apikey", supabaseKey)
                header("Authorization", "Bearer $supabaseKey")
                header("Prefer", "resolution=merge-duplicates,return=minimal")
                contentType(ContentType.Application.Json)
                setBody(SupabaseSessionDto.fromSession(session, deviceId, displayName))
            }
            val ok = response.status.value in 200..299
            if (!ok) {
                android.util.Log.e(
                    "SupabaseClient",
                    "upsertSession failed: status=${response.status} body=${response.bodyAsText()}"
                )
            }
            ok
        } catch (e: Exception) {
            android.util.Log.e("SupabaseClient", "upsertSession threw", e)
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

    /**
     * Pulls every COMPLETED session across ALL devices (not just this one) and
     * aggregates by display_name client-side. Fine at friends-group scale; if this
     * ever needs to handle hundreds of users, move the aggregation into a Postgres
     * view/RPC instead of pulling every row.
     */
    suspend fun fetchLeaderboard(weekStartMillis: Long): List<com.moseti.multitasker.data.LeaderboardEntry>? {
        return try {
            val response = client.get("$supabaseUrl/rest/v1/sessions") {
                header("apikey", supabaseKey)
                header("Authorization", "Bearer $supabaseKey")
                url {
                    parameters.append("status", "eq.COMPLETED")
                    parameters.append(
                        "select",
                        "display_name,tasks_completed,duration_minutes,start_time"
                    )
                }
            }
            val rows = json.decodeFromString<List<LeaderboardRowDto>>(response.bodyAsText())

            rows
                .filter { it.display_name.isNotBlank() }
                .groupBy { it.display_name }
                .map { (name, sessions) ->
                    com.moseti.multitasker.data.LeaderboardEntry(
                        displayName = name,
                        totalTasks = sessions.sumOf { it.tasks_completed },
                        totalSessions = sessions.size,
                        totalMinutes = sessions.sumOf { it.duration_minutes.toLong() },
                        weekTasks = sessions
                            .filter { it.start_time >= weekStartMillis }
                            .sumOf { it.tasks_completed }
                    )
                }
                .sortedByDescending { it.totalTasks }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    // Inside class SupabaseClient
    suspend fun fetchAllSessions(): List<SupabaseSessionDto>? {
        return try {
            val response = client.get("$supabaseUrl/rest/v1/sessions") {
                header("apikey", supabaseKey)
                header("Authorization", "Bearer $supabaseKey")
                url {
                    parameters.append("select", "*")
                    parameters.append("order", "start_time.desc")
                }
            }
            json.decodeFromString<List<SupabaseSessionDto>>(response.bodyAsText())
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    suspend fun fetchAllTaskNames(): List<String>? {
        return try {
            val response = client.get("$supabaseUrl/rest/v1/task_names") {
                header("apikey", supabaseKey)
                header("Authorization", "Bearer $supabaseKey")
                url {
                    parameters.append("select", "name")
                    parameters.append("order", "name.asc")
                }
            }
            val names = json.decodeFromString<List<TaskNameDto>>(response.bodyAsText())
            names.map { it.name }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    suspend fun addTaskName(name: String): Boolean {
        return try {
            val response = client.post("$supabaseUrl/rest/v1/task_names") {
                header("apikey", supabaseKey)
                header("Authorization", "Bearer $supabaseKey")
                header("Prefer", "resolution=ignore-duplicates,return=minimal")
                contentType(ContentType.Application.Json)
                setBody(TaskNameDto(name = name))
            }
            response.status.value in 200..299
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun removeTaskName(name: String): Boolean {
        return try {
            val response = client.delete("$supabaseUrl/rest/v1/task_names?name=eq.$name") {
                header("apikey", supabaseKey)
                header("Authorization", "Bearer $supabaseKey")
            }
            response.status.value in 200..299
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    // DTO for task names
    @kotlinx.serialization.Serializable
    data class TaskNameDto(val name: String)

    fun close() = client.close()
}

@kotlinx.serialization.Serializable
data class LeaderboardRowDto(
    val display_name: String = "",
    val tasks_completed: Int = 0,
    val duration_minutes: Int = 0,
    val start_time: Long = 0
)

@kotlinx.serialization.Serializable
data class SupabaseSessionDto(
    val id: String,
    val device_id: String,
    val display_name: String = "",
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
        fun fromSession(session: Session, deviceId: String, displayName: String) = SupabaseSessionDto(
            id = session.id,
            device_id = deviceId,
            display_name = displayName,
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