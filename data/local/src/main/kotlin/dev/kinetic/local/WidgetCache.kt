package dev.kinetic.local

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * The few numbers the home-screen widget shows, kept outside the encrypted database so the widget can draw without
 * opening it: recovery, last night's sleep and need, HRV, resting HR, steps (each with the change vs your usual), and
 * when they were computed. Nothing else is stored here. Cleared with app data.
 */
object WidgetCache {
    private const val PREFS = "widget"
    const val PROVIDER = "dev.kinetic.app.TodayWidget"

    data class Snapshot(
        val recovery: Int?, val sleepMin: Int?, val atMs: Long,
        val sleepNeedMin: Int? = null, val hrv: Int? = null, val hrvDelta: Int? = null,
        val rhr: Int? = null, val rhrDelta: Int? = null, val steps: Int? = null,
    )

    private fun android.content.SharedPreferences.int(k: String) = getInt(k, Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE }

    fun read(ctx: Context): Snapshot? {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.contains("at")) return null
        return Snapshot(p.int("rec"), p.int("sleep"), p.getLong("at", 0), p.int("need"), p.int("hrv"), p.int("hrvD"), p.int("rhr"), p.int("rhrD"), p.int("steps"))
    }

    fun write(ctx: Context, s: Snapshot) {
        val old = read(ctx)
        if (old != null && old.copy(atMs = 0) == s.copy(atMs = 0) && s.atMs - old.atMs < 30 * 60_000L) return
        val e = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear()
        fun put(k: String, v: Int?) { if (v != null) e.putInt(k, v) }
        put("rec", s.recovery); put("sleep", s.sleepMin); put("need", s.sleepNeedMin); put("hrv", s.hrv); put("hrvD", s.hrvDelta)
        put("rhr", s.rhr); put("rhrD", s.rhrDelta); put("steps", s.steps)
        e.putLong("at", s.atMs).apply()
        val cn = ComponentName(ctx.packageName, PROVIDER)
        val ids = AppWidgetManager.getInstance(ctx).getAppWidgetIds(cn)
        if (ids.isNotEmpty()) ctx.sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setComponent(cn).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
    }
}
