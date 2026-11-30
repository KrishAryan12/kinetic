package dev.kinetic.food

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenFoodFactsTest {
    private val body = """{"code":"8901058000290","status":1,"product":{"product_name":"Glucose biscuits","brands":"Parle","serving_quantity":"25","serving_size":"25 g","nutriments":{"energy-kcal_100g":451,"proteins_100g":6.9,"carbohydrates_100g":77,"fat_100g":12.5}}}"""

    @Test fun parsesProduct() {
        val r = OpenFoodFacts(OkHttpClient()).parse("8901058000290", body) as OpenFoodFacts.Result.Found
        assertEquals(451.0, r.dish.kcal100, 1e-9); assertEquals(25.0, r.dish.portionGrams, 1e-9); assertEquals("Parle", r.brand)
        assertTrue(OpenFoodFacts(OkHttpClient()).parse("1", """{"status":0}""") is OpenFoodFacts.Result.NotFound)
    }

    @Test fun sendsOnlyBarcodeWithUserAgent() = runTest {
        val server = MockWebServer(); server.enqueue(MockResponse.Builder().code(200).body(body).build()); server.start()
        val r = OpenFoodFacts(OkHttpClient(), server.url("/").toString().trimEnd('/')).lookup("8901058000290")
        val req = server.takeRequest()
        assertTrue(r is OpenFoodFacts.Result.Found)
        assertTrue(req.url.encodedPath.startsWith("/api/v2/product/8901058000290.json"))
        assertTrue(req.headers["User-Agent"]!!.startsWith("Kinetic/"))
        assertEquals("GET", req.method); assertEquals(0L, req.body?.size ?: 0L)
        server.close()
    }
}
