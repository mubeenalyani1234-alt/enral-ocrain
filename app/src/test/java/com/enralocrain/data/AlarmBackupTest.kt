package com.enralocrain.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmBackupTest {
    private fun alarm(id: Long = 7L) = AlarmEntity(
        id = id,
        label = "Morning",
        triggerAtMillis = 1_900_000_000_000L,
        enabled = true,
        repeatType = "WEEKLY",
        repeatDays = "MONDAY,FRIDAY",
        ringtoneUri = "content://media/alarm/1",
        secondRingtoneUri = "enral-tone://builtin/42",
        vibrationEnabled = false,
        recurrenceDayOfMonth = 12,
        recurrenceMonth = 5,
        category = "Work",
        repeatInterval = 2
    )

    private fun jsonWithAlarm(item: JSONObject): String =
        JSONObject().put("format", "enral-ocrain-backup")
            .put("version", 1).put("alarms", JSONArray().put(item)).toString()

    @Test fun roundTripPreservesAlarmFields() {
        val original = listOf(alarm())
        assertEquals(original, AlarmBackup.fromJson(AlarmBackup.toJson(original)))
    }

    @Test fun emptyBackupRoundTrips() {
        assertTrue(AlarmBackup.fromJson(AlarmBackup.toJson(emptyList())).isEmpty())
    }

    @Test fun secondRingtoneIsPreservedByBackupRoundTrip() {
        val restored = AlarmBackup.fromJson(AlarmBackup.toJson(listOf(alarm()))).single()
        assertEquals("enral-tone://builtin/42", restored.secondRingtoneUri)
    }

    @Test fun legacyBackupWithoutSecondRingtoneRemainsCompatible() {
        val legacy = jsonWithAlarm(JSONObject().put("id", 1).put("triggerAtMillis", 1_900_000_000_000L))
        assertNull(AlarmBackup.fromJson(legacy).single().secondRingtoneUri)
    }

    @Test fun nullRingtoneIsPreserved() {
        val source = alarm().copy(ringtoneUri = null)
        assertNull(AlarmBackup.fromJson(AlarmBackup.toJson(listOf(source))).single().ringtoneUri)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsWrongBackupFormat() {
        AlarmBackup.fromJson(JSONObject().put("format", "other").put("version", 1)
            .put("alarms", JSONArray()).toString())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnsupportedVersion() {
        AlarmBackup.fromJson(JSONObject().put("format", "enral-ocrain-backup").put("version", 99)
            .put("alarms", JSONArray()).toString())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDuplicateAlarmIds() {
        val item = JSONObject().put("id", 3).put("triggerAtMillis", 1_900_000_000_000L)
        val root = JSONObject().put("format", "enral-ocrain-backup").put("version", 1)
            .put("alarms", JSONArray().put(item).put(JSONObject(item.toString())))
        AlarmBackup.fromJson(root.toString())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidAlarmDate() {
        AlarmBackup.fromJson(jsonWithAlarm(JSONObject().put("id", 1).put("triggerAtMillis", -5)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownRepeatType() {
        AlarmBackup.fromJson(jsonWithAlarm(JSONObject().put("id", 1)
            .put("triggerAtMillis", 1_900_000_000_000L).put("repeatType", "HOURLY")))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonPositiveAlarmId() {
        AlarmBackup.fromJson(jsonWithAlarm(JSONObject().put("id", 0)
            .put("triggerAtMillis", 1_900_000_000_000L)))
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsMissingAlarmList() {
        AlarmBackup.fromJson(JSONObject().put("format", "enral-ocrain-backup")
            .put("version", 1).toString())
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsNonObjectAlarmEntry() {
        val root = JSONObject().put("format", "enral-ocrain-backup").put("version", 1)
            .put("alarms", JSONArray().put("not-an-object"))
        AlarmBackup.fromJson(root.toString())
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsOverlongAlarmLabel() {
        val item = JSONObject().put("id", 1).put("triggerAtMillis", 1_900_000_000_000L)
            .put("label", "x".repeat(81))
        AlarmBackup.fromJson(jsonWithAlarm(item))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOverlongRingtoneUri() {
        val item = JSONObject().put("id", 1).put("triggerAtMillis", 1_900_000_000_000L)
            .put("ringtoneUri", "content://".padEnd(2_049, 'x'))
        AlarmBackup.fromJson(jsonWithAlarm(item))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOverlongSecondRingtoneUri() {
        val item = JSONObject().put("id", 1).put("triggerAtMillis", 1_900_000_000_000L)
            .put("secondRingtoneUri", "content://".padEnd(2_049, 120.toChar()))
        AlarmBackup.fromJson(jsonWithAlarm(item))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOverlongRepeatDayData() {
        val item = JSONObject().put("id", 1).put("triggerAtMillis", 1_900_000_000_000L)
            .put("repeatDays", "M".repeat(129))
        AlarmBackup.fromJson(jsonWithAlarm(item))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOverlongCategory() {
        val item = JSONObject().put("id", 1).put("triggerAtMillis", 1_900_000_000_000L)
            .put("category", "C".repeat(25))
        AlarmBackup.fromJson(jsonWithAlarm(item))
    }

    @Test
    fun acceptsMaximumDocumentedFieldLengths() {
        val item = JSONObject().put("id", 1).put("triggerAtMillis", 1_900_000_000_000L)
            .put("label", "L".repeat(80))
            .put("repeatDays", "R".repeat(128))
            .put("ringtoneUri", "U".repeat(2_048))
            .put("category", "C".repeat(24))
        val restored = AlarmBackup.fromJson(jsonWithAlarm(item)).single()
        assertEquals(80, restored.label.length)
        assertEquals(128, restored.repeatDays.length)
        assertEquals(2_048, restored.ringtoneUri?.length)
        assertEquals(24, restored.category.length)
    }

}
