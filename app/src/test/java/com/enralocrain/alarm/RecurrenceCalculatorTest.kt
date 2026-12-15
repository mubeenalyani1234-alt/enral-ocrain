package com.enralocrain.alarm

import com.enralocrain.data.AlarmEntity
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecurrenceCalculatorTest {
    private fun date(year: Int, month: Int, day: Int, hour: Int = 8): Long =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month, day, hour, 0, 0)
        }.timeInMillis

    @Test
    fun dailyReturnsNextDayAfterNow() {
        val alarm = AlarmEntity(triggerAtMillis = date(2026, Calendar.JANUARY, 10), repeatType = "DAILY")
        assertEquals(
            date(2026, Calendar.JANUARY, 12),
            RecurrenceCalculator.nextOccurrence(alarm, date(2026, Calendar.JANUARY, 11, 9))
        )
    }

    @Test
    fun weeklyUsesSelectedWeekday() {
        val alarm = AlarmEntity(
            triggerAtMillis = date(2026, Calendar.JANUARY, 5),
            repeatType = "WEEKLY",
            repeatDays = "FRI,MON"
        )
        assertEquals(
            date(2026, Calendar.JANUARY, 9),
            RecurrenceCalculator.nextOccurrence(alarm, date(2026, Calendar.JANUARY, 6))
        )
    }

    @Test
    fun monthlyClampsDayToShortMonth() {
        val alarm = AlarmEntity(
            triggerAtMillis = date(2026, Calendar.JANUARY, 31),
            repeatType = "MONTHLY",
            recurrenceDayOfMonth = 31
        )
        assertEquals(
            date(2026, Calendar.FEBRUARY, 28),
            RecurrenceCalculator.nextOccurrence(alarm, date(2026, Calendar.JANUARY, 31, 9))
        )
    }

    @Test
    fun yearlyPreservesMonthAndDay() {
        val alarm = AlarmEntity(
            triggerAtMillis = date(2026, Calendar.MAY, 12),
            repeatType = "YEARLY",
            recurrenceDayOfMonth = 12,
            recurrenceMonth = Calendar.MAY
        )
        assertEquals(
            date(2027, Calendar.MAY, 12),
            RecurrenceCalculator.nextOccurrence(alarm, date(2026, Calendar.MAY, 13))
        )
    }

    @Test
    fun everySecondMonthHonorsIntervalAndAnchorDay() {
        val alarm = AlarmEntity(
            triggerAtMillis = date(2026, Calendar.JANUARY, 31),
            repeatType = "MONTHLY",
            repeatInterval = 2,
            recurrenceDayOfMonth = 31
        )
        assertEquals(
            date(2026, Calendar.MARCH, 31),
            RecurrenceCalculator.nextOccurrence(alarm, date(2026, Calendar.FEBRUARY, 1))
        )
    }

    @Test
    fun yearlyLeapDayClampsToLastValidDayInNonLeapYear() {
        val alarm = AlarmEntity(
            triggerAtMillis = date(2028, Calendar.FEBRUARY, 29),
            repeatType = "YEARLY",
            recurrenceDayOfMonth = 29,
            recurrenceMonth = Calendar.FEBRUARY
        )
        assertEquals(
            date(2029, Calendar.FEBRUARY, 28),
            RecurrenceCalculator.nextOccurrence(alarm, date(2028, Calendar.MARCH, 1))
        )
    }

    @Test
    fun everyThirdYearHonorsIntervalAndAnchorDate() {
        val alarm = AlarmEntity(
            triggerAtMillis = date(2026, Calendar.MAY, 12),
            repeatType = "YEARLY",
            repeatInterval = 3,
            recurrenceDayOfMonth = 12,
            recurrenceMonth = Calendar.MAY
        )
        assertEquals(
            date(2029, Calendar.MAY, 12),
            RecurrenceCalculator.nextOccurrence(alarm, date(2026, Calendar.JUNE, 1))
        )
    }

    @Test
    fun disabledAndOneTimeAlarmsHaveNoNextOccurrence() {
        val disabled = AlarmEntity(
            triggerAtMillis = date(2026, Calendar.JANUARY, 1),
            enabled = false,
            repeatType = "DAILY"
        )
        val oneTime = AlarmEntity(
            triggerAtMillis = date(2026, Calendar.JANUARY, 1),
            repeatType = "NONE"
        )
        assertNull(RecurrenceCalculator.nextOccurrence(disabled, date(2026, Calendar.JANUARY, 2)))
        assertNull(RecurrenceCalculator.nextOccurrence(oneTime, date(2026, Calendar.JANUARY, 2)))
    }
    @Test
    fun everySecondDayRepeatsAfterTwoDays() {
        val alarm = AlarmEntity(
            triggerAtMillis = date(2026, Calendar.JANUARY, 10),
            repeatType = "DAILY",
            repeatInterval = 2
        )
        assertEquals(
            date(2026, Calendar.JANUARY, 12),
            RecurrenceCalculator.nextOccurrence(alarm, date(2026, Calendar.JANUARY, 10, 9))
        )
    }

    @Test
    fun everySecondWeekKeepsSelectedWeekdays() {
        val alarm = AlarmEntity(
            triggerAtMillis = date(2026, Calendar.JANUARY, 5),
            repeatType = "WEEKLY",
            repeatDays = "MON,FRI",
            repeatInterval = 2
        )
        assertEquals(
            date(2026, Calendar.JANUARY, 19),
            RecurrenceCalculator.nextOccurrence(alarm, date(2026, Calendar.JANUARY, 9, 9))
        )
    }

}
