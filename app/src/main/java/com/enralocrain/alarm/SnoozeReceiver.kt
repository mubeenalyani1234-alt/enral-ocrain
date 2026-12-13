package com.enralocrain.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.enralocrain.data.AlarmHistoryLogger
import com.enralocrain.widget.UpcomingAlarmWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SnoozeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getLongExtra(AlarmReceiver.EXTRA_ALARM_ID, -1L)
        if (alarmId < 0L) return
        val requestedMinutes = intent.getIntExtra(EXTRA_SNOOZE_MINUTES, DEFAULT_SNOOZE_MINUTES)
        val snoozeMinutes = requestedMinutes.coerceIn(MIN_SNOOZE_MINUTES, MAX_SNOOZE_MINUTES)
        val pendingResult = goAsync()
        val appContext = context.applicationContext

        CoroutineScope(Dispatchers.IO).launch {
            try {
                runCatching { AlarmHistoryLogger.record(appContext, alarmId, "SNOOZE") }
                    .onFailure { Log.w(TAG, "Could not record snooze history", it) }

                val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val snoozeIntent = Intent(appContext, AlarmReceiver::class.java)
                    .putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
                    .putExtra(AlarmReceiver.EXTRA_IS_SNOOZE, true)
                val operation = PendingIntent.getBroadcast(
                    appContext,
                    alarmId.toInt() xor SNOOZE_REQUEST_CODE_XOR,
                    snoozeIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
                )
                val triggerAt = System.currentTimeMillis() + snoozeMinutes * 60_000L
                val showApp = PendingIntent.getActivity(
                    appContext,
                    0,
                    Intent(appContext, com.enralocrain.MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
                )
                alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, showApp), operation)
                val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
                manager.cancel(alarmId.toInt())
                appContext.sendBroadcast(Intent(AlarmRingingActivity.ACTION_FINISH).setPackage(appContext.packageName))
            } catch (error: Exception) {
                Log.e(TAG, "Could not schedule snoozed alarm", error)
            } finally {
                runCatching { UpcomingAlarmWidgetProvider.refresh(appContext) }
                    .onFailure { Log.w(TAG, "Could not refresh alarm widget", it) }
                pendingResult.finish()
            }
        }
    }

    private fun immutableFlag(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0

    companion object {
        const val EXTRA_SNOOZE_MINUTES = "com.enralocrain.extra.SNOOZE_MINUTES"
        private const val SNOOZE_REQUEST_CODE_XOR = 0x5A0
        private const val DEFAULT_SNOOZE_MINUTES = 10
        private const val MIN_SNOOZE_MINUTES = 1
        private const val MAX_SNOOZE_MINUTES = 60
        private const val TAG = "EnralSnoozeReceiver"
    }
}