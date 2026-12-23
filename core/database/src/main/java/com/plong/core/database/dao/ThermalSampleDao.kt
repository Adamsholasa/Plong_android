package com.plong.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.plong.core.database.entity.ThermalSampleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ThermalSampleDao {

    @Query("SELECT * FROM thermal_samples WHERE recordedAt >= :sinceEpochMillis ORDER BY recordedAt ASC")
    fun observeSince(sinceEpochMillis: Long): Flow<List<ThermalSampleEntity>>

    @Query("SELECT * FROM thermal_samples ORDER BY recordedAt DESC LIMIT 1")
    suspend fun getLatest(): ThermalSampleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(sample: ThermalSampleEntity): Long

    @Query("DELETE FROM thermal_samples WHERE recordedAt < :cutoffEpochMillis")
    suspend fun deleteOlderThan(cutoffEpochMillis: Long)
}
