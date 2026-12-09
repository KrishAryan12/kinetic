package dev.kinetic.app

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kinetic.local.SyncTrigger
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Pull to refresh: the fast pass (heart, steps, distance, energy, zone minutes) right now, in the foreground. */
@Singleton
class AppSyncTrigger @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val runner: SyncRunner,
    private val auth: dev.kinetic.health.AuthManager,
) : SyncTrigger {
    override val busy: StateFlow<String?> = runner.busy

    override suspend fun refresh(): String {
        val r = runCatching { runner.pull() }.getOrElse { return "Sync failed: ${it.message ?: it.javaClass.simpleName}" }
        // The slower types (sleep, daily vitals) come with the full sync. Queue one only if the last is over 15 min
        // old: queueing one on every pull kept a full sync running, and the next pull collided with it.
        val lastFull = runner.lastFullSyncMs()
        if (lastFull == null || System.currentTimeMillis() - lastFull > 15 * 60_000L) SyncScheduler.syncNow(ctx, "pull-full")
        return when (r) {
            // Reopen Google's sign-in sheet right here (MainActivity shows it); the sync resumes once it's approved.
            is SyncRunner.Pull.SignIn -> { auth.reconnect(); "Google Health needs you to sign in again; approve the Google prompt" }
            is SyncRunner.Pull.StillBusy -> "Still syncing everything; new data lands as it arrives"
            is SyncRunner.Pull.TimedOut -> "Google Health is slow right now; trying again in the background"
            is SyncRunner.Pull.Done -> when {
                r.failedTypes > 0 && r.records == 0 -> "Couldn't reach Google Health" + (r.error?.let { " (${it.take(60)})" } ?: "")
                r.records > 0 -> "Up to date · ${r.records} new readings"
                else -> "Up to date · nothing new from your watch yet"
            }
        }
    }
}
