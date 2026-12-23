package com.enralocrain.alarm

import com.enralocrain.data.AlarmEntity
import java.util.Calendar

/**
 * Calculates the next repeat occurrence from the original alarm time.
 *
 * Calendar arithmetic intentionally preserves the selected local wall-clock
 * time while allowing month-end dates (for example, the 31st) to clamp to
 * the last valid day of shorter months.
 */
object RecurrenceCalculator {
    private val weekdayKeys = mapOf(
        Calendar.MONDAY to "MON",
        Calendar.TUESDAY to "TUE",
        Calendar.WEDNESDAY to "WED",
        Calendar.THURSDAY to "THU",
        Calendar.FRIDAY to "FRI",
        Calendar.SATURDAY to "SAT",
        Calendar.SUNDAY to "SUN"
    )

    fun nextOccurrence(
        alarm: AlarmEntity,
        nowMillis: Long = System.currentTimeMillis()
    ): Long? {
        if (!alarm.enabled || alarm.repeatType == "NONE") return null

        val original = Calendar.getInstance().apply {
            timeInMillis = alarm.triggerAtMillis
        }
        val anchorDay = alarm.recurrenceDayOfMonth
            .takeIf { it in 1..31 }
            ?: original.get(Calendar.DAY_OF_MONTH)
        val anchorMonth = alarm.recurrenceMonth
            .takeIf { it in 0..11 }
            ?: original.get(Calendar.MONTH)
        // Accept both the compact keys written by current UI and full weekday
        // names found in older/imported backups.
        val selectedDays = alarm.repeatDays
            .split(",")
            .map { it.trim().uppercase() }
            .map { day ->
                when (day) {
                    "MONDAY" -> "MON"
                    "TUESDAY" -> "TUE"
                    "WEDNESDAY" -> "WED"
                    "THURSDAY" -> "THU"
                    "FRIDAY" -> "FRI"
                    "SATURDAY" -> "SAT"
                    "SUNDAY" -> "SUN"
                    else -> day
                }
            }
            .filter { it in weekdayKeys.values }
            .toSet()
            .ifEmpty {
                setOf(weekdayKeys[original.get(Calendar.DAY_OF_WEEK)] ?: "MON")
            }

        val candidate = original.clone() as Calendar
        repeat(MAX_SEARCH_STEPS) {
            when (alarm.repeatType) {
                "DAILY" -> candidate.add(Calendar.DAY_OF_YEAR, alarm.repeatInterval.coerceIn(1, 365))
                "WEEKLY" -> {
                    var daySteps = 0
                    val anchorWeekdayOffset = (original.get(Calendar.DAY_OF_WEEK) + 5) % 7
                    while (daySteps < MAX_SEARCH_STEPS) {
                        candidate.add(Calendar.DAY_OF_YEAR, 1)
                        daySteps++
                        val weekIndex = (daySteps + anchorWeekdayOffset) / 7
                        val interval = alarm.repeatInterval.coerceIn(1, 52)
                        // The anchor week is active for weekly alarms. Longer intervals
                        // begin at the corresponding future week (e.g. week 2 for every 2 weeks).
                        val intervalWeek = interval == 1 || (weekIndex > 0 && weekIndex % interval == 0)
                        val selectedWeekday = (weekdayKeys[candidate.get(Calendar.DAY_OF_WEEK)] ?: "") in selectedDays
                        if (intervalWeek && selectedWeekday && candidate.timeInMillis > nowMillis) {
                            return candidate.timeInMillis
                        }
                    }
                    return null
                }
                "MONTHLY" -> {
                    candidate.set(Calendar.DAY_OF_MONTH, 1)
                    candidate.add(Calendar.MONTH, alarm.repeatInterval.coerceIn(1, 1200))
                    candidate.set(
                        Calendar.DAY_OF_MONTH,
                        minOf(anchorDay, candidate.getActualMaximum(Calendar.DAY_OF_MONTH))
                    )
                }
                "YEARLY" -> {
                    candidate.set(Calendar.DAY_OF_MONTH, 1)
                    candidate.add(Calendar.YEAR, alarm.repeatInterval.coerceIn(1, 100))
                    candidate.set(Calendar.MONTH, anchorMonth)
                    candidate.set(
                        Calendar.DAY_OF_MONTH,
                        minOf(anchorDay, candidate.getActualMaximum(Calendar.DAY_OF_MONTH))
                    )
                }
                else -> return null
            }

            if (candidate.timeInMillis > nowMillis) return candidate.timeInMillis
        }
        return null
    }

    private const val MAX_SEARCH_STEPS = 5000
}
