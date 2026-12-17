package com.enralocrain.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.enralocrain.data.AlarmDatabase
import com.enralocrain.widget.UpcomingAlarmWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Restores scheduled alarms after device reboot or app replacement.
 * Expired repeating alarms advance to their next future occurrence.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in SUPPORTED_ACTIONS) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        AlarmVolumeRecovery.restoreIfPending(appContext)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = AlarmDatabase.getInstance(appContext).alarmDao()
                val alarms = dao.getEnabled()
                val scheduler = AlarmScheduler(appContext)
                val now = System.currentTimeMillis()

                alarms.forEach { alarm ->
                    runCatching {
                        when {
                            alarm.triggerAtMillis > now -> scheduler.schedule(alarm)
                            alarm.repeatType != "NONE" -> {
                                val next = RecurrenceCalculator.nextOccurrence(alarm, now)
                                if (next != null) {
                                    val updated = alarm.copy(triggerAtMillis = next)
                                    dao.upsert(updated)
                                    scheduler.schedule(updated)
                                } else {
                                    dao.setEnabled(alarm.id, false)
                                    scheduler.cancel(alarm.id)
                                }
                            }
                            else -> {
                                dao.setEnabled(alarm.id, false)
                                scheduler.cancel(alarm.id)
                            }
                        }
                    }.onFailure { Log.e(TAG, "Could not restore alarm id=${alarm.id}", it) }
                }
            } catch (error: Exception) {
                Log.e(TAG, "Alarm recovery after reboot failed", error)
            } finally {
                runCatching { UpcomingAlarmWidgetProvider.refresh(appContext) }
                    .onFailure { Log.w(TAG, "Could not refresh alarm widget", it) }
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "EnralBootReceiver"
        private val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED
        )
    }
}