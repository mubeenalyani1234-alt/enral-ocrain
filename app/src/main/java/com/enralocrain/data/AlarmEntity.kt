package com.enralocrain.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String = "",
    val triggerAtMillis: Long,
    val enabled: Boolean = true,
    // Repeat options are expanded in the recurrence implementation.
    val repeatType: String = "NONE",
    val repeatDays: String = "",
    val ringtoneUri: String? = null,
    // Optional second tone for the alternating X/Y alarm mode.
    @ColumnInfo(defaultValue = "") val secondRingtoneUri: String? = null,
    @ColumnInfo(defaultValue = "1") val vibrationEnabled: Boolean = true,
    @ColumnInfo(defaultValue = "0") val recurrenceDayOfMonth: Int = 0,
    @ColumnInfo(defaultValue = "-1") val recurrenceMonth: Int = -1,
    @ColumnInfo(defaultValue = "Personal") val category: String = "Personal",
    @ColumnInfo(defaultValue = "1") val repeatInterval: Int = 1
)
