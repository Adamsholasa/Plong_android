package com.plong.core.database.converter

import androidx.room.TypeConverter
import com.plong.core.database.model.CleanupCategory
import com.plong.core.database.model.CleanupStatus
import com.plong.core.database.model.EngineType
import com.plong.core.database.model.QuarantineSourceType

class PlongTypeConverters {

    @TypeConverter
    fun fromCleanupCategory(value: CleanupCategory): String = value.name

    @TypeConverter
    fun toCleanupCategory(value: String): CleanupCategory =
        CleanupCategory.entries.firstOrNull { it.name == value } ?: CleanupCategory.QUICK_CLEAN

    @TypeConverter
    fun fromEngineType(value: EngineType): String = value.name

    @TypeConverter
    fun toEngineType(value: String): EngineType =
        EngineType.entries.firstOrNull { it.name == value } ?: EngineType.STANDARD

    @TypeConverter
    fun fromCleanupStatus(value: CleanupStatus): String = value.name

    @TypeConverter
    fun toCleanupStatus(value: String): CleanupStatus =
        CleanupStatus.entries.firstOrNull { it.name == value } ?: CleanupStatus.FAILED

    @TypeConverter
    fun fromQuarantineSourceType(value: QuarantineSourceType): String = value.name

    @TypeConverter
    fun toQuarantineSourceType(value: String): QuarantineSourceType =
        QuarantineSourceType.entries.firstOrNull { it.name == value }
            ?: QuarantineSourceType.LOCAL_FILE
}
