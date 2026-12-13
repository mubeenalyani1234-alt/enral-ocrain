package com.enralocrain.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.enralocrain.data.AlarmHistoryLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class DismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getLongExtra(AlarmReceiver.EXTRA_ALARM_ID, -1L)
        if (alarmId < 0L) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                AlarmHistoryLogger.record(appContext, alarmId, "DISMISS")
                val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
                manager.cancel(alarmId.toInt())
                appContext.sendBroadcast(Intent(AlarmRingingActivity.ACTION_FINISH).setPackage(appContext.packageName))
            } finally {
                pendingResult.finish()
            }
        }
    }
}
