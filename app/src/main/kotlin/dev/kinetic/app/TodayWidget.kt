package dev.kinetic.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import dev.kinetic.local.WidgetCache
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Home-screen widget, two responsive sizes:
 * - compact (2×2): the recovery ring;
 * - wide (4×2): ring plus sleep, HRV, resting HR and steps, each with its change vs your usual.
 * Reads [WidgetCache]. Missing values show "—", never 0. After 18 h without an update it asks you to open Kinetic.
 */
class TodayWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = ids.forEach { mgr.updateAppWidget(it, views(ctx)) }

    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, options: Bundle?) = mgr.updateAppWidget(id, views(ctx))

    private fun views(ctx: Context): RemoteViews {
        val s = WidgetCache.read(ctx)
        val stale = s == null || System.currentTimeMillis() - s.atMs > 18 * 3_600_000L
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val ring = ring(s?.recovery?.takeUnless { stale })
        val rec = s?.recovery?.takeUnless { stale }?.toString() ?: "—"
        val band = when (val r = s?.recovery?.takeUnless { stale }) { null -> "RECOVERY"; in 67..100 -> "ABOVE BASELINE"; in 34..66 -> "AROUND BASELINE"; else -> "BELOW BASELINE" }

        val small = RemoteViews(ctx.packageName, R.layout.widget_small).apply {
            setImageViewBitmap(R.id.w_ring, ring); setTextViewText(R.id.w_recovery, rec); setTextViewText(R.id.w_band, if (stale) "OPEN KINETIC" else "RECOVERY")
            setOnClickPendingIntent(R.id.w_root, open)
        }
        val wide = RemoteViews(ctx.packageName, R.layout.widget_today).apply {
            setImageViewBitmap(R.id.w_ring, ring); setTextViewText(R.id.w_recovery, rec); setTextViewText(R.id.w_band, band)
            val sl = s?.sleepMin?.takeUnless { stale }
            setTextViewText(R.id.w_sleep, sl?.let { "${it / 60}:${"%02d".format(it % 60)}" } ?: "—")
            setTextViewText(R.id.w_sleep_d, s?.sleepNeedMin?.takeIf { sl != null }?.let { need -> val d = sl!! - need; if (abs(d) < 10) "on target" else (if (d > 0) "+" else "−") + hm(abs(d)) + " vs need" } ?: "")
            setTextColor(R.id.w_sleep_d, s?.sleepNeedMin?.let { if ((sl ?: 0) >= it - 10) OK else WARN } ?: DIM)
            setTextViewText(R.id.w_hrv, s?.hrv?.takeUnless { stale }?.let { "$it" } ?: "—")
            delta(this, R.id.w_hrv_d, s?.hrvDelta.takeUnless { stale }, "ms", higherIsBetter = true)
            setTextViewText(R.id.w_rhr, s?.rhr?.takeUnless { stale }?.let { "$it" } ?: "—")
            delta(this, R.id.w_rhr_d, s?.rhrDelta.takeUnless { stale }, "bpm", higherIsBetter = false)
            setTextViewText(R.id.w_steps, s?.steps?.takeUnless { stale }?.let { "%,d".format(it) } ?: "—")
            setTextViewText(R.id.w_note, if (stale) "Open Kinetic to refresh" else "Updated " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(s!!.atMs)))
            setOnClickPendingIntent(R.id.w_root, open)
        }
        return RemoteViews(mapOf(SizeF(100f, 100f) to small, SizeF(240f, 100f) to wide))
    }

    private fun delta(v: RemoteViews, id: Int, d: Int?, unit: String, higherIsBetter: Boolean) {
        if (d == null) { v.setTextViewText(id, ""); return }
        v.setTextViewText(id, if (d == 0) "usual" else "${if (d > 0) "▲" else "▼"} ${abs(d)} $unit")
        v.setTextColor(id, when { d == 0 -> DIM; (d > 0) == higherIsBetter -> OK; else -> BAD })
    }

    private fun hm(m: Int) = if (m >= 60) "${m / 60}h ${"%02d".format(m % 60)}" else "${m}m"

    /** The recovery ring, drawn like the app's gauge: ticks, faint track, gradient sweep, glowing tip. */
    private fun ring(value: Int?): Bitmap {
        val n = 320; val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        val sw = n * 0.065f; val inset = sw * 2.1f
        val r = RectF(inset, inset, n - inset, n - inset)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        val cx = n / 2f; val r0 = n / 2f - sw * 0.5f; val r1 = r0 - sw * 0.5f
        p.strokeWidth = 2f
        for (i in 0..44) {
            val a = Math.toRadians(135.0 + 270.0 * i / 44); val major = i % 11 == 0
            p.color = if (major) 0x40F6F2EA else 0x18F6F2EA
            val rr = if (major) r1 - sw * 0.2f else r1
            c.drawLine(cx + cos(a).toFloat() * rr, cx + sin(a).toFloat() * rr, cx + cos(a).toFloat() * r0, cx + sin(a).toFloat() * r0, p)
        }
        p.strokeWidth = sw; p.shader = null; p.color = 0x14FFFFFF
        c.drawArc(r, 135f, 270f, false, p)
        if (value != null) {
            val sweep = 270f * value.coerceIn(0, 100) / 100f
            c.save(); c.rotate(135f, cx, cx)
            p.shader = SweepGradient(cx, cx, intArrayOf(0xFF2E9E86.toInt(), 0xFF6ED9B4.toInt(), 0xFF6ED9B4.toInt()), floatArrayOf(0f, 0.75f, 1f))
            c.drawArc(r, 0f, sweep, false, p); c.restore(); p.shader = null
            val a = Math.toRadians(135.0 + sweep); val rad = r.width() / 2
            val tx = cx + cos(a).toFloat() * rad; val ty = cx + sin(a).toFloat() * rad
            c.drawCircle(tx, ty, sw * 0.24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        }
        return b
    }

    private companion object { const val OK = 0xFF6ED9B4.toInt(); const val BAD = 0xFFF27A7A.toInt(); const val WARN = 0xFFE9C878.toInt(); const val DIM = 0xFF77746E.toInt() }
}
