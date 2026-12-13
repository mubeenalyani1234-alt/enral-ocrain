package com.enralocrain.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.enralocrain.data.AlarmDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val appContext = context.applicationContext

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val alarms = AlarmDatabase.getInstance(appContext).alarmDao().getEnabled()
                val scheduler = AlarmScheduler(appContext)
                alarms.forEach(scheduler::schedule)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
