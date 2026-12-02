package dev.kinetic.app

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kinetic.feature.system.SystemActions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted ctx: Context,
    @Assisted params: WorkerParameters,
    private val runner: SyncRunner,
) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = try {
        val trigger = inputData.getString("trigger") ?: "periodic"
        when {
            // Periodic jobs only kick: on Android 15+ an ordinary background job has no network (the background
            // firewall blocks the app's uid) and is stopped within seconds. Expedited work is allowed network.
            trigger.startsWith("kick:") -> { android.util.Log.i("Kinetic", "$trigger: expediting"); SyncScheduler.expedite(applicationContext, trigger.removePrefix("kick:")) }
            trigger == "write" -> runner.write()
            trigger.startsWith("live") -> runner.live(trigger.removePrefix("live:").ifEmpty { "periodic" })
            else -> runner.run(trigger)
        }
        Result.success() // "sign-in needed" is shown on screen; retrying cannot fix it without the user
    } catch (e: Exception) {
        android.util.Log.w("Kinetic", "sync job failed", e)
        if (runAttemptCount < 3) Result.retry() else Result.failure()
    }
}

object SyncScheduler {
    const val PERIODIC = "sync-periodic"
    const val NOW = "sync-now"
    const val WRITE = "sync-write"
    const val LIVE_PERIODIC = "sync-live-periodic"
    const val LIVE_NOW = "sync-live-now"

    /**
     * Heart rate, steps and energy every 15 minutes (WorkManager's shortest period) so the widget stays current. The
     * periodic job needs no network; it kicks an expedited job that does the sync (see [SyncWorker.doWork]).
     */
    fun scheduleLive(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .setInputData(workDataOf("trigger" to "kick:live:periodic"))
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(LIVE_PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    /** One expedited sync with network; falls back to ordinary work when the day's expedited quota is spent. */
    fun expedite(ctx: Context, trigger: String) {
        val req = OneTimeWorkRequestBuilder<SyncWorker>()
            .setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf("trigger" to trigger))
            .build()
        val name = if (trigger.startsWith("live")) LIVE_NOW else NOW
        WorkManager.getInstance(ctx).enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, req)
    }

    fun syncLive(ctx: Context, trigger: String) {
        // Expedited: runs promptly with network even while Android is batching background work for the app. Ordinary
        // jobs were held for up to an hour, or stopped mid-run and frozen, so the widget missed its update.
        val req = OneTimeWorkRequestBuilder<SyncWorker>()
            .setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf("trigger" to "live:$trigger"))
            .build()
        // KEEP: a second tap while one is running must not cancel it (REPLACE did, so refreshes never finished).
        WorkManager.getInstance(ctx).enqueueUniqueWork(LIVE_NOW, ExistingWorkPolicy.KEEP, req)
    }

    fun schedulePeriodic(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
            .setInputData(workDataOf("trigger" to "kick:periodic"))
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    fun syncNow(ctx: Context, trigger: String) {
        val req = OneTimeWorkRequestBuilder<SyncWorker>()
            .setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf("trigger" to trigger))
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, req)
    }

    /** Push logs to Google Health soon after they change (no-op unless write-back is on). */
    fun writeNow(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf("trigger" to "write"))
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(WRITE, ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }
}

@Singleton
class WorkLogActions @Inject constructor(@ApplicationContext private val ctx: Context, private val auth: dev.kinetic.health.AuthManager) : dev.kinetic.feature.log.LogActions {
    override fun pushWrites() = SyncScheduler.writeNow(ctx)
    override fun allowWritePrompt() = auth.allowWritePrompt()
    override val writeDeclined: Boolean get() = auth.writeDeclined
}

@Singleton
class WorkSystemActions @Inject constructor(@ApplicationContext private val ctx: Context) : SystemActions {
    override fun syncNow() = SyncScheduler.syncNow(ctx, "manual")
    override val syncing: Flow<Boolean> = WorkManager.getInstance(ctx).getWorkInfosForUniqueWorkFlow(SyncScheduler.NOW)
        .map { list -> list.any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED } }
}
