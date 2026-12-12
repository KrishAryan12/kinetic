package dev.kinetic.health

import dev.kinetic.model.HealthType
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HealthApiTest {
    private lateinit var server: MockWebServer
    private val sleeps = mutableListOf<Long>()

    @Before fun setUp() { server = MockWebServer(); server.start() }
    @After fun tearDown() { server.close() }

    private fun api() = HealthApi(OkHttpClient(), { "tkn" }, server.url("/v4").toString().trimEnd('/'), sleep = { sleeps += it })

    @Test fun retriesRateLimitWithBackoffThenSucceeds() = runTest {
        server.enqueue(MockResponse.Builder().code(429).body("{}").build())
        server.enqueue(MockResponse.Builder().code(503).body("{}").build())
        server.enqueue(MockResponse.Builder().code(200).body("""{"dataPoints":[]}""").build())
        val r = api().list(HealthType.STEPS, "steps.interval.start_time >= \"2026-11-29T00:00:00Z\"", 100, null)
        assertTrue(r is ApiResult.Ok)
        assertEquals(listOf(1000L, 2000L), sleeps)
        assertEquals(3, server.requestCount)
    }

    @Test fun sendsBearerTokenAndEncodedFilter() = runTest {
        server.enqueue(MockResponse.Builder().code(200).body("{}").build())
        api().list(HealthType.HEART_RATE, "heart_rate.sample_time.physical_time >= \"x\"", 10000, "tok/1")
        val req = server.takeRequest()
        assertEquals("Bearer tkn", req.headers["Authorization"])
        val url = req.url
        assertEquals("/v4/users/me/dataTypes/heart-rate/dataPoints", url.encodedPath)
        assertEquals("heart_rate.sample_time.physical_time >= \"x\"", url.queryParameter("filter"))
        assertEquals("tok/1", url.queryParameter("pageToken"))
    }

    @Test fun parsesErrorReasonFromLiveShape() = runTest {
        server.enqueue(MockResponse.Builder().code(400).body("""{"error":{"code":400,"message":"Invalid data point filter: X.","status":"INVALID_ARGUMENT",
            "details":[{"@type":"type.googleapis.com/google.rpc.ErrorInfo","reason":"INVALID_DATA_POINT_FILTER_DATA_TYPE_RESTRICTION"}]}}""").build())
        val r = api().list(HealthType.HEART_RATE, "heartRate.x", 1, null) as ApiResult.Err
        assertEquals("INVALID_DATA_POINT_FILTER_DATA_TYPE_RESTRICTION", r.reason)
        assertTrue(r.isFilterRejected)
        assertEquals(1, server.requestCount) // 400 is not retried
    }

    @Test fun rejectedTokenIsReplacedAndRetriedOnce() = runTest {
        server.enqueue(MockResponse.Builder().code(401).body("{}").build())
        server.enqueue(MockResponse.Builder().code(200).body("""{"dataPoints":[]}""").build())
        var n = 0; var dropped = 0
        val api = HealthApi(OkHttpClient(), { "t${++n}" }, server.url("/v4").toString().trimEnd('/'), sleep = { }, onUnauthorized = { dropped++ })
        assertTrue(api.list(HealthType.STEPS, null, 10, null) is ApiResult.Ok)
        assertEquals(1, dropped)
        assertEquals("Bearer t1", server.takeRequest().headers["Authorization"])
        assertEquals("Bearer t2", server.takeRequest().headers["Authorization"])
    }

    @Test fun aSecondRejectionStillReportsSignIn() = runTest {
        server.enqueue(MockResponse.Builder().code(401).body("{}").build())
        server.enqueue(MockResponse.Builder().code(401).body("{}").build())
        val api = HealthApi(OkHttpClient(), { "t" }, server.url("/v4").toString().trimEnd('/'), sleep = { })
        val r = api.list(HealthType.STEPS, null, 10, null) as ApiResult.Err
        assertTrue(r.isAuth)
        assertEquals(2, server.requestCount)
    }
}
