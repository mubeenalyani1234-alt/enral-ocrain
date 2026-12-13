package com.enralocrain.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

class SnoozeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getLongExtra(AlarmReceiver.EXTRA_ALARM_ID, -1L)
        if (alarmId < 0L) return

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val snoozeIntent = Intent(context, AlarmReceiver::class.java)
            .putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            .putExtra(AlarmReceiver.EXTRA_IS_SNOOZE, true)
        val operation = PendingIntent.getBroadcast(
            context,
            alarmId.toInt() xor SNOOZE_REQUEST_CODE_XOR,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
        )
        val triggerAt = System.currentTimeMillis() + SNOOZE_DURATION_MILLIS
        val showApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, com.enralocrain.MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
        )
        alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, showApp), operation)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        manager.cancel(alarmId.toInt())
        context.sendBroadcast(Intent(AlarmRingingActivity.ACTION_FINISH).setPackage(context.packageName))
    }

    private fun immutableFlag(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0

    companion object {
        private const val SNOOZE_REQUEST_CODE_XOR = 0x5A0
        private const val SNOOZE_DURATION_MILLIS = 10 * 60 * 1000L
    }
}