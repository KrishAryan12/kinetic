package dev.kinetic.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import dev.kinetic.local.WidgetCache
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import kotlin.math.cos
import kotlin.math.sin

/**
 * Home-screen widget. Built for glancing through the day, not once a morning:
 * - compact (2×2): steps ring toward your goal, latest heart rate underneath;
 * - wide (4×2): steps ring, heart now with its 3-hour trace, recovery, sleep and energy;
 * - large (4×3+): heart now with a wide trace, steps bar, recovery, sleep, HRV, energy.
 * Data comes from [WidgetCache], refreshed after every sync (15 min in the background, every minute while Kinetic is
 * open) and on the refresh button. Missing values show "—", never 0.
 */
@dagger.hilt.android.AndroidEntryPoint
class TodayWidget : AppWidgetProvider() {
    @javax.inject.Inject lateinit var updater: WidgetUpdater

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { mgr.updateAppWidget(it, views(ctx)) }
        // The system's own update (placement, reboot, app update): fetch if what we show is over 10 minutes old.
        val s = WidgetCache.read(ctx)
        if (s == null || System.currentTimeMillis() - s.atMs > 10 * 60_000L) SyncScheduler.syncLive(ctx, "widget-update")
    }

    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, options: Bundle?) = mgr.updateAppWidget(id, views(ctx))

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == ACTION_REFRESH) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, TodayWidget::class.java))
            ids.forEach { mgr.updateAppWidget(it, views(ctx, refreshing = true)) }
            // The network sync runs as an expedited job: a receiver has no network on Android 15+ (the background
            // firewall) and plain jobs are held while the phone is warm, which is why refresh used to need several
            // taps. Meanwhile, repaint from what's already on the phone so the widget never sits on old numbers.
            SyncScheduler.syncLive(ctx, "widget")
            val pending = goAsync()
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                try {
                    kotlinx.coroutines.withTimeoutOrNull(8_000) { updater.refresh() }
                } catch (e: Exception) {
                    android.util.Log.w("Kinetic", "widget repaint failed", e)
                } finally {
                    ids.forEach { mgr.updateAppWidget(it, views(ctx)) }
                    pending.finish()
                }
            }
        }
    }

    private fun views(ctx: Context, refreshing: Boolean = false): RemoteViews {
        val s = WidgetCache.read(ctx)
        val now = System.currentTimeMillis()
        val today = s != null && sameDay(s.atMs, now)
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val refresh = PendingIntent.getBroadcast(ctx, 1, Intent(ctx, TodayWidget::class.java).setAction(ACTION_REFRESH), PendingIntent.FLAG_IMMUTABLE)

        val steps = s?.steps?.takeIf { today }
        val goal = s?.stepGoal ?: 8000
        val stepsText = steps?.let { "%,d".format(it) } ?: "—"
        val goalText = "OF " + "%,d".format(goal)
        // Heart rate older than 2 hours isn't "now".
        val hrFresh = s?.hrBpm != null && s.hrAtMs.let { it != null && now - it < 2 * 3_600_000L }
        val hrText = if (hrFresh) "${s!!.hrBpm}" else "—"
        val hrAt = if (hrFresh) "bpm · " + time(s!!.hrAtMs!!) else "no recent reading"
        val rec = s?.recovery?.takeIf { today }?.toString() ?: "—"
        val sleep = s?.sleepMin?.takeIf { today }?.let { "${it / 60}:${"%02d".format(it % 60)}" } ?: "—"
        val energy = energyText(s?.kcalEaten.takeIf { today }, s?.kcalBurned.takeIf { today })
        val note = when {
            refreshing -> "Refreshing…"
            s == null -> "Open Kinetic once to start"
            else -> "Synced " + time(s.syncedMs ?: s.atMs)
        }
        val ring = ring(steps, goal)
        val spark = s?.hrSpark?.takeIf { hrFresh && it.any { v -> v != null } }

        val small = RemoteViews(ctx.packageName, R.layout.widget_small).apply {
            setImageViewBitmap(R.id.w_ring, ring)
            setTextViewText(R.id.w_steps, stepsText); setTextViewText(R.id.w_steps_goal, goalText)
            setTextViewText(R.id.w_hr_line, if (hrFresh) "♥ ${s!!.hrBpm} · ${time(s.hrAtMs!!)}" else "♥ —")
            setOnClickPendingIntent(R.id.w_root, open)
        }
        val wide = RemoteViews(ctx.packageName, R.layout.widget_today).apply {
            setImageViewBitmap(R.id.w_ring, ring)
            setTextViewText(R.id.w_steps, stepsText); setTextViewText(R.id.w_steps_goal, goalText)
            setTextViewText(R.id.w_hr, hrText); setTextViewText(R.id.w_hr_at, hrAt)
            setImageViewBitmap(R.id.w_spark, spark(spark, 360, 72))
            setTextViewText(R.id.w_recovery, rec); setTextViewText(R.id.w_sleep, sleep); setTextViewText(R.id.w_energy, energy)
            setTextViewText(R.id.w_note, note)
            setOnClickPendingIntent(R.id.w_root, open); setOnClickPendingIntent(R.id.w_refresh, refresh)
        }
        val large = RemoteViews(ctx.packageName, R.layout.widget_large).apply {
            setTextViewText(R.id.w_hr, hrText); setTextViewText(R.id.w_hr_at, hrAt)
            setImageViewBitmap(R.id.w_spark, spark(spark, 720, 160))
            setTextViewText(R.id.w_steps, stepsText); setTextViewText(R.id.w_steps_goal, "of " + "%,d".format(goal))
            setImageViewBitmap(R.id.w_bar, bar(steps, goal))
            setTextViewText(R.id.w_recovery, rec); setTextViewText(R.id.w_sleep, sleep)
            setTextViewText(R.id.w_hrv, s?.hrv?.takeIf { today }?.let { "$it ms" } ?: "—"); setTextViewText(R.id.w_energy, energy)
            setTextViewText(R.id.w_note, note)
            setOnClickPendingIntent(R.id.w_root, open); setOnClickPendingIntent(R.id.w_refresh, refresh)
        }
        return RemoteViews(mapOf(SizeF(100f, 100f) to small, SizeF(240f, 100f) to wide, SizeF(240f, 200f) to large))
    }

    private fun energyText(eaten: Int?, burned: Int?): String = when {
        eaten != null && burned != null -> "%,d / %,d".format(eaten, burned)
        burned != null -> "%,d out".format(burned)
        eaten != null -> "%,d in".format(eaten)
        else -> "—"
    }

    private fun time(ms: Long) = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms))
    private fun sameDay(a: Long, b: Long): Boolean {
        val z = java.time.ZoneId.systemDefault()
        return java.time.Instant.ofEpochMilli(a).atZone(z).toLocalDate() == java.time.Instant.ofEpochMilli(b).atZone(z).toLocalDate()
    }

    /** Steps ring: hairline ticks, faint track, champagne sweep. A finished goal closes the ring. */
    private fun ring(steps: Int?, goal: Int): Bitmap {
        val n = 320; val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        val sw = n * 0.055f; val inset = sw * 2.1f
        val r = RectF(inset, inset, n - inset, n - inset)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        val cx = n / 2f; val r0 = n / 2f - sw * 0.4f; val r1 = r0 - sw * 0.45f
        p.strokeWidth = 2f
        for (i in 0 until 60) {
            val a = Math.toRadians(-90.0 + 6.0 * i); val major = i % 5 == 0
            p.color = if (major) 0x38F6F2EA else 0x14F6F2EA
            c.drawLine(cx + cos(a).toFloat() * r1, cx + sin(a).toFloat() * r1, cx + cos(a).toFloat() * r0, cx + sin(a).toFloat() * r0, p)
        }
        p.strokeWidth = sw; p.color = 0x12FFFFFF
        c.drawArc(r, 0f, 360f, false, p)
        if (steps != null && steps > 0) {
            val sweep = (360f * steps / goal).coerceIn(2f, 360f)
            p.shader = LinearGradient(0f, 0f, n.toFloat(), n.toFloat(), CHAMPAGNE_DEEP, CHAMPAGNE, Shader.TileMode.CLAMP)
            c.drawArc(r, -90f, sweep, false, p); p.shader = null
        }
        return b
    }

    /** 3-hour heart-rate trace: a soft champagne line over a faint fill; gaps stay gaps. */
    private fun spark(v: List<Int?>?, w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        val base = Paint().apply { color = 0x10FFFFFF; strokeWidth = 1f }
        c.drawLine(0f, h - 1f, w.toFloat(), h - 1f, base)
        val pts = v ?: return b
        val present = pts.filterNotNull(); if (present.isEmpty()) return b
        val lo = (present.min() - 4).toFloat(); val hi = (present.max() + 4).toFloat()
        val pad = h * 0.12f
        fun x(i: Int) = if (pts.size == 1) w / 2f else i * (w - 1f) / (pts.size - 1)
        fun y(bpm: Int) = h - pad - (bpm - lo) / (hi - lo).coerceAtLeast(1f) * (h - 2 * pad)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = h * 0.035f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = CHAMPAGNE }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0x33E6CF9F, 0x00E6CF9F, Shader.TileMode.CLAMP) }
        var i = 0
        while (i < pts.size) {
            if (pts[i] == null) { i++; continue }
            val path = Path(); val area = Path()
            path.moveTo(x(i), y(pts[i]!!)); area.moveTo(x(i), h.toFloat()); area.lineTo(x(i), y(pts[i]!!))
            var j = i
            while (j + 1 < pts.size && pts[j + 1] != null) { j++; path.lineTo(x(j), y(pts[j]!!)); area.lineTo(x(j), y(pts[j]!!)) }
            area.lineTo(x(j), h.toFloat()); area.close()
            c.drawPath(area, fill); c.drawPath(path, line)
            if (j == pts.lastIndex) c.drawCircle(x(j), y(pts[j]!!), h * 0.06f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF7EBCF.toInt() })
            i = j + 1
        }
        return b
    }

    private fun bar(steps: Int?, goal: Int): Bitmap {
        val w = 600; val h = 12; val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x14FFFFFF }
        c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), h / 2f, h / 2f, p)
        if (steps != null && steps > 0) {
            p.shader = LinearGradient(0f, 0f, w.toFloat(), 0f, CHAMPAGNE_DEEP, CHAMPAGNE, Shader.TileMode.CLAMP)
            c.drawRoundRect(RectF(0f, 0f, (w * (steps.toFloat() / goal).coerceIn(0.02f, 1f)), h.toFloat()), h / 2f, h / 2f, p)
        }
        return b
    }

    companion object {
        const val ACTION_REFRESH = "dev.kinetic.app.WIDGET_REFRESH"
        private const val CHAMPAGNE = 0xFFE6CF9F.toInt()
        private const val CHAMPAGNE_DEEP = 0xFFB8955A.toInt()
    }
}
