package dev.kinetic.food

import android.graphics.Bitmap
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import dev.kinetic.analytics.Food
import dev.kinetic.analytics.Recognised
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

sealed interface ModelState {
    data object Checking : ModelState
    data class Ready(val modelName: String?) : ModelState
    data object Downloadable : ModelState
    data class Downloading(val bytes: Long) : ModelState
    data class Unavailable(val reason: String) : ModelState
}

sealed interface Recognition {
    data class Ok(val items: List<Recognised>, val raw: String, val modelName: String?, val ms: Long) : Recognition
    data class Failed(val reason: String) : Recognition
}

interface FoodRecognizer {
    suspend fun state(): ModelState
    fun download(): Flow<ModelState>
    suspend fun recognise(photo: Bitmap): Recognition
}

/**
 * Gemini Nano through the ML Kit GenAI Prompt API (docs read 2026-11-30, genai-prompt 1.0.0-beta4).
 * On device only; needs the app in the foreground and is subject to a per-app quota. The model names dishes, weighs
 * portions and estimates calories; table values win whenever a dish is known (see Food.PROMPT and Food.match).
 */
class NanoFoodRecognizer : FoodRecognizer {
    private val model by lazy { Generation.getClient() }

    private suspend fun name(): String? = runCatching { model.getBaseModelName() }.getOrNull()

    override suspend fun state(): ModelState = runCatching {
        when (model.checkStatus()) {
            FeatureStatus.AVAILABLE -> ModelState.Ready(name())
            FeatureStatus.DOWNLOADABLE -> ModelState.Downloadable
            FeatureStatus.DOWNLOADING -> ModelState.Downloading(0)
            else -> ModelState.Unavailable("Gemini Nano isn't available on this phone right now (AICore may still be setting up).")
        }
    }.getOrElse { ModelState.Unavailable(it.message ?: it.javaClass.simpleName) }

    override fun download(): Flow<ModelState> = model.download().map { s ->
        when (s) {
            is DownloadStatus.DownloadProgress -> ModelState.Downloading(s.totalBytesDownloaded)
            is DownloadStatus.DownloadFailed -> ModelState.Unavailable(s.e.message ?: "Download failed")
            DownloadStatus.DownloadCompleted -> ModelState.Ready(null)
            else -> ModelState.Downloading(0)
        }
    }

    override suspend fun recognise(photo: Bitmap): Recognition = runCatching {
        val t0 = System.currentTimeMillis()
        val scaled = scale(photo, 1024)
        val res = model.generateContent(generateContentRequest(ImagePart(scaled), TextPart(Food.PROMPT)) {
            temperature = 0.1f; topK = 10; maxOutputTokens = 700
        })
        val text = res.candidates.firstOrNull()?.text.orEmpty()
        Recognition.Ok(Food.parse(text), text, name(), System.currentTimeMillis() - t0)
    }.getOrElse { e ->
        val msg = e.message.orEmpty()
        Recognition.Failed(when {
            "BACKGROUND" in msg -> "Kinetic needs to be on screen while Gemini Nano runs."
            "QUOTA" in msg -> "Gemini Nano's daily allowance for Kinetic is used up. Add the meal by hand or try tomorrow."
            "BUSY" in msg -> "Gemini Nano is busy. Try again in a moment."
            else -> "Couldn't read the photo on device: ${msg.ifBlank { e.javaClass.simpleName }}"
        })
    }

    private fun scale(b: Bitmap, max: Int): Bitmap {
        val m = maxOf(b.width, b.height); if (m <= max) return b
        val f = max.toFloat() / m
        return Bitmap.createScaledBitmap(b, (b.width * f).toInt(), (b.height * f).toInt(), true)
    }
}
