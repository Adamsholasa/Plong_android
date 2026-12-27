package com.plong.engine.scanner.deep

/**
 * Quick filter modes for Deep Clean (`FR-28`).
 */
enum class DeepCleanQuickFilter(val label: String) {
    NONE("Semua"),
    SCREENSHOTS_30D("Screenshot > 30 Hari"),
    SCREENSHOTS_90D("Screenshot > 90 Hari"),
    LARGE_VIDEOS("Video Besar"),
}

/**
 * Pure JVM-testable rules for Screenshot age filtering and large video classification (FR-28).
 */
object MediaQuickFilterPolicy {

    const val DAY_MILLIS: Long = 24L * 60L * 60L * 1000L

    fun isScreenshotPathOrName(relativePath: String?, fileName: String?): Boolean {
        val rel = relativePath.orEmpty().lowercase()
        val name = fileName.orEmpty().lowercase()
        return rel.contains("screenshots/") ||
            rel.contains("/screenshots") ||
            rel == "screenshots" ||
            name.startsWith("screenshot") ||
            name.startsWith("scr_") ||
            name.contains("screenshot_")
    }

    fun cutoffEpochMs(daysOld: Int, nowEpochMs: Long): Long {
        val safeDays = daysOld.coerceAtLeast(1)
        return (nowEpochMs - (safeDays * DAY_MILLIS)).coerceAtLeast(0L)
    }

    fun matchesOldScreenshot(
        relativePath: String?,
        fileName: String?,
        lastModifiedEpochMs: Long,
        minAgeDays: Int,
        nowEpochMs: Long,
    ): Boolean {
        if (!isScreenshotPathOrName(relativePath, fileName)) return false
        if (lastModifiedEpochMs <= 0L) return false
        return lastModifiedEpochMs < cutoffEpochMs(minAgeDays, nowEpochMs)
    }

    fun matchesLargeVideo(
        mimeType: String?,
        sizeBytes: Long,
        thresholdBytes: Long,
    ): Boolean {
        val isVideo = mimeType?.trim()?.lowercase()?.startsWith("video/") == true
        return isVideo && sizeBytes >= thresholdBytes.coerceAtLeast(1L)
    }
}
