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
                val preferences = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
                val snoozeCountKey = SNOOZE_COUNT_PREFIX + alarmId
                val usedSnoozes = preferences.getInt(snoozeCountKey, 0)
                val maximumSnoozes = preferences.getInt(KEY_MAX_SNOOZES, DEFAULT_MAX_SNOOZES)
                    .coerceIn(MIN_MAX_SNOOZES, MAX_MAX_SNOOZES)
                if (usedSnoozes >= maximumSnoozes) {
                    Log.i(TAG, "Snooze limit reached for alarm $alarmId")
                    appContext.sendBroadcast(Intent(AlarmRingingActivity.ACTION_FINISH).setPackage(appContext.packageName))
                    return@launch
                }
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

                val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                    alarmManager.canScheduleExactAlarms()
                try {
                    if (exactAllowed) {
                        alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, showApp), operation)
                    } else {
                        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operation)
                        Log.w(TAG, "Snooze for alarm $alarmId scheduled inexactly; Android may delay delivery")
                    }
                } catch (error: SecurityException) {
                    Log.e(TAG, "Exact snooze scheduling failed for alarm $alarmId; trying inexact fallback", error)
                    try {
                        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operation)
                    } catch (fallbackError: SecurityException) {
                        Log.e(TAG, "Could not schedule snooze fallback for alarm $alarmId", fallbackError)
                        return@launch
                    }
                }

                // Count and log only after Android accepts an exact or inexact schedule.
                preferences.edit().putInt(snoozeCountKey, usedSnoozes + 1).apply()
                runCatching { AlarmHistoryLogger.record(appContext, alarmId, "SNOOZE") }
                    .onFailure { Log.w(TAG, "Could not record snooze history", it) }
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
        const val PREFERENCES_NAME = "enral_settings"
        const val KEY_DEFAULT_SNOOZE_MINUTES = "default_snooze_minutes"
        const val KEY_MAX_SNOOZES = "max_snoozes_per_ring"
        const val SNOOZE_COUNT_PREFIX = "snooze_count_"
        const val DEFAULT_SNOOZE_MINUTES = 10
        const val DEFAULT_MAX_SNOOZES = 3
        private const val MIN_MAX_SNOOZES = 1
        private const val MAX_MAX_SNOOZES = 10
        private const val MIN_SNOOZE_MINUTES = 1
        private const val MAX_SNOOZE_MINUTES = 60
        private const val TAG = "EnralSnoozeReceiver"
    }
}
