package com.plong.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.plong.core.database.entity.CleanupHistoryEntity
import com.plong.core.database.model.CleanupCategory
import kotlinx.coroutines.flow.Flow

@Dao
interface CleanupHistoryDao {

    @Query("SELECT * FROM cleanup_history ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<CleanupHistoryEntity>>

    @Query("SELECT * FROM cleanup_history WHERE category = :category ORDER BY createdAt DESC")
    fun observeByCategory(category: CleanupCategory): Flow<List<CleanupHistoryEntity>>

    @Query("SELECT COALESCE(SUM(bytesFreed), 0) FROM cleanup_history")
    fun observeTotalBytesFreed(): Flow<Long>

    @Query("SELECT * FROM cleanup_history ORDER BY createdAt DESC LIMIT 1")
    suspend fun getLatest(): CleanupHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: CleanupHistoryEntity): Long

    @Query("DELETE FROM cleanup_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM cleanup_history")
    suspend fun clearAll()
}
