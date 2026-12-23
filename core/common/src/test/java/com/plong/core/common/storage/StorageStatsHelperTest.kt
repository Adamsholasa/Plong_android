package com.plong.core.common.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageStatsHelperTest {

    @Test
    fun fromRawBytes_computesUsedAndFractionAccurately() {
        val info = StorageStatsHelper.fromRawBytes(
            totalBytes = 128_000_000_000L,
            availableBytes = 32_000_000_000L,
        )
        assertEquals(128_000_000_000L, info.totalBytes)
        assertEquals(32_000_000_000L, info.availableBytes)
        assertEquals(96_000_000_000L, info.usedBytes)
        assertEquals(0.75f, info.usedFraction, 0.0001f)
    }

    @Test
    fun calculateFreedDelta_clampsNegativeDeltaToZero() {
        assertEquals(500_000L, StorageStatsHelper.calculateFreedDelta(1_000_000L, 1_500_000L))
        assertEquals(0L, StorageStatsHelper.calculateFreedDelta(1_500_000L, 1_000_000L))
        assertEquals(0L, StorageStatsHelper.calculateFreedDelta(1_000_000L, 1_000_000L))
    }
}
