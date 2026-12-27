package com.plong.engine.scanner.analyzer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageAnalyzerPolicyTest {

    @Test
    fun buildCategorySlices_computesNonNegativeSystemOtherAndSortsDescending() {
        val slices = StorageAnalyzerPolicy.buildCategorySlices(
            usedBytes = 1000L,
            videoBytes = 300L,
            videoCount = 5,
            imageBytes = 200L,
            imageCount = 10,
            audioBytes = 100L,
            audioCount = 3,
            documentBytes = 50L,
            documentCount = 2,
            apkBytes = 50L,
            apkCount = 1,
        )

        assertEquals(StorageCategoryType.VIDEO, slices[0].type)
        assertEquals(300L, slices[0].bytes)
        val systemSlice = slices.first { it.type == StorageCategoryType.SYSTEM_OTHER }
        assertEquals(300L, systemSlice.bytes)

        // When media exceeds StatFs usedBytes (e.g. OEM reporting quirk), SYSTEM_OTHER must stay >= 0.
        val clamped = StorageAnalyzerPolicy.buildCategorySlices(
            usedBytes = 100L,
            videoBytes = 150L,
            videoCount = 1,
            imageBytes = 0L,
            imageCount = 0,
            audioBytes = 0L,
            audioCount = 0,
            documentBytes = 0L,
            documentCount = 0,
            apkBytes = 0L,
            apkCount = 0,
        )
        assertEquals(0L, clamped.first { it.type == StorageCategoryType.SYSTEM_OTHER }.bytes)
    }

    @Test
    fun computeTreemapLayout_fillsUnitSquareWithoutOutOfBoundsOrZeroAreaOverlap() {
        val slices = StorageAnalyzerPolicy.buildCategorySlices(
            usedBytes = 1000L,
            videoBytes = 400L,
            videoCount = 4,
            imageBytes = 250L,
            imageCount = 8,
            audioBytes = 150L,
            audioCount = 3,
            documentBytes = 100L,
            documentCount = 2,
            apkBytes = 0L,
            apkCount = 0,
        )

        val rects = StorageAnalyzerPolicy.computeTreemapLayout(slices)
        assertEquals("Zero-byte APK slice should be omitted from visual treemap", 5, rects.size)

        var totalArea = 0f
        rects.forEach { r ->
            assertTrue(r.left in 0f..1f)
            assertTrue(r.top in 0f..1f)
            assertTrue(r.right in 0f..1f)
            assertTrue(r.bottom in 0f..1f)
            assertTrue(r.width > 0f)
            assertTrue(r.height > 0f)
            totalArea += r.area
        }
        assertEquals(1.0f, totalArea, 0.001f)

        // Pairwise non-overlap check (tolerance 1e-4 for floating point splits)
        val eps = 1e-4f
        for (i in rects.indices) {
            for (j in i + 1 until rects.size) {
                val a = rects[i]
                val b = rects[j]
                val overlapsX = a.left < b.right - eps && a.right > b.left + eps
                val overlapsY = a.top < b.bottom - eps && a.bottom > b.top + eps
                assertTrue("Rectangles ${a.slice.type} and ${b.slice.type} must not overlap", !(overlapsX && overlapsY))
            }
        }
    }

    @Test
    fun sortAppsBySize_ordersLargestFirst() {
        val sorted = StorageAnalyzerPolicy.sortAppsBySize(
            listOf(
                AppStorageEntry("com.small", "Small", 10L, 5L, 5L),
                AppStorageEntry("com.big", "Big", 100L, 200L, 50L),
                AppStorageEntry("com.mid", "Mid", 50L, 50L, 10L),
            ),
        )
        assertEquals(listOf("com.big", "com.mid", "com.small"), sorted.map { it.packageName })
    }
}
