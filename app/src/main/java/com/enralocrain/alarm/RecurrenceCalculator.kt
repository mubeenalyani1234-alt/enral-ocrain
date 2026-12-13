package com.enralocrain.alarm

import com.enralocrain.data.AlarmEntity
import java.util.Calendar

/**
 * Calculates the next occurrence while preserving the originally selected
 * day/month. Normalize before month changes so Jan 31 does not roll into March.
 */
object RecurrenceCalculator {
    fun nextOccurrence(alarm: AlarmEntity, nowMillis: Long = System.currentTimeMillis()): Long? {
        if (!alarm.enabled || alarm.repeatType == "NONE") return null

        val calendar = Calendar.getInstance().apply { timeInMillis = alarm.triggerAtMillis }
        val anchorDay = alarm.recurrenceDayOfMonth.takeIf { it in 1..31 }
            ?: calendar.get(Calendar.DAY_OF_MONTH)
        val anchorMonth = alarm.recurrenceMonth.takeIf { it in 0..11 }
            ?: calendar.get(Calendar.MONTH)
        var attempts = 0

        do {
            when (alarm.repeatType) {
                "DAILY" -> calendar.add(Calendar.DAY_OF_YEAR, 1)
                "WEEKLY" -> calendar.add(Calendar.WEEK_OF_YEAR, 1)
                "MONTHLY" -> {
                    calendar.set(Calendar.DAY_OF_MONTH, 1)
                    calendar.add(Calendar.MONTH, 1)
                    calendar.set(Calendar.DAY_OF_MONTH, minOf(anchorDay, calendar.getActualMaximum(Calendar.DAY_OF_MONTH)))
                }
                "YEARLY" -> {
                    calendar.set(Calendar.DAY_OF_MONTH, 1)
                    calendar.add(Calendar.YEAR, 1)
                    calendar.set(Calendar.MONTH, anchorMonth)
                    calendar.set(Calendar.DAY_OF_MONTH, minOf(anchorDay, calendar.getActualMaximum(Calendar.DAY_OF_MONTH)))
                }
                else -> return null
            }
            attempts++
        } while (calendar.timeInMillis <= nowMillis && attempts < 5000)

        return calendar.timeInMillis.takeIf { it > nowMillis }
    }
}
