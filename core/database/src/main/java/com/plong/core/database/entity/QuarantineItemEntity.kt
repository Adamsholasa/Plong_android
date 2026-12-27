package com.plong.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.plong.core.database.model.QuarantineSourceType

/**
 * Metadata for a file safely copied into local quarantine (`filesDir/plong_quarantine/`).
 * Stores a relative UUID filename (`quarantinedFileName`), never an untrusted raw target path.
 */
@Entity(
    tableName = "quarantine_items",
    indices = [
        Index(value = ["expiresAt"]),
        Index(value = ["quarantinedAt"]),
    ],
)
data class QuarantineItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val quarantinedFileName: String,
    val originalDisplayName: String,
    val originalPathOrUri: String,
    val originalParentUri: String? = null,
    val sourceType: QuarantineSourceType,
    val sizeBytes: Long,
    val mimeType: String? = null,
    val quarantinedAt: Long,
    val expiresAt: Long,
)
