package com.enralocrain.alarm

import com.enralocrain.data.AlarmEntity
import java.util.Calendar

/**
 * Calculates the next occurrence for v1 repeat patterns.
 * Monthly/yearly dates are clamped to the last valid day of the month.
 */
object RecurrenceCalculator {
    fun nextOccurrence(alarm: AlarmEntity, nowMillis: Long = System.currentTimeMillis()): Long? {
        if (!alarm.enabled || alarm.repeatType == "NONE") return null

        val calendar = Calendar.getInstance().apply { timeInMillis = alarm.triggerAtMillis }
        val originalDay = calendar.get(Calendar.DAY_OF_MONTH)
        val originalMonth = calendar.get(Calendar.MONTH)
        var attempts = 0

        do {
            when (alarm.repeatType) {
                "DAILY" -> calendar.add(Calendar.DAY_OF_YEAR, 1)
                "WEEKLY" -> calendar.add(Calendar.WEEK_OF_YEAR, 1)
                "MONTHLY" -> {
                    calendar.add(Calendar.MONTH, 1)
                    calendar.set(Calendar.DAY_OF_MONTH, minOf(originalDay, calendar.getActualMaximum(Calendar.DAY_OF_MONTH)))
                }
                "YEARLY" -> {
                    calendar.add(Calendar.YEAR, 1)
                    calendar.set(Calendar.MONTH, originalMonth)
                    calendar.set(Calendar.DAY_OF_MONTH, minOf(originalDay, calendar.getActualMaximum(Calendar.DAY_OF_MONTH)))
                }
                else -> return null
            }
            attempts++
        } while (calendar.timeInMillis <= nowMillis && attempts < 5000)

        return calendar.timeInMillis.takeIf { it > nowMillis }
    }
}