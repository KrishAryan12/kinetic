package dev.kinetic.probe

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest

/** Phase 0 Gemini Nano check via ML Kit GenAI Prompt API. Inference requires the app in the foreground. */
class NanoProbe(private val context: Context, private val log: (String) -> Unit) {
    private val model = Generation.getClient()

    val prompt = """
        This is a photo of a meal, probably Indian home food.
        List each distinct dish or food item you can see. For each, estimate the portion
        (for example "1 katori", "2 rotis", "150 g") and your confidence (high, medium or low).
        Output one item per line exactly as: name | portion | confidence
        If no food is visible, output: NONE
    """.trimIndent()

    suspend fun status(): String {
        val s = model.checkStatus()
        val label = when (s) {
            FeatureStatus.UNAVAILABLE -> "UNAVAILABLE"
            FeatureStatus.DOWNLOADABLE -> "DOWNLOADABLE"
            FeatureStatus.DOWNLOADING -> "DOWNLOADING"
            FeatureStatus.AVAILABLE -> "AVAILABLE"
            else -> "unknown($s)"
        }
        val name = runCatching { model.getBaseModelName() }.getOrElse { "error: ${it.message}" }
        return "status=$label baseModel=$name"
    }

    suspend fun download() {
        model.download().collect { st ->
            when (st) {
                is DownloadStatus.DownloadStarted -> log("Nano download started")
                is DownloadStatus.DownloadProgress -> log("Nano downloaded ${st.totalBytesDownloaded} bytes")
                DownloadStatus.DownloadCompleted -> log("Nano download completed")
                is DownloadStatus.DownloadFailed -> log("Nano download failed: ${st.e.message}")
            }
        }
    }

    suspend fun identify(uri: Uri): Pair<String, Long> {
        val bmp = load(uri)
        val req = generateContentRequest(ImagePart(bmp), TextPart(prompt)) {
            temperature = 0.2f
            maxOutputTokens = 256
        }
        val t0 = System.currentTimeMillis()
        val text = model.generateContent(req).candidates.firstOrNull()?.text ?: "(empty response)"
        return text to (System.currentTimeMillis() - t0)
    }

    private fun load(uri: Uri): Bitmap {
        val src = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(src) { d, info, _ ->
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > 1024) {
                val f = 1024.0 / longest
                d.setTargetSize((info.size.width * f).toInt(), (info.size.height * f).toInt())
            }
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }
}
