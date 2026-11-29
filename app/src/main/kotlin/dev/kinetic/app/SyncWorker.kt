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
        if (trigger == "write") runner.write() else runner.run(trigger)
        Result.success() // "sign-in needed" is shown on screen; retrying cannot fix it without the user
    } catch (e: Exception) {
        if (runAttemptCount < 3) Result.retry() else Result.failure()
    }
}

object SyncScheduler {
    const val PERIODIC = "sync-periodic"
    const val NOW = "sync-now"
    const val WRITE = "sync-write"

    fun schedulePeriodic(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
            .setInputData(workDataOf("trigger" to "periodic"))
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun syncNow(ctx: Context, trigger: String) {
        val req = OneTimeWorkRequestBuilder<SyncWorker>()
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
