package com.plong.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.plong.core.database.model.CleanupCategory
import com.plong.core.database.model.CleanupStatus
import com.plong.core.database.model.EngineType

@Entity(
    tableName = "cleanup_history",
    indices = [
        Index(value = ["createdAt"]),
    ],
)
data class CleanupHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val category: CleanupCategory,
    val engineUsed: EngineType,
    val itemsAffected: Int,
    val bytesFreed: Long,
    val status: CleanupStatus,
    val note: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)
