package com.enralocrain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandSafetyValidatorTest {

    @Test
    fun acceptsClearClockTimeCommand() {
        val result = CommandSafetyValidator.inspect("Kal subah 6 baje alarm laga do")
        assertTrue(result is CommandCheck.Ready)
    }

    @Test
    fun acceptsClearRelativeTimeCommand() {
        val result = CommandSafetyValidator.inspect("in 15 minutes")
        assertTrue(result is CommandCheck.Ready)
    }

    @Test
    fun asksForTimeWhenCreateCommandHasNoTime() {
        val result = CommandSafetyValidator.inspect("Study alarm laga do")
        assertTrue(result is CommandCheck.NeedsClarification)
        assertTrue((result as CommandCheck.NeedsClarification).reason.contains("waqt"))
    }

    @Test
    fun rejectsTwoClockTimesInsteadOfGuessing() {
        val result = CommandSafetyValidator.inspect("6 baje aur 8 baje alarm laga do")
        assertTrue(result is CommandCheck.NeedsClarification)
        assertTrue((result as CommandCheck.NeedsClarification).reason.contains("ek se zyada"))
    }

    @Test
    fun rejectsConflictingActions() {
        val result = CommandSafetyValidator.inspect("delete alarm and set alarm 6 baje")
        assertTrue(result is CommandCheck.NeedsClarification)
        assertTrue((result as CommandCheck.NeedsClarification).reason.contains("multiple actions"))
    }

    @Test
    fun acceptsAlarmListRequestWithoutTime() {
        val result = CommandSafetyValidator.inspect("Mere alarms dikhao")
        assertEquals(CommandCheck.Ready("Mere alarms dikhao"), result)
    }

    @Test
    fun rejectsBlankCommand() {
        val result = CommandSafetyValidator.inspect("   ")
        assertTrue(result is CommandCheck.NeedsClarification)
    }

    @Test
    fun rejectsOverlongCommand() {
        val result = CommandSafetyValidator.inspect("a".repeat(501))
        assertTrue(result is CommandCheck.NeedsClarification)
    }
}
