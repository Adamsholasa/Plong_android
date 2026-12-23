package com.plong.core.common.storage

import android.os.Environment
import android.os.StatFs
import com.plong.core.common.format.ByteSizeFormatter
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Snapshot of real device storage metrics obtained directly from [StatFs].
 */
data class StorageInfo(
    val totalBytes: Long,
    val availableBytes: Long,
    val usedBytes: Long,
    val usedFraction: Float,
) {
    companion object {
        val EMPTY = StorageInfo(
            totalBytes = 0L,
            availableBytes = 0L,
            usedBytes = 0L,
            usedFraction = 0f,
        )
    }
}

/**
 * Helper for querying real storage capacity and calculating true freed-space deltas.
 */
@Singleton
class StorageStatsHelper @Inject constructor() {

    fun getInternalStorageInfo(): StorageInfo = getStorageInfo(Environment.getDataDirectory())

    fun getStorageInfo(directory: File): StorageInfo {
        return runCatching {
            val statFs = StatFs(directory.absolutePath)
            val totalBytes = statFs.blockCountLong * statFs.blockSizeLong
            val availableBytes = statFs.availableBlocksLong * statFs.blockSizeLong
            fromRawBytes(totalBytes = totalBytes, availableBytes = availableBytes)
        }.getOrDefault(StorageInfo.EMPTY)
    }

    companion object {
        fun fromRawBytes(totalBytes: Long, availableBytes: Long): StorageInfo {
            val safeTotal = totalBytes.coerceAtLeast(0L)
            val safeAvailable = availableBytes.coerceIn(0L, safeTotal)
            val usedBytes = (safeTotal - safeAvailable).coerceAtLeast(0L)
            return StorageInfo(
                totalBytes = safeTotal,
                availableBytes = safeAvailable,
                usedBytes = usedBytes,
                usedFraction = ByteSizeFormatter.calculateUsedFraction(
                    usedBytes = usedBytes,
                    totalBytes = safeTotal,
                ),
            )
        }

        /**
         * Returns the real non-negative delta of newly available storage space after cleanup.
         */
        fun calculateFreedDelta(
            beforeAvailableBytes: Long,
            afterAvailableBytes: Long,
        ): Long = (afterAvailableBytes - beforeAvailableBytes).coerceAtLeast(0L)
    }
}
