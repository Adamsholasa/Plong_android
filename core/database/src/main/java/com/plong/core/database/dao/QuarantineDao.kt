package com.plong.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.plong.core.database.entity.QuarantineItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface QuarantineDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(item: QuarantineItemEntity): Long

    @Query("SELECT * FROM quarantine_items ORDER BY quarantinedAt DESC")
    fun observeAll(): Flow<List<QuarantineItemEntity>>

    @Query("SELECT * FROM quarantine_items ORDER BY quarantinedAt DESC")
    suspend fun getAll(): List<QuarantineItemEntity>

    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM quarantine_items")
    fun observeTotalSizeBytes(): Flow<Long>

    @Query("SELECT COUNT(*) FROM quarantine_items")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM quarantine_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): QuarantineItemEntity?

    @Query("SELECT * FROM quarantine_items WHERE expiresAt <= :nowMs ORDER BY expiresAt ASC")
    suspend fun getExpired(nowMs: Long): List<QuarantineItemEntity>

    @Query("DELETE FROM quarantine_items WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM quarantine_items")
    suspend fun deleteAll(): Int
}
