package com.plong.engine.scanner.deep

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaQuickFilterPolicyTest {

    private val nowMs = 1_700_000_000_000L

    @Test
    fun isScreenshotPathOrName_matchesStandardAndroidFormats() {
        assertTrue(MediaQuickFilterPolicy.isScreenshotPathOrName("Pictures/Screenshots/", "IMG_1.png"))
        assertTrue(MediaQuickFilterPolicy.isScreenshotPathOrName("DCIM/Screenshots/", "file.jpg"))
        assertTrue(MediaQuickFilterPolicy.isScreenshotPathOrName("DCIM/Camera/", "Screenshot_20261201.png"))
        assertTrue(MediaQuickFilterPolicy.isScreenshotPathOrName("", "scr_001.jpg"))
        assertFalse(MediaQuickFilterPolicy.isScreenshotPathOrName("DCIM/Camera/", "IMG_20261201.jpg"))
        assertFalse(MediaQuickFilterPolicy.isScreenshotPathOrName("Download/", "laporan.pdf"))
    }

    @Test
    fun matchesOldScreenshot_enforcesAgeThresholdCorrectly() {
        val days31Ago = nowMs - (31L * MediaQuickFilterPolicy.DAY_MILLIS)
        val days10Ago = nowMs - (10L * MediaQuickFilterPolicy.DAY_MILLIS)
        val days95Ago = nowMs - (95L * MediaQuickFilterPolicy.DAY_MILLIS)

        assertTrue(
            MediaQuickFilterPolicy.matchesOldScreenshot(
                relativePath = "Pictures/Screenshots/",
                fileName = "a.png",
                lastModifiedEpochMs = days31Ago,
                minAgeDays = 30,
                nowEpochMs = nowMs,
            ),
        )
        assertFalse(
            MediaQuickFilterPolicy.matchesOldScreenshot(
                relativePath = "Pictures/Screenshots/",
                fileName = "a.png",
                lastModifiedEpochMs = days10Ago,
                minAgeDays = 30,
                nowEpochMs = nowMs,
            ),
        )
        assertFalse(
            MediaQuickFilterPolicy.matchesOldScreenshot(
                relativePath = "Pictures/Screenshots/",
                fileName = "a.png",
                lastModifiedEpochMs = days31Ago,
                minAgeDays = 90,
                nowEpochMs = nowMs,
            ),
        )
        assertTrue(
            MediaQuickFilterPolicy.matchesOldScreenshot(
                relativePath = "Pictures/Screenshots/",
                fileName = "a.png",
                lastModifiedEpochMs = days95Ago,
                minAgeDays = 90,
                nowEpochMs = nowMs,
            ),
        )
    }

    @Test
    fun matchesLargeVideo_checksVideoMimeAndThreshold() {
        val threshold = 50_000_000L
        assertTrue(MediaQuickFilterPolicy.matchesLargeVideo("video/mp4", 60_000_000L, threshold))
        assertFalse(MediaQuickFilterPolicy.matchesLargeVideo("video/mp4", 20_000_000L, threshold))
        assertFalse(MediaQuickFilterPolicy.matchesLargeVideo("image/jpeg", 80_000_000L, threshold))
    }
}
