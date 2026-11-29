package dev.kinetic.health

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WriteBackTest {
    private lateinit var server: MockWebServer
    @Before fun setUp() { server = MockWebServer(); server.start() }
    @After fun tearDown() { server.close() }
    private fun api() = HealthApi(OkHttpClient(), { "t" }, server.url("/v4").toString().trimEnd('/'), sleep = { })
    private fun ok(body: String) = MockResponse.Builder().code(200).body(body).build()

    private class Store(var items: MutableList<PendingWrite>) : WriteStore {
        val written = mutableMapOf<String, String?>(); val failed = mutableMapOf<String, String>(); val purged = mutableListOf<String>()
        override suspend fun pendingWrites() = items.toList()
        override suspend fun markWritten(id: String, remoteName: String?, atMs: Long) { written[id] = remoteName }
        override suspend fun markFailed(id: String, message: String, atMs: Long) { failed[id] = message }
        override suspend fun purge(id: String) { purged += id }
    }

    private val badminton = PendingWrite("a", LogKind.ACTIVITY, "BADMINTON", "Badminton", 1_764_500_000_000, 1_764_503_600_000, 19800, notes = "doubles")

    @Test fun exerciseBodyMatchesSchema() {
        val b = WriteBodies.of(badminton)["exercise"]!!.jsonObject
        assertEquals("BADMINTON", b["exerciseType"]!!.jsonPrimitive.content)
        assertEquals("19800s", b["interval"]!!.jsonObject["startUtcOffset"]!!.jsonPrimitive.content)
        assertTrue("metricsSummary" in b && "displayName" in b)
        val water = WriteBodies.of(PendingWrite("w", LogKind.WATER, null, null, 0, 0, 0, ml = 500.0))["hydrationLog"]!!.jsonObject
        assertEquals(500.0, water["amountConsumed"]!!.jsonObject["milliliters"]!!.jsonPrimitive.content.toDouble(), 0.0)
    }

    @Test fun createTakesNameFromOperation() = runTest {
        server.enqueue(ok("""{"name":"operations/1","done":true,"response":{"name":"users/me/dataTypes/exercise/dataPoints/x1"}}"""))
        val s = Store(mutableListOf(badminton))
        val rep = WriteBackEngine(api(), s, { 0 }).run()
        assertEquals(1, rep.written)
        assertEquals("users/me/dataTypes/exercise/dataPoints/x1", s.written["a"])
        val req = server.takeRequest()
        assertEquals("POST", req.method); assertEquals("/v4/users/me/dataTypes/exercise/dataPoints", req.url.encodedPath)
        assertEquals("BADMINTON", Json.parseToJsonElement(req.body!!.utf8()).jsonObject["exercise"]!!.jsonObject["exerciseType"]!!.jsonPrimitive.content)
    }

    @Test fun createWithoutNameResolvesViaSelfSources() = runTest {
        server.enqueue(ok("""{"name":"operations/1","done":false}"""))
        server.enqueue(ok("""{"dataPoints":[{"name":"users/me/dataTypes/exercise/dataPoints/x2","exercise":{"interval":{"startTime":"2025-11-30T10:53:20Z"}}}]}"""))
        val s = Store(mutableListOf(badminton))
        WriteBackEngine(api(), s, { 0 }).run()
        assertEquals("users/me/dataTypes/exercise/dataPoints/x2", s.written["a"])
        server.takeRequest()
        val list = server.takeRequest()
        assertEquals("users/me/dataSourceFamilies/self-sources", list.url.queryParameter("dataSourceFamily"))
    }

    @Test fun serverErrorOnCreateIsNotRetriedAndRetryChecksFirst() = runTest {
        server.enqueue(MockResponse.Builder().code(503).body("{}").build())
        val s = Store(mutableListOf(badminton))
        val rep = WriteBackEngine(api(), s, { 0 }).run()
        assertEquals(1, rep.failed); assertEquals(1, server.requestCount) // no blind retry of a POST
        // Next run: the create had actually landed; it is found, not created twice.
        server.enqueue(ok("""{"dataPoints":[{"name":"users/me/dataTypes/exercise/dataPoints/x3","exercise":{"interval":{"startTime":"2025-11-30T10:53:20Z"}}}]}"""))
        s.items = mutableListOf(badminton.copy(attempts = 1))
        server.enqueue(ok("""{"done":true}""")) // patch of the found record
        WriteBackEngine(api(), s, { 0 }).run()
        assertEquals("users/me/dataTypes/exercise/dataPoints/x3", s.written["a"])
        server.takeRequest(); assertEquals("GET", server.takeRequest().method); assertEquals("PATCH", server.takeRequest().method)
    }

    @Test fun editPatchesAndDeleteRemoves() = runTest {
        val name = "users/me/dataTypes/exercise/dataPoints/x4"
        server.enqueue(ok("""{"done":true}"""))
        server.enqueue(ok("""{"done":true}"""))
        val s = Store(mutableListOf(badminton.copy(remoteName = name), badminton.copy(id = "b", remoteName = "$name-b", deleted = true)))
        val rep = WriteBackEngine(api(), s, { 0 }).run()
        assertEquals(1, rep.written); assertEquals(1, rep.deleted)
        val patch = server.takeRequest()
        assertEquals("PATCH", patch.method); assertEquals("/v4/$name", patch.url.encodedPath)
        val del = server.takeRequest()
        assertTrue(del.url.encodedPath.endsWith("dataPoints:batchDelete"))
        assertEquals(listOf("b"), s.purged)
    }

    @Test fun mealEditDeletesAndRecreates() = runTest {
        server.enqueue(ok("""{"done":true}"""))
        server.enqueue(ok("""{"done":true,"response":{"name":"n2"}}"""))
        val meal = PendingWrite("m", LogKind.MEAL, null, "Dal rice", 0, 60_000, 19800, kcal = 520.0, mealType = "LUNCH", remoteName = "n1")
        val s = Store(mutableListOf(meal))
        WriteBackEngine(api(), s, { 0 }).run()
        assertTrue(server.takeRequest().url.encodedPath.endsWith(":batchDelete"))
        assertEquals("POST", server.takeRequest().method)
        assertEquals("n2", s.written["m"])
    }

    @Test fun localOnlyDeleteJustPurges() = runTest {
        val s = Store(mutableListOf(badminton.copy(deleted = true)))
        WriteBackEngine(api(), s, { 0 }).run()
        assertEquals(listOf("a"), s.purged); assertEquals(0, server.requestCount)
        assertNull(s.failed["a"])
    }
}
