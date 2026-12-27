package com.plong.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.plong.core.database.converter.PlongTypeConverters
import com.plong.core.database.dao.CleanupHistoryDao
import com.plong.core.database.dao.QuarantineDao
import com.plong.core.database.dao.ThermalSampleDao
import com.plong.core.database.entity.CleanupHistoryEntity
import com.plong.core.database.entity.QuarantineItemEntity
import com.plong.core.database.entity.ThermalSampleEntity

@Database(
    entities = [
        CleanupHistoryEntity::class,
        ThermalSampleEntity::class,
        QuarantineItemEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(PlongTypeConverters::class)
abstract class PlongDatabase : RoomDatabase() {

    abstract fun cleanupHistoryDao(): CleanupHistoryDao

    abstract fun thermalSampleDao(): ThermalSampleDao

    abstract fun quarantineDao(): QuarantineDao

    companion object {
        const val DATABASE_NAME = "plong_db"
    }
}
