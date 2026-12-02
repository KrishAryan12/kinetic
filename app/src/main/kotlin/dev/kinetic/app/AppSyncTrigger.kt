package dev.kinetic.app

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kinetic.local.SyncTrigger
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Pull to refresh: the fast pass (heart, steps, distance, energy, zone minutes) right now, in the foreground. */
@Singleton
class AppSyncTrigger @Inject constructor(@ApplicationContext private val ctx: Context, private val runner: SyncRunner) : SyncTrigger {
    override val busy: StateFlow<String?> = runner.busy

    override suspend fun refresh(): String {
        val running = runner.busy.value
        if (running != null && !running.startsWith("foreground") && running != "pull") return "A full sync is running — new data lands as it arrives"
        val ok = runCatching { runner.live("pull") }.getOrDefault(false)
        // The slower types (sleep, daily vitals) come with the full sync; make sure one is queued.
        SyncScheduler.syncNow(ctx, "pull")
        return when {
            !ok -> "Couldn't reach Google Health just now"
            runner.lastLiveRecords > 0 -> "Up to date · ${runner.lastLiveRecords} new readings"
            else -> "Up to date"
        }
    }
}
