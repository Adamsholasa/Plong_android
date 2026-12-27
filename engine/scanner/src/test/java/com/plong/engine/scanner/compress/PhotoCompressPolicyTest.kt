package com.plong.engine.scanner.compress

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoCompressPolicyTest {

    @Test
    fun presets_matchRequiredQualityAndMaxDimension() {
        assertEquals(85, PhotoCompressionPreset.LIGHT.quality)
        assertEquals(2560, PhotoCompressionPreset.LIGHT.maxDimensionPx)
        assertEquals(75, PhotoCompressionPreset.BALANCED.quality)
        assertEquals(1920, PhotoCompressionPreset.BALANCED.maxDimensionPx)
        assertEquals(62, PhotoCompressionPreset.MAX_SAVE.quality)
        assertEquals(1440, PhotoCompressionPreset.MAX_SAVE.maxDimensionPx)
    }

    @Test
    fun computeScaledDimensions_preservesAspectRatioAndNeverUpscales() {
        val landscape = PhotoCompressPolicy.computeScaledDimensions(4000, 3000, 1920)
        assertEquals(1920, landscape.width)
        assertEquals(1440, landscape.height)

        val portrait = PhotoCompressPolicy.computeScaledDimensions(3000, 4000, 1440)
        assertEquals(1080, portrait.width)
        assertEquals(1440, portrait.height)

        val small = PhotoCompressPolicy.computeScaledDimensions(1200, 800, 2560)
        assertEquals(1200, small.width)
        assertEquals(800, small.height)
    }

    @Test
    fun savingsAndAcceptGuard_rejectOutputsNotSmallerThanOriginal() {
        assertFalse(PhotoCompressPolicy.shouldAcceptCompressedOutput(originalBytes = 2_000_000L, compressedBytes = 2_000_000L))
        assertFalse(PhotoCompressPolicy.shouldAcceptCompressedOutput(originalBytes = 2_000_000L, compressedBytes = 2_200_000L))
        assertFalse(PhotoCompressPolicy.shouldAcceptCompressedOutput(originalBytes = 2_000_000L, compressedBytes = 0L))
        assertTrue(PhotoCompressPolicy.shouldAcceptCompressedOutput(originalBytes = 2_000_000L, compressedBytes = 900_000L))

        val summary = PhotoCompressPolicy.computeSavings(originalBytes = 2_000_000L, compressedBytes = 500_000L)
        assertTrue(summary.isSmaller)
        assertEquals(1_500_000L, summary.savedBytes)
        assertEquals(75f, summary.savedPercent, 0.01f)

        val worse = PhotoCompressPolicy.computeSavings(originalBytes = 1_000_000L, compressedBytes = 1_200_000L)
        assertFalse(worse.isSmaller)
        assertEquals(0L, worse.savedBytes)
        assertEquals(0f, worse.savedPercent, 0.01f)
    }

    @Test
    fun buildOutputFileName_appendsPlongSuffixWithoutDuplicating() {
        assertEquals("IMG_001_plong.webp", PhotoCompressPolicy.buildOutputFileName("IMG_001.jpg", "webp"))
        assertEquals("IMG_001_plong.jpg", PhotoCompressPolicy.buildOutputFileName("IMG_001_plong.png", "jpg"))
    }
}
