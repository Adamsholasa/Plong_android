package com.plong.engine.scanner.analyzer

/**
 * Pure JVM-testable math for category aggregation and area-proportional Treemap layout (FR-26).
 */
object StorageAnalyzerPolicy {

    fun buildCategorySlices(
        usedBytes: Long,
        videoBytes: Long,
        videoCount: Int,
        imageBytes: Long,
        imageCount: Int,
        audioBytes: Long,
        audioCount: Int,
        documentBytes: Long,
        documentCount: Int,
        apkBytes: Long,
        apkCount: Int,
    ): List<StorageCategorySlice> {
        val safeUsed = usedBytes.coerceAtLeast(0L)
        val safeVideo = videoBytes.coerceAtLeast(0L)
        val safeImage = imageBytes.coerceAtLeast(0L)
        val safeAudio = audioBytes.coerceAtLeast(0L)
        val safeDoc = documentBytes.coerceAtLeast(0L)
        val safeApk = apkBytes.coerceAtLeast(0L)

        val knownMediaSum = safeVideo + safeImage + safeAudio + safeDoc + safeApk
        val systemOtherBytes = (safeUsed - knownMediaSum).coerceAtLeast(0L)
        val denominator = maxOf(safeUsed, knownMediaSum).coerceAtLeast(1L).toFloat()

        return listOf(
            StorageCategorySlice(StorageCategoryType.VIDEO, safeVideo, videoCount.coerceAtLeast(0), safeVideo / denominator),
            StorageCategorySlice(StorageCategoryType.IMAGE, safeImage, imageCount.coerceAtLeast(0), safeImage / denominator),
            StorageCategorySlice(StorageCategoryType.AUDIO, safeAudio, audioCount.coerceAtLeast(0), safeAudio / denominator),
            StorageCategorySlice(StorageCategoryType.DOCUMENT_DOWNLOAD, safeDoc, documentCount.coerceAtLeast(0), safeDoc / denominator),
            StorageCategorySlice(StorageCategoryType.APK, safeApk, apkCount.coerceAtLeast(0), safeApk / denominator),
            StorageCategorySlice(StorageCategoryType.SYSTEM_OTHER, systemOtherBytes, 0, systemOtherBytes / denominator),
        ).sortedByDescending { it.bytes }
    }

    /**
     * Computes a non-overlapping, balanced binary-split Treemap inside `[0f..1f] x [0f..1f]`.
     * Slices with `bytes <= 0` are excluded from visual boxes.
     */
    fun computeTreemapLayout(slices: List<StorageCategorySlice>): List<TreemapRect> {
        val nonEmpty = slices
            .filter { it.bytes > 0L }
            .sortedByDescending { it.bytes }
        if (nonEmpty.isEmpty()) return emptyList()

        val out = mutableListOf<TreemapRect>()
        splitBalanced(
            items = nonEmpty,
            left = 0f,
            top = 0f,
            right = 1f,
            bottom = 1f,
            out = out,
        )
        return out
    }

    private fun splitBalanced(
        items: List<StorageCategorySlice>,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        out: MutableList<TreemapRect>,
    ) {
        if (items.isEmpty()) return
        if (items.size == 1) {
            out.add(TreemapRect(items[0], left, top, right, bottom))
            return
        }

        val total = items.sumOf { it.bytes }.coerceAtLeast(1L)
        var prefixSum = 0L
        var splitIndex = 1
        var bestDiff = Long.MAX_VALUE
        for (i in 0 until items.lastIndex) {
            prefixSum += items[i].bytes
            val diff = kotlin.math.abs((total - prefixSum) - prefixSum)
            if (diff < bestDiff) {
                bestDiff = diff
                splitIndex = i + 1
            }
        }

        val firstGroup = items.subList(0, splitIndex)
        val secondGroup = items.subList(splitIndex, items.size)
        val firstSum = firstGroup.sumOf { it.bytes }.toFloat()
        val ratio = (firstSum / total.toFloat()).coerceIn(0.05f, 0.95f)

        val width = right - left
        val height = bottom - top

        if (width >= height) {
            val midX = left + width * ratio
            splitBalanced(firstGroup, left, top, midX, bottom, out)
            splitBalanced(secondGroup, midX, top, right, bottom, out)
        } else {
            val midY = top + height * ratio
            splitBalanced(firstGroup, left, top, right, midY, out)
            splitBalanced(secondGroup, left, midY, right, bottom, out)
        }
    }

    fun sortAppsBySize(entries: List<AppStorageEntry>): List<AppStorageEntry> =
        entries.sortedByDescending { it.totalBytes }
}
