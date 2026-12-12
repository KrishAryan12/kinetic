package dev.kinetic.health

import dev.kinetic.model.HealthType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.Instant

sealed interface ApiResult {
    data class Ok(val json: JsonObject) : ApiResult
    /** [reason] is google.rpc.ErrorInfo.reason when present, e.g. INVALID_DATA_POINT_FILTER_DATA_TYPE_RESTRICTION. */
    data class Err(val code: Int, val reason: String?, val message: String) : ApiResult {
        val isAuth get() = code == 401 || code == 403
        val isFilterRejected get() = code == 400 && (reason?.contains("FILTER") == true || message.contains("filter", ignoreCase = true))
        override fun toString() = "HTTP $code ${reason ?: ""} $message".trim()
    }
}

/** What the sync engine needs from Google Health. Implemented by [HealthApi] and by [FakeHealthSource]. */
interface HealthSource {
    suspend fun list(type: HealthType, filter: String?, pageSize: Int, pageToken: String?): ApiResult
    /** rollUp over [startMs, endMs) in buckets of [windowSec]. Range must respect the type's max (14 or 90 days). */
    suspend fun rollUp(type: HealthType, startMs: Long, endMs: Long, windowSec: Long, pageToken: String?): ApiResult
}

/**
 * Write side of Google Health (create / patch / batchDelete, and listing only Kinetic's own records).
 * Methods per developers.google.com/health/reference/rest/v4/users.dataTypes.dataPoints (read 2026-11-30):
 * create, patch and batchDelete each return a long-running Operation.
 */
interface HealthWriter {
    suspend fun create(typeId: String, body: JsonObject): ApiResult
    suspend fun patch(name: String, body: JsonObject): ApiResult
    suspend fun batchDelete(typeId: String, names: List<String>): ApiResult
    /** list() restricted to dataSourceFamily self-sources: only what this OAuth client wrote. */
    suspend fun listSelf(typeId: String, filter: String?, pageToken: String?): ApiResult
}

/**
 * Google Health API v4 client (developers.google.com/health/reference/rest/v4, read 2026-11-29).
 * Calls go directly from the phone to health.googleapis.com; no other host is contacted.
 * 429/500/502/503/504 and network errors are retried with exponential backoff (1, 2, 4, 8 s).
 */
class HealthApi(
    private val http: OkHttpClient,
    private val token: suspend () -> String,
    private val baseUrl: String = "https://health.googleapis.com/v4",
    private val sleep: suspend (Long) -> Unit = { delay(it) },
    /** Called when Google rejects the access token (401): drop the cached one so the retry gets a fresh token. */
    private val onUnauthorized: () -> Unit = {},
) : HealthSource, HealthWriter {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun identity(): ApiResult = send { Request.Builder().url("$baseUrl/users/me/identity").get() }

    override suspend fun list(type: HealthType, filter: String?, pageSize: Int, pageToken: String?): ApiResult {
        val url = "$baseUrl/users/me/dataTypes/${type.id}/dataPoints".toHttpUrl().newBuilder()
            .addQueryParameter("pageSize", pageSize.toString())
            .apply { filter?.let { addQueryParameter("filter", it) } }
            .apply { pageToken?.let { addQueryParameter("pageToken", it) } }
            .build()
        return send { Request.Builder().url(url).get() }
    }

    override suspend fun rollUp(type: HealthType, startMs: Long, endMs: Long, windowSec: Long, pageToken: String?): ApiResult {
        val body = buildJsonObject {
            put("range", buildJsonObject {
                put("startTime", Instant.ofEpochMilli(startMs).toString())
                put("endTime", Instant.ofEpochMilli(endMs).toString())
            })
            put("windowSize", "${windowSec}s")
            put("pageSize", 10000)
            pageToken?.let { put("pageToken", it) }
        }
        return send {
            Request.Builder().url("$baseUrl/users/me/dataTypes/${type.id}/dataPoints:rollUp")
                .post(body.toString().toRequestBody(jsonType))
        }
    }

    override suspend fun create(typeId: String, body: JsonObject): ApiResult =
        send(retry = WRITE_RETRY) { Request.Builder().url("$baseUrl/users/me/dataTypes/$typeId/dataPoints").post(body.toString().toRequestBody(jsonType)) }

    override suspend fun patch(name: String, body: JsonObject): ApiResult =
        send(retry = WRITE_RETRY) { Request.Builder().url("$baseUrl/$name").patch(body.toString().toRequestBody(jsonType)) }

    override suspend fun batchDelete(typeId: String, names: List<String>): ApiResult {
        val body = buildJsonObject { put("names", kotlinx.serialization.json.JsonArray(names.map { kotlinx.serialization.json.JsonPrimitive(it) })) }
        // Deleting is idempotent, so the normal retry policy is safe.
        return send { Request.Builder().url("$baseUrl/users/me/dataTypes/$typeId/dataPoints:batchDelete").post(body.toString().toRequestBody(jsonType)) }
    }

    override suspend fun listSelf(typeId: String, filter: String?, pageToken: String?): ApiResult {
        val url = "$baseUrl/users/me/dataTypes/$typeId/dataPoints".toHttpUrl().newBuilder()
            .addQueryParameter("pageSize", "25")
            .addQueryParameter("dataSourceFamily", "users/me/dataSourceFamilies/self-sources")
            .apply { filter?.let { addQueryParameter("filter", it) } }
            .apply { pageToken?.let { addQueryParameter("pageToken", it) } }
            .build()
        return send { Request.Builder().url(url).get() }
    }

    /** [retry]: which failures are retried. Creates/patches are not idempotent, so they retry only on 429. */
    private suspend fun send(retry: Set<Int> = RETRY_CODES + (-1), build: () -> Request.Builder): ApiResult {
        var attempt = 0
        while (true) {
            val r = once(build)
            val retryable = r is ApiResult.Err && r.code in retry
            if (!retryable || attempt >= 4) return r
            sleep(1000L shl attempt)
            attempt++
        }
    }

    private suspend fun once(build: () -> Request.Builder): ApiResult = withContext(Dispatchers.IO) {
        try {
            var refreshed = false
            while (true) {
                val req = build().header("Authorization", "Bearer ${token()}").header("Accept", "application/json").build()
                val r = http.newCall(req).execute().use { resp ->
                    val text = resp.body.string()
                    when {
                        resp.isSuccessful -> ApiResult.Ok(if (text.isBlank()) JsonObject(emptyMap()) else json.parseToJsonElement(text).jsonObject)
                        else -> parseError(resp.code, text)
                    }
                }
                // A cached access token can expire or be revoked while the sign-in itself is fine. Get a fresh one and
                // try once more before reporting that the user must sign in (it used to say so, with no prompt to show).
                if (r is ApiResult.Err && r.code == 401 && !refreshed) { refreshed = true; onUnauthorized(); continue }
                return@withContext r
            }
            @Suppress("UNREACHABLE_CODE") error("unreachable")
        } catch (e: AuthRequiredException) {
            throw e
        } catch (e: IOException) {
            ApiResult.Err(-1, "NETWORK", e.message ?: e.javaClass.simpleName)
        }
    }

    companion object {
        val RETRY_CODES = setOf(429, 500, 502, 503, 504)
        val WRITE_RETRY = setOf(429)
        private val REASON = Regex("\"reason\"\\s*:\\s*\"([^\"]+)\"")
        private val MESSAGE = Regex("\"message\"\\s*:\\s*\"([^\"]+)\"")

        fun parseError(code: Int, body: String) = ApiResult.Err(
            code,
            REASON.find(body)?.groupValues?.get(1),
            MESSAGE.find(body)?.groupValues?.get(1) ?: body.take(200),
        )
    }
}

/** Thrown by a token provider when the user must sign in (or re-consent) interactively. */
class AuthRequiredException(message: String) : Exception(message)
