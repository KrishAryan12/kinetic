package dev.kinetic.local

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * The few numbers the home-screen widget shows (recovery, last night's sleep, when it was computed), kept outside the
 * encrypted database so the widget can draw without unlocking it. Nothing else is stored here. Cleared with app data.
 */
object WidgetCache {
    private const val PREFS = "widget"
    const val PROVIDER = "dev.kinetic.app.TodayWidget"

    data class Snapshot(val recovery: Int?, val sleepMin: Int?, val atMs: Long)

    fun read(ctx: Context): Snapshot? {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.contains("at")) return null
        return Snapshot(p.getInt("rec", -1).takeIf { it >= 0 }, p.getInt("sleep", -1).takeIf { it >= 0 }, p.getLong("at", 0))
    }

    fun write(ctx: Context, s: Snapshot) {
        val old = read(ctx)
        if (old != null && old.recovery == s.recovery && old.sleepMin == s.sleepMin && s.atMs - old.atMs < 30 * 60_000L) return
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("rec", s.recovery ?: -1).putInt("sleep", s.sleepMin ?: -1).putLong("at", s.atMs).apply()
        val cn = ComponentName(ctx.packageName, PROVIDER)
        val ids = AppWidgetManager.getInstance(ctx).getAppWidgetIds(cn)
        if (ids.isNotEmpty()) ctx.sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setComponent(cn).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
    }
}
