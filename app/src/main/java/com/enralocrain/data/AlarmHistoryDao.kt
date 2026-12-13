package com.enralocrain.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AlarmHistoryDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entry: AlarmHistoryEntity)

    @Query("SELECT * FROM alarm_history ORDER BY timestampMillis DESC LIMIT 200")
    fun observeRecent(): Flow<List<AlarmHistoryEntity>>

    @Query("SELECT COUNT(*) FROM alarm_history WHERE eventType = :eventType")
    fun observeCount(eventType: String): Flow<Int>

    @Query("DELETE FROM alarm_history WHERE id NOT IN (SELECT id FROM alarm_history ORDER BY timestampMillis DESC LIMIT 200)")
    suspend fun trimToLatest200()

    @Query("DELETE FROM alarm_history")
    suspend fun clearAll()
}
