package dev.kinetic.app

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kinetic.analytics.RecoveryResult
import dev.kinetic.feature.today.TodayData
import dev.kinetic.feature.today.TodayUi
import dev.kinetic.local.Settings
import dev.kinetic.local.WidgetCache
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * Rebuilds the widget snapshot from the database after each sync, using the same [TodayData] the Today screen uses,
 * so the widget is current even when Kinetic hasn't been opened. Never from fake data.
 */
@Singleton
class WidgetUpdater @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val data: TodayData,
    private val settings: Settings,
    private val holder: dev.kinetic.local.DatabaseHolder,
) {
    suspend fun refresh() {
        if (settings.isFake()) { WidgetCache.clear(ctx); return }
        // Repository flows wait for an open database; in a fresh process (a widget tap) nothing else has opened it.
        holder.get(false)
        val u = withTimeoutOrNull(45_000) { data.core(data.today(), light = true).filter { it !is TodayUi.Loading }.firstOrNull() }
        val now = System.currentTimeMillis()
        val goal = settings.stepGoal.first()
        // Keep the last good snapshot if this build failed or found nothing: an empty write is what made the widget
        // show "no data" until it had been refreshed a few times. The widget itself greys out stale values.
        if (u !is TodayUi.Ready) { android.util.Log.w("Kinetic", "widget: no fresh data (${u?.javaClass?.simpleName ?: "timeout"}), kept last snapshot"); return }
        val f = u.facts
        val hrv = f.tiles.firstOrNull { it.def.key == "hrv" }; val rhr = f.tiles.firstOrNull { it.def.key == "rhr" }
        val last = u.hr.lastOrNull()
        WidgetCache.write(ctx, WidgetCache.Snapshot(
            recovery = (f.recovery as? RecoveryResult.Score)?.value, sleepMin = f.sleep?.asleepMin, atMs = now,
            sleepNeedMin = f.sleepNeedMin, hrv = hrv?.today?.roundToInt(), hrvDelta = hrv?.delta?.roundToInt(),
            rhr = rhr?.today?.roundToInt(), rhrDelta = rhr?.delta?.roundToInt(), steps = f.steps.today?.toInt(),
            hrBpm = last?.second?.roundToInt(), hrAtMs = last?.first, hrSpark = spark(u.hr, now),
            stepGoal = goal, kcalBurned = u.energy?.burnedKcal?.roundToInt(), kcalEaten = u.energy?.eatenKcal?.roundToInt(),
            syncedMs = u.lastSyncMs,
        ))
    }

    /** Last 3 hours in 5-minute means (36 points), oldest first; empty buckets stay null. */
    private fun spark(hr: List<Pair<Long, Double>>, now: Long): List<Int?> {
        val bucket = 5 * 60_000L; val n = 36; val start = now - n * bucket
        val sums = DoubleArray(n); val counts = IntArray(n)
        hr.forEach { (t, v) -> val i = ((t - start) / bucket).toInt(); if (t >= start && i in 0 until n) { sums[i] += v; counts[i]++ } }
        return (0 until n).map { if (counts[it] == 0) null else (sums[it] / counts[it]).roundToInt() }
    }
}
