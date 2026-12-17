package com.enralocrain.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.enralocrain.data.AlarmDatabase
import com.enralocrain.data.AlarmHistoryLogger
import com.enralocrain.widget.UpcomingAlarmWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getLongExtra(EXTRA_ALARM_ID, -1L)
        val isSnooze = intent.getBooleanExtra(EXTRA_IS_SNOOZE, false)
        val pendingResult = goAsync()
        val appContext = context.applicationContext

        CoroutineScope(Dispatchers.IO).launch {
            var ringtoneUri: String? = null
            var ringtoneUriY: String? = null
            var vibrationEnabled = true
            try {
                val dao = AlarmDatabase.getInstance(appContext).alarmDao()
                val alarm = if (alarmId >= 0L) dao.getById(alarmId) else null
                ringtoneUri = alarm?.ringtoneUri
                ringtoneUriY = alarm?.ringtoneUriY
                vibrationEnabled = alarm?.vibrationEnabled ?: true

                if (alarmId >= 0L) {
                    if (!isSnooze) {
                        appContext.getSharedPreferences(SnoozeReceiver.PREFERENCES_NAME, Context.MODE_PRIVATE)
                            .edit().remove(SnoozeReceiver.SNOOZE_COUNT_PREFIX + alarmId).apply()
                    }
                    runCatching { AlarmHistoryLogger.record(appContext, alarmId, "RING") }
                        .onFailure { Log.w(TAG, "Could not record alarm history", it) }
                }

                if (alarmId >= 0L && !isSnooze && alarm != null && alarm.enabled) {
                    val next = RecurrenceCalculator.nextOccurrence(alarm)
                    if (next != null) {
                        val updated = alarm.copy(triggerAtMillis = next)
                        dao.upsert(updated)
                        AlarmScheduler(appContext).schedule(updated)
                    } else if (alarm.repeatType == "NONE") {
                        dao.setEnabled(alarm.id, false)
                    }
                }
            } catch (error: Exception) {
                Log.e(TAG, "Alarm data processing failed; showing the ringing alert anyway", error)
            } finally {
                runCatching {
                    showAlarmNotification(appContext, alarmId, ringtoneUri, ringtoneUriY, vibrationEnabled)
                }.onFailure { Log.e(TAG, "Could not display alarm notification", it) }
                runCatching { UpcomingAlarmWidgetProvider.refresh(appContext) }
                    .onFailure { Log.w(TAG, "Could not refresh alarm widget", it) }
                pendingResult.finish()
            }
        }
    }

    private fun showAlarmNotification(context: Context, alarmId: Long, ringtoneUri: String?, ringtoneUriY: String?, vibrationEnabled: Boolean) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "enral_alarm_alerts"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "Alarm alerts", NotificationManager.IMPORTANCE_HIGH)
            )
        }

        val fullScreenIntent = PendingIntent.getActivity(
            context,
            alarmId.toInt() xor 0xA17,
            Intent(context, AlarmRingingActivity::class.java)
                .putExtra(EXTRA_ALARM_ID, alarmId)
                .putExtra(AlarmRingingActivity.EXTRA_RINGTONE_URI, ringtoneUri)
                .putExtra(AlarmRingingActivity.EXTRA_RINGTONE_URI_Y, ringtoneUriY)
                .putExtra(AlarmRingingActivity.EXTRA_VIBRATION_ENABLED, vibrationEnabled)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
        )

        val defaultSnoozeMinutes = context.getSharedPreferences(SnoozeReceiver.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getInt(SnoozeReceiver.KEY_DEFAULT_SNOOZE_MINUTES, SnoozeReceiver.DEFAULT_SNOOZE_MINUTES)
            .coerceIn(1, 60)
        val snoozeIntent = PendingIntent.getBroadcast(
            context,
            alarmId.toInt() xor 0x5A0,
            Intent(context, SnoozeReceiver::class.java)
                .putExtra(EXTRA_ALARM_ID, alarmId)
                .putExtra(SnoozeReceiver.EXTRA_SNOOZE_MINUTES, defaultSnoozeMinutes),
            PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
        )
        val dismissIntent = PendingIntent.getBroadcast(
            context,
            alarmId.toInt() xor 0xD15,
            Intent(context, DismissReceiver::class.java).putExtra(EXTRA_ALARM_ID, alarmId),
            PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("ENRAL OCRAIN")
            .setContentText("Your alarm is ringing")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(false)
            .setContentIntent(fullScreenIntent)
            .setFullScreenIntent(fullScreenIntent, true)
            .addAction(android.R.drawable.ic_lock_idle_alarm, "Snooze $defaultSnoozeMinutes min", snoozeIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Dismiss", dismissIntent)
            .build()

        manager.notify(if (alarmId >= 0) alarmId.toInt() else 1, notification)
    }

    private fun immutableFlag(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0

    companion object {
        const val EXTRA_ALARM_ID = "com.enralocrain.extra.ALARM_ID"
        const val EXTRA_IS_SNOOZE = "com.enralocrain.extra.IS_SNOOZE"
        private const val TAG = "EnralAlarmReceiver"
    }
}