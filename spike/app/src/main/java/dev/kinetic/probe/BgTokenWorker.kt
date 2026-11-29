package dev.kinetic.probe

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.io.File
import java.time.Instant

/**
 * Tests assumption: AuthorizationClient.authorize() can mint a token silently from a background
 * WorkManager job (no Activity), then makes one real API call with it. Result appended to bg_token.log.
 */
class BgTokenWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val out = File(applicationContext.getExternalFilesDir(null), "probe/bg_token.log").apply { parentFile?.mkdirs() }
        val line = when (val o = Auth.authorize(applicationContext, Auth.READ)) {
            is Auth.Outcome.Token -> {
                val r = HealthClient { o.accessToken }.identity()
                "token OK (granted ${o.granted.size} scopes), identity → HTTP ${r.code}"
            }
            is Auth.Outcome.NeedsUser -> "NEEDS USER INTERACTION (silent background auth not possible)"
            is Auth.Outcome.Failed -> "FAILED: ${o.message}"
        }
        out.appendText("${Instant.now()} $line\n")
        return Result.success()
    }
}
