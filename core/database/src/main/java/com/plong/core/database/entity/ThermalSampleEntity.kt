package com.plong.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "thermal_samples",
    indices = [
        Index(value = ["recordedAt"]),
    ],
)
data class ThermalSampleEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val temperatureC: Float,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val recordedAt: Long,
)
