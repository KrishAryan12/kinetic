package dev.kinetic.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kinetic.analytics.HeartAlerts
import dev.kinetic.local.HealthRepository
import dev.kinetic.local.Settings
import dev.kinetic.model.HealthType
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * After each sync: looks at the last three hours of heart rate for a stretch above or below your limits while you
 * weren't exercising, asleep or walking about, and notifies once per stretch. Runs on the phone only.
 */
@Singleton
class HeartWatch @Inject constructor(@ApplicationContext private val ctx: Context, private val repo: HealthRepository, private val settings: Settings) {
    suspend fun check() = runCatching {
        val prefs = settings.heartAlerts.first()
        if (!prefs.on) return@runCatching
        val now = System.currentTimeMillis(); val from = now - 3 * 3_600_000L
        val hr = repo.heartRate(from, now).first()
        if (hr.size < 3) return@runCatching
        val busy = repo.activities(from - 3_600_000L, now).first().filter { !it.rejected }.map { it.startMs - 5 * 60_000L..it.endMs + 10 * 60_000L } +
            repo.nights(2).first().map { it.startMs..it.endMs }
        val hourStart = from - from % 3_600_000L
        val steps = repo.hourly(HealthType.STEPS, hourStart, 5).first()
        val alerts = HeartAlerts.find(hr, busy, { t -> steps.getOrNull(((t - hourStart) / 3_600_000L).toInt()) }, prefs.high, prefs.low)
            .filter { it.startMs > prefs.lastNotifiedMs }
        val a = alerts.lastOrNull() ?: return@runCatching
        notify(a.high, a.peakBpm.toInt(), a.startMs, a.ms, if (a.high) prefs.high else prefs.low)
        settings.setHeartAlertNotified(a.endMs)
    }.onFailure { Log.w("Kinetic", "heart watch: ${it.message}") }

    private fun notify(high: Boolean, peak: Int, startMs: Long, ms: Long, limit: Int) {
        if (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.channel_heart), NotificationManager.IMPORTANCE_HIGH))
        val at = Instant.ofEpochMilli(startMs).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
        val title = if (high) "High heart rate while resting" else "Low heart rate"
        val text = "${if (high) "Above" else "Below"} $limit bpm for ${ms / 60_000} min from $at (${if (high) "peak" else "lowest"} $peak bpm) while you seemed inactive."
        val open = PendingIntent.getActivity(ctx, 21, Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, "live").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(NOTE_ID, NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_tile_heart).setContentTitle(title)
            .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText("$text Kinetic can't tell why; stress, caffeine, heat or illness can all do this. If you feel unwell, seek medical help."))
            .setContentIntent(open).setAutoCancel(true).build())
    }

    companion object { const val CHANNEL = "heart"; const val NOTE_ID = 7301 }
}
