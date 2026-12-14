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
    private val weekdayTokens = mapOf(
        Calendar.MONDAY to listOf("monday", "mon", "peer", "pir"),
        Calendar.TUESDAY to listOf("tuesday", "tue", "mangal"),
        Calendar.WEDNESDAY to listOf("wednesday", "wed", "budh", "budhwar"),
        Calendar.THURSDAY to listOf("thursday", "thu", "jumeraat"),
        Calendar.FRIDAY to listOf("friday", "fri", "jumma"),
        Calendar.SATURDAY to listOf("saturday", "sat", "hafta"),
        Calendar.SUNDAY to listOf("sunday", "sun", "itwaar", "itwar")
    )


    private fun labelFor(input: String): Pair<String, String> = when {
        listOf("study", "parhai", "school", "class", "homework", "lesson").any(input::contains) ->
            "Study reminder" to "Study"
        listOf("work", "office", "meeting", "kaam").any(input::contains) ->
            "Work reminder" to "Work"
        listOf("wake", "uth", "uthna", "bedar").any(input::contains) ->
            "Wake up" to "Personal"
        else -> "Smart alarm" to "Personal"
    }

    fun parse(raw: String, now: Long = System.currentTimeMillis()): ParsedAlarmCommand? {
        val input = raw.trim().lowercase(Locale.ROOT)
        if (input.isBlank()) return null

        val selectedDays = weekdayTokens
            .filterValues { tokens -> tokens.any { token -> Regex("""\b${Regex.escape(token)}\b""").containsMatchIn(input) } }
            .keys
            .sortedBy { if (it == Calendar.SUNDAY) 7 else it - 1 }
        val repeat = when {
            selectedDays.isNotEmpty() -> "WEEKLY"
            listOf("every day", "daily", "roz", "har roz").any { input.contains(it) } -> "DAILY"
            listOf("every week", "weekly", "har haftay", "haftay").any { input.contains(it) } -> "WEEKLY"
            listOf("every month", "monthly", "har mahine").any { input.contains(it) } -> "MONTHLY"
            listOf("every year", "yearly", "har saal").any { input.contains(it) } -> "YEARLY"
            else -> "NONE"
        }
        val repeatDays = selectedDays.joinToString(",") { day ->
            when (day) {
                Calendar.MONDAY -> "MON"
                Calendar.TUESDAY -> "TUE"
                Calendar.WEDNESDAY -> "WED"
                Calendar.THURSDAY -> "THU"
                Calendar.FRIDAY -> "FRI"
                Calendar.SATURDAY -> "SAT"
                else -> "SUN"
            }
        }

        val relative = Regex("""in\s+(\d+)\s+(minute|minutes|min|hour|hours|day|days)""").find(input)
        val urduRelative = Regex("""(\d+)\s+(minute|minutes|min|hour|hours|ghanta|ghantay|ghante|din|day|days)\s+baad""").find(input)
        if (relative != null || urduRelative != null) {
            val match = relative ?: urduRelative!!
            val amount = match.groupValues[1].toLongOrNull() ?: return null
            val unit = match.groupValues[2]
            val factor = when {
                unit.startsWith("min") -> 60_000L
                unit.startsWith("hour") || unit.startsWith("ghan") -> 3_600_000L
                else -> 86_400_000L
            }
            val at = runCatching { Math.addExact(now, Math.multiplyExact(amount, factor)) }.getOrNull() ?: return null
            val (label, category) = labelFor(input)\n            return ParsedAlarmCommand(label, at, repeat, repeatDays, category)
        }

        val timeMatch = Regex("""(?:at\s*)?(\d{1,2})(?::(\d{2}))?\s*(am|pm)?(?:\s*baje)?""").find(input)
            ?: return null
        var hour = timeMatch.groupValues[1].toIntOrNull() ?: return null
        val minute = timeMatch.groupValues[2].toIntOrNull() ?: 0
        val meridiem = timeMatch.groupValues[3]
        if (hour !in 0..23 || minute !in 0..59) return null
        val afternoon = listOf("dopahar", "dupehar", "shaam", "sham", "evening").any(input::contains)
        val night = listOf("raat", "night").any(input::contains)
        when {
            meridiem == "pm" && hour in 1..11 -> hour += 12
            meridiem == "am" && hour == 12 -> hour = 0
            meridiem.isBlank() && hour in 1..11 && (afternoon || night) -> hour += 12
            meridiem.isBlank() && hour == 12 && night -> hour = 0
        }

        val hasExplicitDate = input.contains("tomorrow") || input.contains("kal") ||
            input.contains("day after tomorrow") || input.contains("parson")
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

            if (selectedDays.isNotEmpty()) {
                var daysAhead = 0
                while (daysAhead < 7 && get(Calendar.DAY_OF_WEEK) !in selectedDays) {
                    add(Calendar.DAY_OF_YEAR, 1)
                    daysAhead++
                }
                if (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 7)
            } else if (timeInMillis <= now && !hasExplicitDate) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        val (label, category) = labelFor(input)
        return ParsedAlarmCommand(label, date.timeInMillis, repeat, repeatDays, category)
    }
}
