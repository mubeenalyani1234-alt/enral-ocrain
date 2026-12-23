package com.enralocrain.data

import org.json.JSONArray
import org.json.JSONObject

/** Portable, versioned JSON backup for alarm data. */
object AlarmBackup {
    private const val FORMAT = "enral-ocrain-backup"
    private const val VERSION = 1
    private const val MAX_LABEL_LENGTH = 80
    private const val MAX_REPEAT_DAYS_LENGTH = 128
    private const val MAX_RINGTONE_URI_LENGTH = 2_048
    private const val MAX_CATEGORY_LENGTH = 24

    fun toJson(alarms: List<AlarmEntity>): String {
        val items = JSONArray()
        alarms.forEach { alarm ->
            items.put(JSONObject().apply {
                put("id", alarm.id)
                put("label", alarm.label)
                put("triggerAtMillis", alarm.triggerAtMillis)
                put("enabled", alarm.enabled)
                put("repeatType", alarm.repeatType)
                put("repeatDays", alarm.repeatDays)
                put("ringtoneUri", alarm.ringtoneUri ?: JSONObject.NULL)
                put("secondRingtoneUri", alarm.secondRingtoneUri ?: JSONObject.NULL)
                put("vibrationEnabled", alarm.vibrationEnabled)
                put("recurrenceDayOfMonth", alarm.recurrenceDayOfMonth)
                put("recurrenceMonth", alarm.recurrenceMonth)
                put("category", alarm.category)
                put("repeatInterval", alarm.repeatInterval)
            })
        }
        return JSONObject().apply {
            put("format", FORMAT)
            put("version", VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("alarms", items)
        }.toString(2)
    }

    fun fromJson(json: String): List<AlarmEntity> {
        val root = JSONObject(json)
        require(root.optString("format") == FORMAT) { "This is not an ENRAL OCRAIN backup." }
        require(root.optInt("version", -1) == VERSION) { "Unsupported backup version." }
        val items = root.optJSONArray("alarms") ?: error("Backup has no alarm list.")
        val restored = ArrayList<AlarmEntity>(items.length())
        val ids = HashSet<Long>()
        for (index in 0 until items.length()) {
            val item = items.optJSONObject(index) ?: error("Invalid alarm entry.")
            val id = item.optLong("id", -1L)
            val triggerAt = item.optLong("triggerAtMillis", -1L)
            val repeat = item.optString("repeatType", "NONE")
            require(id > 0L && ids.add(id)) { "Backup contains an invalid or duplicate alarm ID." }
            require(triggerAt > 0L) { "Backup contains an invalid alarm date." }
            require(repeat in setOf("NONE", "DAILY", "WEEKLY", "MONTHLY", "YEARLY")) { "Backup contains an unknown repeat setting." }
            val ringtone = if (item.isNull("ringtoneUri")) null else item.optString("ringtoneUri").takeIf { it.isNotBlank() }
            val secondRingtone = if (item.isNull("secondRingtoneUri")) null else item.optString("secondRingtoneUri").takeIf { it.isNotBlank() }
            val label = item.optString("label", "")
            val repeatDays = item.optString("repeatDays", "")
            val category = item.optString("category", "Personal").trim().ifBlank { "Personal" }
            require(label.length <= MAX_LABEL_LENGTH) { "Backup contains an excessively long alarm label." }
            require(repeatDays.length <= MAX_REPEAT_DAYS_LENGTH) { "Backup contains invalid repeat-day data." }
            require(ringtone == null || ringtone.length <= MAX_RINGTONE_URI_LENGTH) { "Backup contains an excessively long ringtone URI." }
            require(secondRingtone == null || secondRingtone.length <= MAX_RINGTONE_URI_LENGTH) { "Backup contains an excessively long second ringtone URI." }
            require(category.length <= MAX_CATEGORY_LENGTH) { "Backup contains an excessively long category." }
            restored += AlarmEntity(
                id = id,
                label = label,
                triggerAtMillis = triggerAt,
                enabled = item.optBoolean("enabled", true),
                repeatType = repeat,
                repeatDays = repeatDays,
                ringtoneUri = ringtone,
                secondRingtoneUri = secondRingtone,
                vibrationEnabled = item.optBoolean("vibrationEnabled", true),
                recurrenceDayOfMonth = item.optInt("recurrenceDayOfMonth", 0),
                recurrenceMonth = item.optInt("recurrenceMonth", -1),
                category = category,
                repeatInterval = item.optInt("repeatInterval", 1).coerceIn(1, 365)
            )
        }
        return restored
    }
}
