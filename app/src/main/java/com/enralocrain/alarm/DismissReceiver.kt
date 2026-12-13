package com.enralocrain.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class DismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getLongExtra(AlarmReceiver.EXTRA_ALARM_ID, -1L)
        if (alarmId >= 0L) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            manager.cancel(alarmId.toInt())
            context.sendBroadcast(Intent(AlarmRingingActivity.ACTION_FINISH).setPackage(context.packageName))
        }
    }
}