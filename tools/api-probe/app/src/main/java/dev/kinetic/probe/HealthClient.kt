package dev.kinetic.probe

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class HttpResult(val code: Int, val body: String) {
    val ok get() = code in 200..299
    fun json(): JSONObject = if (body.isBlank()) JSONObject() else JSONObject(body)
}

/**
 * Minimal Google Health API v4 client. Endpoints and parameters follow
 * developers.google.com/health/reference/rest/v4 (read 2026-11-29).
 * Health calls go straight from the phone to health.googleapis.com.
 */
class HealthClient(private val token: () -> String) {
    private val base = "https://health.googleapis.com/v4"

    suspend fun identity(): HttpResult = request("GET", "$base/users/me/identity")

    suspend fun list(
        dataType: String,
        filter: String?,
        pageSize: Int,
        pageToken: String? = null,
        dataSourceFamily: String? = null,
    ): HttpResult {
        val q = buildList {
            add("pageSize=$pageSize")
            filter?.let { add("filter=" + enc(it)) }
            pageToken?.let { add("pageToken=" + enc(it)) }
            dataSourceFamily?.let { add("dataSourceFamily=" + enc("users/me/dataSourceFamilies/$it")) }
        }.joinToString("&")
        return request("GET", "$base/users/me/dataTypes/$dataType/dataPoints?$q")
    }

    suspend fun rollUp(dataType: String, startRfc: String, endRfc: String, windowSec: Long, pageToken: String? = null): HttpResult {
        val body = JSONObject()
            .put("range", JSONObject().put("startTime", startRfc).put("endTime", endRfc))
            .put("windowSize", "${windowSec}s")
            .put("pageSize", 10000)
        pageToken?.let { body.put("pageToken", it) }
        return request("POST", "$base/users/me/dataTypes/$dataType/dataPoints:rollUp", body.toString())
    }

    suspend fun create(dataType: String, dataPoint: JSONObject): HttpResult =
        request("POST", "$base/users/me/dataTypes/$dataType/dataPoints", dataPoint.toString())

    suspend fun batchDelete(dataType: String, names: List<String>): HttpResult =
        request(
            "POST", "$base/users/me/dataTypes/$dataType/dataPoints:batchDelete",
            JSONObject().put("names", JSONArray(names)).toString(),
        )

    /** Retries 429/500/503/504 with exponential backoff (1s, 2s, 4s, 8s). */
    private suspend fun request(method: String, url: String, body: String? = null): HttpResult {
        var attempt = 0
        while (true) {
            val r = once(method, url, body)
            if (r.code !in setOf(429, 500, 503, 504) || attempt >= 4) return r
            delay(1000L shl attempt)
            attempt++
        }
    }

    private suspend fun once(method: String, url: String, body: String?): HttpResult = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 20_000
            c.readTimeout = 60_000
            c.setRequestProperty("Authorization", "Bearer ${token()}")
            c.setRequestProperty("Accept", "application/json")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            HttpResult(code, stream?.bufferedReader()?.use { it.readText() } ?: "")
        } catch (e: Exception) {
            HttpResult(-1, "${e.javaClass.simpleName}: ${e.message}")
        } finally {
            c.disconnect()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}
