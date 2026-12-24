package com.plong.engine.scanner.model

import com.plong.core.database.model.CleanupStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageMeasurementSummaryTest {

    @Test
    fun cleanupExecutionResult_keepsEstimatedReportedAndStatFsDeltaStrictlySeparate() {
        val result = CleanupExecutionResult(
            deletedItemsCount = 2,
            skippedItemsCount = 1,
            failedItemsCount = 0,
            estimatedTargetBytes = 15_000_000L,
            reportedBytesDeleted = 10_000_000L,
            measuredStorageDeltaBytes = 42_000_000L, // inflated by another app deleting files concurrently
            cacheTrimDeltaBytes = 0L,
            status = CleanupStatus.PARTIAL,
        )

        val summary = result.storageMeasurement
        assertEquals(15_000_000L, summary.estimatedTargetBytes)
        assertEquals(10_000_000L, summary.reportedBytesDeleted)
        assertEquals(42_000_000L, summary.measuredStorageDeltaBytes)
        // Primary reported bytes MUST remain the verified file deletion figure, NOT the noisy StatFs delta.
        assertEquals(10_000_000L, summary.primaryReportedBytes)
        assertTrue(summary.hasStatFsDelta)
    }

    @Test
    fun zeroStatFsDelta_doesNotEraseVerifiedReportedBytesDeleted() {
        val result = CleanupExecutionResult(
            deletedItemsCount = 3,
            skippedItemsCount = 0,
            failedItemsCount = 0,
            estimatedTargetBytes = 8_000_000L,
            reportedBytesDeleted = 8_000_000L,
            measuredStorageDeltaBytes = 0L, // e.g., background download consumed free space during cleanup
            status = CleanupStatus.SUCCESS,
        )

        val summary = result.storageMeasurement
        assertEquals(8_000_000L, summary.primaryReportedBytes)
        assertEquals(0L, summary.measuredStorageDeltaBytes)
        assertFalse(summary.hasStatFsDelta)
    }
}
