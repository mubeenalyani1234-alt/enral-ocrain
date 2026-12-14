package com.enralocrain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class AlarmCommandParserTest {
    private fun timestamp(year: Int, month: Int, day: Int, hour: Int = 9, minute: Int = 0): Long =
        Calendar.getInstance().apply {
            clear()
            set(year, month, day, hour, minute, 0)
        }.timeInMillis

    @Test
    fun parsesEnglishRelativeMinutes() {
        val now = timestamp(2026, Calendar.DECEMBER, 13)
        val result = AlarmCommandParser.parse("in 15 minutes", now)
        assertNotNull(result)
        assertEquals(now + 15 * 60_000L, result!!.triggerAtMillis)
    }

    @Test
    fun parsesRomanUrduRelativeMinutes() {
        val now = timestamp(2026, Calendar.DECEMBER, 13)
        val result = AlarmCommandParser.parse("10 minutes baad", now)
        assertNotNull(result)
        assertEquals(now + 10 * 60_000L, result!!.triggerAtMillis)
    }

    @Test
    fun parsesRomanUrduHoursBaad() {
        val now = timestamp(2026, Calendar.DECEMBER, 13)
        val result = AlarmCommandParser.parse("2 ghantay baad", now)
        assertNotNull(result)
        assertEquals(now + 2 * 3_600_000L, result!!.triggerAtMillis)
    }

    @Test
    fun parsesEveningAsTwentyFourHourTime() {
        val now = timestamp(2026, Calendar.DECEMBER, 13, 8)
        val result = AlarmCommandParser.parse("aaj shaam 7 baje", now)
        assertNotNull(result)
        assertEquals(timestamp(2026, Calendar.DECEMBER, 13, 19), result!!.triggerAtMillis)
    }

    @Test
    fun parsesNightTwelveAsMidnight() {
        val now = timestamp(2026, Calendar.DECEMBER, 13, 8)
        val result = AlarmCommandParser.parse("raat 12 baje", now)
        assertNotNull(result)
        assertEquals(timestamp(2026, Calendar.DECEMBER, 14, 0), result!!.triggerAtMillis)
    }

    @Test
    fun parsesTomorrowMorning() {
        val now = timestamp(2026, Calendar.DECEMBER, 13, 20)
        val result = AlarmCommandParser.parse("kal subah 6 baje", now)
        assertNotNull(result)
        val expected = timestamp(2026, Calendar.DECEMBER, 14, 6)
        assertEquals(expected, result!!.triggerAtMillis)
    }

    @Test
    fun parsesMultipleWeeklyDays() {
        val now = timestamp(2026, Calendar.DECEMBER, 13, 8)
        val result = AlarmCommandParser.parse("Monday Wednesday Friday at 7 AM", now)
        assertNotNull(result)
        assertEquals("WEEKLY", result!!.repeatType)
        assertEquals("MON,WED,FRI", result.repeatDays)
        val expected = timestamp(2026, Calendar.DECEMBER, 14, 7)
        assertEquals(expected, result.triggerAtMillis)
    }

    @Test
    fun infersSchoolAsStudyCategory() {
        val now = timestamp(2026, Calendar.DECEMBER, 13, 8)
        val result = AlarmCommandParser.parse("kal school 7 baje", now)
        assertNotNull(result)
        assertEquals("Study reminder", result!!.label)
        assertEquals("Study", result.category)
    }

    @Test
    fun infersMeetingAsWorkCategory() {
        val now = timestamp(2026, Calendar.DECEMBER, 13, 8)
        val result = AlarmCommandParser.parse("meeting at 10 am", now)
        assertNotNull(result)
        assertEquals("Work reminder", result!!.label)
        assertEquals("Work", result.category)
    }

    @Test
    fun keepsStudyIntentForRelativeReminder() {
        val now = timestamp(2026, Calendar.DECEMBER, 13)
        val result = AlarmCommandParser.parse("parhai 20 minutes baad", now)
        assertNotNull(result)
        assertEquals("Study reminder", result!!.label)
        assertEquals("Study", result.category)
    }

    @Test
    fun understandsAlarmListCommand() {
        assertEquals(AssistantAction.LIST, AlarmAssistantEngine.understand("mere alarms dikhao")?.action)
    }

    @Test
    fun understandsDeleteAndTargetName() {
        val plan = AlarmAssistantEngine.understand("Study alarm delete kar do")
        assertEquals(AssistantAction.DELETE, plan?.action)
        assertEquals("study", plan?.targetQuery)
    }

    @Test
    fun understandsEditCommand() {
        val plan = AlarmAssistantEngine.understand("Study alarm 8 baje kar do", timestamp(2026, Calendar.DECEMBER, 13, 9))
        assertEquals(AssistantAction.EDIT, plan?.action)
        assertEquals("study", plan?.targetQuery)
        assertNotNull(plan?.alarm)
    }

    @Test
    fun rejectsBlankAndUnrecognizedCommands() {
        assertNull(AlarmCommandParser.parse("  "))
        assertNull(AlarmCommandParser.parse("make it happen"))
    }
}
