package com.enralocrain.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.widget.RemoteViews
import com.enralocrain.MainActivity
import com.enralocrain.R
import com.enralocrain.data.AlarmDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class UpcomingAlarmWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        refresh(context)
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun refresh(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val component = ComponentName(appContext, UpcomingAlarmWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return

            scope.launch {
                val next = runCatching {
                    AlarmDatabase.getInstance(appContext).alarmDao().getEnabled()
                        .filter { it.triggerAtMillis > System.currentTimeMillis() }
                        .minByOrNull { it.triggerAtMillis }
                }.getOrNull()

                ids.forEach { id ->
                    val views = RemoteViews(appContext.packageName, R.layout.widget_upcoming_alarm)
                    val openIntent = PendingIntent.getActivity(
                        appContext,
                        id,
                        Intent(appContext, MainActivity::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
                    )
                    views.setOnClickPendingIntent(R.id.widget_root, openIntent)

                    if (next == null) {
                        views.setTextViewText(R.id.widget_label, "No upcoming alarm")
                        views.setTextViewText(R.id.widget_time, "Create an alarm")
                        views.setViewVisibility(R.id.widget_countdown, android.view.View.GONE)
                    } else {
                        val label = next.label.ifBlank { "Alarm" }
                        val date = SimpleDateFormat("EEE, d MMM • h:mm a", Locale.getDefault())
                            .format(Date(next.triggerAtMillis))
                        views.setTextViewText(R.id.widget_label, label)
                        views.setTextViewText(R.id.widget_time, date)
                        views.setViewVisibility(R.id.widget_countdown, android.view.View.VISIBLE)
                        val remaining = (next.triggerAtMillis - System.currentTimeMillis()).coerceAtLeast(0L)
                        views.setChronometer(
                            R.id.widget_countdown,
                            SystemClock.elapsedRealtime() + remaining,
                            null,
                            true
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            views.setChronometerCountDown(R.id.widget_countdown, true)
                        }
                    }
                    manager.updateAppWidget(id, views)
                }
            }
        }

        private fun immutableFlag(): Int =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
    }
}
