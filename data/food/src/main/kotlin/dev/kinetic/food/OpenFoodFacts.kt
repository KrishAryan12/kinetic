package dev.kinetic.food

import dev.kinetic.analytics.Dish
import dev.kinetic.analytics.FoodSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Barcode lookup in Open Food Facts (database ODbL, attribution required; read-only, no account).
 * Off by default. Only the barcode digits are sent: no photo, no account, no health data.
 * User-Agent "Kinetic/<version>" with a generic contact per OFF's request (no personal email).
 */
class OpenFoodFacts(private val http: OkHttpClient, private val base: String = "https://world.openfoodfacts.org", private val version: String = "0.6") {
    sealed interface Result {
        data class Found(val dish: Dish, val brand: String?) : Result
        data object NotFound : Result
        data class Error(val reason: String) : Result
    }

    suspend fun lookup(barcode: String): Result = withContext(Dispatchers.IO) {
        val code = barcode.filter { it.isDigit() }
        if (code.length !in 8..14) return@withContext Result.Error("That doesn't look like a barcode.")
        val url = "$base/api/v2/product/$code.json".toHttpUrl().newBuilder()
            .addQueryParameter("fields", "product_name,brands,nutriments,serving_quantity,serving_size,quantity").build()
        runCatching {
            http.newCall(Request.Builder().url(url).header("User-Agent", "Kinetic/$version (Android; personal use)").build()).execute().use { r ->
                if (r.code == 404) return@use Result.NotFound
                if (!r.isSuccessful) return@use Result.Error("Open Food Facts answered ${r.code}.")
                parse(code, r.body.string())
            }
        }.getOrElse { Result.Error(it.message ?: "Network error") }
    }

    fun parse(code: String, body: String): Result {
        val j = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return Result.NotFound
        if (j["status"]?.jsonPrimitive?.intOrNull != 1) return Result.NotFound
        val p = j["product"] as? JsonObject ?: return Result.NotFound
        val n = p["nutriments"] as? JsonObject ?: return Result.NotFound
        fun v(k: String) = n[k]?.jsonPrimitive?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }
        fun s(k: String) = p[k]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val kcal = v("energy-kcal_100g") ?: v("energy_100g")?.div(4.184) ?: return Result.NotFound
        val serving = p["serving_quantity"]?.jsonPrimitive?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }?.takeIf { it > 0 } ?: 100.0
        val brand = s("brands")
        return Result.Found(Dish("off:$code", s("product_name") ?: "Product $code", listOfNotNull(brand), kcal, v("proteins_100g") ?: 0.0, v("carbohydrates_100g") ?: 0.0, v("fat_100g") ?: 0.0,
            s("serving_size") ?: "${serving.toInt()} g", serving, 0.05, FoodSource.BARCODE), brand)
    }
}
