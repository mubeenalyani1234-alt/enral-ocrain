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

    fun schedule(alarm: AlarmEntity) {
        if (!alarm.enabled || alarm.triggerAtMillis <= System.currentTimeMillis()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            Log.w(TAG, "Exact alarm access is unavailable; alarm id=${alarm.id} was not scheduled")
            return
        }

        val operation = alarmPendingIntent(alarm.id)
        val showApp = PendingIntent.getActivity(
            appContext,
            0,
            Intent(appContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
        )

        val info = AlarmManager.AlarmClockInfo(alarm.triggerAtMillis, showApp)
        try {
            alarmManager.setAlarmClock(info, operation)
        } catch (error: SecurityException) {
            Log.e(TAG, "Exact alarm access was revoked before scheduling id=${alarm.id}", error)
        }
    }

    fun cancel(alarmId: Long) {
        alarmManager.cancel(alarmPendingIntent(alarmId))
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
        private const val TAG = "EnralAlarmScheduler"
    }
}
