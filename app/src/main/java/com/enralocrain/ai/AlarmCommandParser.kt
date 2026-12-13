package com.enralocrain.ai

import java.util.Calendar
import java.util.Locale

data class ParsedAlarmCommand(
    val label: String,
    val triggerAtMillis: Long,
    val repeatType: String = "NONE",
    val repeatDays: String = "",
    val category: String = "Personal"
)

object AlarmCommandParser {
    fun parse(raw: String, now: Long = System.currentTimeMillis()): ParsedAlarmCommand? {
        val input = raw.trim().lowercase(Locale.ROOT)
        if (input.isBlank()) return null

        val repeat = when {
            listOf("every day", "daily", "roz", "har roz", "daily").any { input.contains(it) } -> "DAILY"
            listOf("every week", "weekly", "har haftay", "haftay").any { input.contains(it) } -> "WEEKLY"
            listOf("every month", "monthly", "har mahine").any { input.contains(it) } -> "MONTHLY"
            listOf("every year", "yearly", "har saal").any { input.contains(it) } -> "YEARLY"
            else -> "NONE"
        }

        val relative = Regex("""in\s+(\d+)\s+(minute|minutes|min|hour|hours|day|days)""").find(input)
        val urduRelative = Regex("""(\d+)\s+(minute|minutes|min|hour|hours)\s+baad""").find(input)
        if (relative != null || urduRelative != null) {
            val match = relative ?: urduRelative!!
            val amount = match.groupValues[1].toLongOrNull() ?: return null
            val unit = match.groupValues[2]
            val factor = when {
                unit.startsWith("min") -> 60_000L
                unit.startsWith("hour") -> 3_600_000L
                else -> 86_400_000L
            }
            val at = now + amount * factor
            return ParsedAlarmCommand("Quick reminder", at, repeat)
        }

        val timeMatch = Regex("""(?:at\s*)?(\d{1,2})(?::(\d{2}))?\s*(am|pm)?(?:\s*baje)?""").find(input)
            ?: return null
        var hour = timeMatch.groupValues[1].toIntOrNull() ?: return null
        val minute = timeMatch.groupValues[2].toIntOrNull() ?: 0
        val meridiem = timeMatch.groupValues[3]
        if (hour !in 0..23 || minute !in 0..59) return null
        if (meridiem == "pm" && hour in 1..11) hour += 12
        if (meridiem == "am" && hour == 12) hour = 0

        val date = Calendar.getInstance().apply {
            timeInMillis = now
            when {
                input.contains("day after tomorrow") || input.contains("parson") -> add(Calendar.DAY_OF_YEAR, 2)
                input.contains("tomorrow") || input.contains("kal") -> add(Calendar.DAY_OF_YEAR, 1)
            }
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now && !input.contains("tomorrow") && !input.contains("kal") &&
                !input.contains("day after tomorrow") && !input.contains("parson") && repeat == "NONE"
            ) add(Calendar.DAY_OF_YEAR, 1)
        }
        val label = when {
            input.contains("study") || input.contains("parhai") -> "Study reminder"
            input.contains("work") || input.contains("office") -> "Work reminder"
            input.contains("wake") || input.contains("uth") -> "Wake up"
            else -> "Smart alarm"
        }
        val category = if (label == "Study reminder") "Study" else if (label == "Work reminder") "Work" else "Personal"
        return ParsedAlarmCommand(label, date.timeInMillis, repeat, category = category)
    }
}
