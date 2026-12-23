package com.enralocrain.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.enralocrain.MainActivity
import android.os.Build
import android.util.Log
import com.enralocrain.data.AlarmEntity

class AlarmScheduler(context: Context) {
    private val appContext = context.applicationContext
    private val alarmManager =
        appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    /**
     * Prefer user-visible exact alarm-clock scheduling. If Android 12+ exact-alarm
     * access is unavailable, retain a best-effort inexact alarm instead of silently
     * dropping the user's saved alarm. The OS may delay this fallback.
     */
    fun schedule(alarm: AlarmEntity) {
        if (!alarm.enabled || alarm.triggerAtMillis <= System.currentTimeMillis()) return

        val operation = alarmPendingIntent(alarm.id)
        val showApp = PendingIntent.getActivity(
            appContext,
            0,
            Intent(appContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
        )

        val exactAllowed = !AlarmTimingPolicy.shouldUseInexactFallback(
            Build.VERSION.SDK_INT,
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        )
        if (!exactAllowed) {
            scheduleInexactFallback(alarm, operation, "exact-alarm permission is unavailable")
            return
        }

        try {
            alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(alarm.triggerAtMillis, showApp), operation)
        } catch (error: SecurityException) {
            Log.e(TAG, "Exact alarm access was revoked before scheduling id=${alarm.id}; using inexact fallback", error)
            scheduleInexactFallback(alarm, operation, "exact scheduling raised SecurityException")
        }
    }

    private fun scheduleInexactFallback(alarm: AlarmEntity, operation: PendingIntent, reason: String) {
        try {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.triggerAtMillis, operation)
            Log.w(TAG, "Alarm id=${alarm.id} scheduled inexactly because $reason; Android may delay delivery")
        } catch (error: SecurityException) {
            Log.e(TAG, "Could not schedule even an inexact fallback for alarm id=${alarm.id}", error)
        }
    }

    fun cancel(alarmId: Long) {
        alarmManager.cancel(alarmPendingIntent(alarmId))

        // A snooze uses a separate request code; cancel it too when an alarm is
        // edited, paused or deleted so a stale snooze cannot ring afterward.
        val snoozeIntent = Intent(appContext, AlarmReceiver::class.java)
            .putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            .putExtra(AlarmReceiver.EXTRA_IS_SNOOZE, true)
        val snoozeOperation = PendingIntent.getBroadcast(
            appContext,
            alarmId.toInt() xor SNOOZE_REQUEST_CODE_XOR,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
        )
        alarmManager.cancel(snoozeOperation)
        snoozeOperation.cancel()
        runCatching {
            (appContext.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager)
                .cancel(alarmId.toInt())
        }.onFailure { Log.w(TAG, "Could not clear notification for cancelled alarm id=$alarmId", it) }
    }

    private fun alarmPendingIntent(alarmId: Long): PendingIntent {
        val intent = Intent(appContext, AlarmReceiver::class.java)
            .putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
        return PendingIntent.getBroadcast(
            appContext,
            alarmId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
        )
    }

    private fun immutableFlag(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0

    companion object {
        private const val SNOOZE_REQUEST_CODE_XOR = 0x5A0
        private const val TAG = "EnralAlarmScheduler"
    }
}
