package com.enralocrain.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface AlarmDao {
    @Query("SELECT * FROM alarms ORDER BY triggerAtMillis ASC")
    fun observeAll(): Flow<List<AlarmEntity>>

    @Query("SELECT * FROM alarms WHERE enabled = 1 ORDER BY triggerAtMillis ASC")
    suspend fun getEnabled(): List<AlarmEntity>

    @Query("SELECT * FROM alarms ORDER BY triggerAtMillis ASC")
    suspend fun getAll(): List<AlarmEntity>

    @Query("DELETE FROM alarms")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(alarms: List<AlarmEntity>)

    @Transaction
    suspend fun replaceAll(alarms: List<AlarmEntity>) {
        deleteAll()
        if (alarms.isNotEmpty()) insertAll(alarms)
    }

    @Query("SELECT * FROM alarms WHERE id = :alarmId LIMIT 1")
    suspend fun getById(alarmId: Long): AlarmEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(alarm: AlarmEntity): Long

    @Query("UPDATE alarms SET enabled = :enabled WHERE id = :alarmId")
    suspend fun setEnabled(alarmId: Long, enabled: Boolean)

    @Query("DELETE FROM alarms WHERE id = :alarmId")
    suspend fun delete(alarmId: Long)
}