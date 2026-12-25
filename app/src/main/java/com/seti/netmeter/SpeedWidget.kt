package com.seti.netmeter

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class SpeedWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        update(context, 0L, 0L)
    }

    companion object {
        fun update(c: Context, down: Long, up: Long) {
            val p = Store.prefs(c)
            val views = RemoteViews(c.packageName, R.layout.widget)
            views.setTextViewText(R.id.widgetSpeed, "↓ ${down / 1024} KB/s   ↑ ${up / 1024} KB/s")
            views.setTextViewText(R.id.widgetUsage,
                "امروز: ↓ ${size(p.getLong("down", 0L))}  ↑ ${size(p.getLong("up", 0L))}")
            views.setOnClickPendingIntent(R.id.widgetRoot, PendingIntent.getActivity(c, 0,
                Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            AppWidgetManager.getInstance(c)
                .updateAppWidget(ComponentName(c, SpeedWidget::class.java), views)
        }
    }
}
