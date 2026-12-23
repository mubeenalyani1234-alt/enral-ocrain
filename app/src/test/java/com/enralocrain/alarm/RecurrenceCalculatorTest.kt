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


    @Test
    fun monthlyIntervalSkipsTheFollowingMonthAfterAClampedOccurrence() {
        val alarm = AlarmEntity(
            triggerAtMillis = date(2026, Calendar.JANUARY, 31),
            repeatType = "MONTHLY",
            repeatInterval = 2,
            recurrenceDayOfMonth = 31
        )
        assertEquals(
            date(2026, Calendar.MAY, 31),
            RecurrenceCalculator.nextOccurrence(alarm, date(2026, Calendar.MARCH, 31, 9))
        )
    }

    @Test
    fun everySecondWeekAdvancesToTheCorrectFutureWeek() {
        val alarm = AlarmEntity(
            triggerAtMillis = date(2026, Calendar.JANUARY, 5),
            repeatType = "WEEKLY",
            repeatDays = "MON,FRI",
            repeatInterval = 2
        )
        // January 19 is the active second week; Friday January 23 is
        // still in that same active week and is the next selected weekday.
        assertEquals(
            date(2026, Calendar.JANUARY, 23),
            RecurrenceCalculator.nextOccurrence(alarm, date(2026, Calendar.JANUARY, 20))
        )
    }

    @Test
    fun dailyIntervalPreservesOriginalWallClockTime() {
        val alarm = AlarmEntity(
            triggerAtMillis = date(2026, Calendar.APRIL, 3, 6),
            repeatType = "DAILY",
            repeatInterval = 3
        )
        // Three-day cadence anchored on April 3 makes April 6 the next alarm.
        assertEquals(
            date(2026, Calendar.APRIL, 6, 6),
            RecurrenceCalculator.nextOccurrence(alarm, date(2026, Calendar.APRIL, 5, 7))
        )
    }

    @Test
    fun monthlyEndOfYearRollsIntoNextCalendarYear() {
        val alarm = AlarmEntity(
            triggerAtMillis = date(2026, Calendar.DECEMBER, 31),
            repeatType = "MONTHLY",
            recurrenceDayOfMonth = 31
        )
        assertEquals(
            date(2027, Calendar.JANUARY, 31),
            RecurrenceCalculator.nextOccurrence(alarm, date(2026, Calendar.DECEMBER, 31, 9))
        )
    }

    @Test
    fun yearlyIntervalPreservesTheOriginalAnchor() {
        val alarm = AlarmEntity(
            triggerAtMillis = date(2026, Calendar.AUGUST, 22),
            repeatType = "YEARLY",
            repeatInterval = 4,
            recurrenceDayOfMonth = 22,
            recurrenceMonth = Calendar.AUGUST
        )
        assertEquals(
            date(2030, Calendar.AUGUST, 22),
            RecurrenceCalculator.nextOccurrence(alarm, date(2027, Calendar.JANUARY, 1))
        )
    }

    @Test
    fun legacyFullWeekdayNamesAreAccepted() {
        val alarm = AlarmEntity(
            triggerAtMillis = date(2026, Calendar.JANUARY, 5),
            repeatType = "WEEKLY",
            repeatDays = "MONDAY,FRIDAY"
        )
        assertEquals(
            date(2026, Calendar.JANUARY, 9),
            RecurrenceCalculator.nextOccurrence(alarm, date(2026, Calendar.JANUARY, 6))
        )
    }

    @Test
    fun weeklyScheduleCrossesYearBoundary() {
        val alarm = AlarmEntity(
            triggerAtMillis = date(2026, Calendar.DECEMBER, 28),
            repeatType = "WEEKLY",
            repeatDays = "MON"
        )
        assertEquals(
            date(2027, Calendar.JANUARY, 4),
            RecurrenceCalculator.nextOccurrence(alarm, date(2026, Calendar.DECEMBER, 29))
        )
    }

    @Test
    fun monthlyFebruaryUsesLeapDayWhenYearAllowsIt() {
        val alarm = AlarmEntity(
            triggerAtMillis = date(2028, Calendar.JANUARY, 31),
            repeatType = "MONTHLY",
            recurrenceDayOfMonth = 31
        )
        assertEquals(
            date(2028, Calendar.FEBRUARY, 29),
            RecurrenceCalculator.nextOccurrence(alarm, date(2028, Calendar.JANUARY, 31, 9))
        )
    }

    @Test
    fun dailyMaximumIntervalRemainsBounded() {
        val alarm = AlarmEntity(
            triggerAtMillis = date(2026, Calendar.JANUARY, 1),
            repeatType = "DAILY",
            repeatInterval = Int.MAX_VALUE
        )
        assertEquals(
            date(2027, Calendar.JANUARY, 1),
            RecurrenceCalculator.nextOccurrence(alarm, date(2026, Calendar.JANUARY, 2))
        )
    }

    @Test
    fun unknownRepeatTypeDoesNotCreateAnotherOccurrence() {
        val alarm = AlarmEntity(
            triggerAtMillis = date(2026, Calendar.JANUARY, 1),
            repeatType = "HOURLY"
        )
        assertNull(RecurrenceCalculator.nextOccurrence(alarm, date(2026, Calendar.JANUARY, 2)))
    }
}
