package com.plong.engine.scanner.duplicates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class DuplicateDetectionPolicyTest {

    @Test
    fun groupByIdenticalSize_ignoresFilesAtOrBelow1Kb() {
        val items = listOf(
            sampleItem("a", 1024L),
            sampleItem("b", 1024L),
            sampleItem("c", 2048L),
            sampleItem("d", 2048L),
            sampleItem("e", 4096L),
        )
        val groups = DuplicateDetectionPolicy.groupByIdenticalSize(items)
        assertEquals(1, groups.size)
        assertTrue(2048L in groups)
    }

    @Test
    fun partialAndStreamingSha256_distinguishFilesWithSameHeadTailButDifferentMiddle() {
        val head = ByteArray(4096) { 0x11 }
        val tail = ByteArray(4096) { 0x22 }
        val midA = ByteArray(4096) { 0x33 }
        val midB = ByteArray(4096) { 0x44 }

        val fileA = head + midA + tail
        val fileB = head + midB + tail

        // Same partial hash (4KB head + 4KB tail)
        val partialA = DuplicateDetectionPolicy.computePartialSha256(head, tail, fileA.size.toLong())
        val partialB = DuplicateDetectionPolicy.computePartialSha256(head, tail, fileB.size.toLong())
        assertEquals(partialA, partialB)

        // Full streaming SHA-256 (64KB buffer) MUST distinguish them!
        val fullA = DuplicateDetectionPolicy.computeStreamingSha256(ByteArrayInputStream(fileA))
        val fullB = DuplicateDetectionPolicy.computeStreamingSha256(ByteArrayInputStream(fileB))
        assertFalse(fullA == fullB)

        val fullACopy = DuplicateDetectionPolicy.computeStreamingSha256(ByteArrayInputStream(fileA.copyOf()))
        assertEquals(fullA, fullACopy)
    }

    @Test
    fun dHashAndGrouping_clusterWithinHammingDistance6() {
        val base = DoubleArray(9 * 8) { i -> (i % 9).toDouble() * 10.0 }
        val hashBase = DuplicateDetectionPolicy.computeDHash64(base)
        val hashNear = hashBase xor 0b10101L // distance = 3 <= 6
        val hashFar = hashBase.inv() // distance = 64 > 6

        val items = listOf(
            sampleItem("orig", 5000L, dHash = hashBase, modified = 100L),
            sampleItem("near", 5100L, dHash = hashNear, modified = 200L),
            sampleItem("far", 5200L, dHash = hashFar, modified = 300L),
        )

        assertEquals(3, DuplicateDetectionPolicy.hammingDistance64(hashBase, hashNear))
        assertEquals(64, DuplicateDetectionPolicy.hammingDistance64(hashBase, hashFar))

        val groups = DuplicateDetectionPolicy.groupSimilarByDHash(items, maxDistance = 6)
        assertEquals(1, groups.size)
        assertEquals(listOf("orig", "near"), groups[0].items.map { it.id })
        assertEquals("orig", groups[0].referenceItemId)
    }

    @Test
    fun laplacianVariance_distinguishesSharpEdgesFromBlurryFlatImage() {
        val w = 32
        val h = 32
        val flat = DoubleArray(w * h) { 128.0 }
        val sharp = DoubleArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if ((x + y) % 2 == 0) 255.0 else 0.0
        }

        val flatVar = DuplicateDetectionPolicy.computeLaplacianVariance(flat, w, h)
        val sharpVar = DuplicateDetectionPolicy.computeLaplacianVariance(sharp, w, h)

        assertTrue(DuplicateDetectionPolicy.isBlurry(flatVar))
        assertFalse(DuplicateDetectionPolicy.isBlurry(sharpVar))
        assertTrue(sharpVar > flatVar)
    }

    @Test
    fun safetyGateAndSmartSelect_blockProtectedAndAlwaysKeepOneOriginal() {
        val wl = setOf("content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FPenting")
        assertFalse(
            DuplicateDetectionPolicy.isSafeCandidate(
                "Android/media/com.whatsapp/WhatsApp/Databases/msgstore.db.crypt14",
                "msgstore.db.crypt14",
                wl,
            ),
        )
        assertFalse(
            DuplicateDetectionPolicy.isSafeCandidate(
                "Documents/Penting/foto.jpg",
                "foto.jpg",
                wl,
            ),
        )
        assertTrue(
            DuplicateDetectionPolicy.isSafeCandidate(
                "DCIM/Camera/IMG_001.jpg",
                "IMG_001.jpg",
                wl,
            ),
        )

        val group = DuplicateGroup(
            groupId = "g1",
            kind = DuplicateGroupKind.EXACT,
            items = listOf(
                sampleItem("keep", 5000L, modified = 100L),
                sampleItem("copy1", 5000L, modified = 200L),
                sampleItem("copy2", 5000L, modified = 300L),
            ),
            referenceItemId = "keep",
        )
        val selected = DuplicateDetectionPolicy.selectSmartCopies(group)
        assertEquals(setOf("copy1", "copy2"), selected)
        assertFalse("Original item must always remain unselected", group.referenceItemId in selected)
    }

    @Test
    fun sortOriginalFirst_prefersOldestThenShortestPath() {
        val newerLong = sampleItem("b", 5000L, modified = 200L).copy(displayPath = "Download/Backup/Nested/b.jpg")
        val olderLong = sampleItem("a_long", 5000L, modified = 100L).copy(displayPath = "Download/Subfolder/a.jpg")
        val olderShort = sampleItem("a_short", 5000L, modified = 100L).copy(displayPath = "DCIM/a.jpg")

        val ordered = DuplicateDetectionPolicy.sortOriginalFirst(listOf(newerLong, olderLong, olderShort))
        assertEquals(listOf("a_short", "a_long", "b"), ordered.map { it.id })
    }

    private fun sampleItem(
        id: String,
        size: Long,
        dHash: Long? = null,
        modified: Long = 100L,
    ) = DuplicateCandidateItem(
        id = id,
        name = "$id.jpg",
        uriString = "content://media/external/images/media/$id",
        displayPath = "DCIM/Camera/$id.jpg",
        sizeBytes = size,
        lastModifiedEpochMs = modified,
        mimeType = "image/jpeg",
        width = 1080,
        height = 1920,
        isImage = true,
        dHash = dHash,
    )
}
