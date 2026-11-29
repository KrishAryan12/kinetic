package dev.kinetic.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import dev.kinetic.local.WidgetCache

/** Home-screen widget: recovery and last night's sleep from [WidgetCache]. Missing values show as "—", never 0. */
class TodayWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val s = WidgetCache.read(ctx)
        val stale = s == null || System.currentTimeMillis() - s.atMs > 18 * 3_600_000L
        ids.forEach { id ->
            val v = RemoteViews(ctx.packageName, R.layout.widget_today)
            v.setTextViewText(R.id.w_recovery, s?.recovery?.toString() ?: "—")
            v.setTextViewText(R.id.w_sleep, s?.sleepMin?.let { "${it / 60}h ${"%02d".format(it % 60)}" } ?: "—")
            v.setTextViewText(R.id.w_note, if (stale) "Open Kinetic to refresh" else "Updated " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(s!!.atMs)))
            v.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            mgr.updateAppWidget(id, v)
        }
    }
}
