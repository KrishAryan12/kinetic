package dev.kinetic.local

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * The numbers the home-screen widget shows, kept outside the encrypted database so the widget can draw without
 * opening it. Refreshed after every sync (every 15 minutes in the background, every minute while Kinetic is open),
 * not only when Today is on screen. Nothing else is stored here. Cleared with app data.
 */
object WidgetCache {
    private const val PREFS = "widget"
    const val PROVIDER = "dev.kinetic.app.TodayWidget"

    data class Snapshot(
        val recovery: Int?, val sleepMin: Int?, val atMs: Long,
        val sleepNeedMin: Int? = null, val hrv: Int? = null, val hrvDelta: Int? = null,
        val rhr: Int? = null, val rhrDelta: Int? = null, val steps: Int? = null,
        /** Latest heart-rate reading and when it was taken. */
        val hrBpm: Int? = null, val hrAtMs: Long? = null,
        /** Last 3 h of heart rate in 5-minute means, oldest first; null entries are gaps. */
        val hrSpark: List<Int?> = emptyList(),
        val stepGoal: Int = 8000,
        val kcalBurned: Int? = null, val kcalEaten: Int? = null,
        /** When the data itself was last synced (atMs is when the snapshot was built). */
        val syncedMs: Long? = null,
    )

    private fun android.content.SharedPreferences.int(k: String) = getInt(k, Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE }
    private fun android.content.SharedPreferences.long(k: String) = getLong(k, Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }

    fun read(ctx: Context): Snapshot? {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.contains("at")) return null
        val spark = p.getString("spark", "").orEmpty().split(',').filter { it.isNotEmpty() }.map { it.toIntOrNull() }
        return Snapshot(
            p.int("rec"), p.int("sleep"), p.getLong("at", 0), p.int("need"), p.int("hrv"), p.int("hrvD"), p.int("rhr"), p.int("rhrD"), p.int("steps"),
            p.int("hr"), p.long("hrAt"), spark, p.int("goal") ?: 8000, p.int("kOut"), p.int("kIn"), p.long("synced"),
        )
    }

    fun write(ctx: Context, s: Snapshot) {
        val old = read(ctx)
        if (old != null && old.copy(atMs = 0) == s.copy(atMs = 0)) return
        val e = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear()
        fun put(k: String, v: Int?) { if (v != null) e.putInt(k, v) }
        fun putL(k: String, v: Long?) { if (v != null) e.putLong(k, v) }
        put("rec", s.recovery); put("sleep", s.sleepMin); put("need", s.sleepNeedMin); put("hrv", s.hrv); put("hrvD", s.hrvDelta)
        put("rhr", s.rhr); put("rhrD", s.rhrDelta); put("steps", s.steps); put("hr", s.hrBpm); putL("hrAt", s.hrAtMs)
        put("goal", s.stepGoal); put("kOut", s.kcalBurned); put("kIn", s.kcalEaten); putL("synced", s.syncedMs)
        e.putString("spark", s.hrSpark.joinToString(",") { it?.toString() ?: "x" })
        e.putLong("at", s.atMs).apply()
        poke(ctx)
    }

    /** Ask the widget to redraw (also used each minute so "3 min ago" stays true). */
    fun poke(ctx: Context) {
        val cn = ComponentName(ctx.packageName, PROVIDER)
        val ids = AppWidgetManager.getInstance(ctx).getAppWidgetIds(cn)
        if (ids.isNotEmpty()) ctx.sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setComponent(cn).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
    }

    fun clear(ctx: Context) { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply(); poke(ctx) }
}
