package com.enralocrain.data

import android.content.Context

object AlarmHistoryLogger {
    suspend fun record(context: Context, alarmId: Long, eventType: String) {
        if (alarmId < 0L) return
        val dao = AlarmDatabase.getInstance(context.applicationContext)
        val alarm = dao.alarmDao().getById(alarmId)
        dao.alarmHistoryDao().insert(
            AlarmHistoryEntity(
                alarmId = alarmId,
                label = alarm?.label?.takeIf { it.isNotBlank() } ?: "Alarm #$alarmId",
                eventType = eventType
            )
        )
        dao.alarmHistoryDao().trimToLatest200()
    }
}
