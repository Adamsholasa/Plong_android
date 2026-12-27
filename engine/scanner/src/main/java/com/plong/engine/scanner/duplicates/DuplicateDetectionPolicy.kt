package com.plong.engine.scanner.duplicates

import com.plong.core.common.safety.ChatDatabaseSafetyPolicy
import com.plong.core.common.safety.WhitelistMatcher
import java.io.InputStream
import java.security.MessageDigest

/**
 * Pure JVM-testable algorithms and safety gates for exact duplicate detection (size -> partial
 * SHA-256 4KB+4KB -> full streaming SHA-256 64KB), perceptual `dHash` 64-bit similarity, and
 * conservative Laplacian-variance blur scoring (FR-27).
 */
object DuplicateDetectionPolicy {

    const val MIN_DUPLICATE_SIZE_BYTES: Long = 1024L // strictly > 1 KB
    const val PARTIAL_HASH_CHUNK_BYTES: Int = 4 * 1024 // 4 KB head + 4 KB tail
    const val FULL_HASH_BUFFER_BYTES: Int = 64 * 1024 // 64 KB streaming buffer
    const val DHASH_WIDTH: Int = 9
    const val DHASH_HEIGHT: Int = 8
    const val DHASH_MAX_HAMMING_DISTANCE: Int = 6
    const val BLUR_MAX_DIMENSION_PX: Int = 256
    const val CONSERVATIVE_BLUR_VARIANCE_THRESHOLD: Double = 55.0

    /**
     * Blocks WhatsApp/Telegram chat databases, backups, and user-whitelisted paths BEFORE any item
     * can enter duplicate, similar, or blur candidate lists.
     */
    fun isSafeCandidate(
        pathOrUri: String,
        displayName: String,
        latestWhitelist: Set<String>,
    ): Boolean {
        if (ChatDatabaseSafetyPolicy.isProtectedChatOrDatabase(pathOrUri, displayName)) return false
        if (WhitelistMatcher.isWhitelisted(pathOrUri, latestWhitelist)) return false
        return true
    }

    /**
     * Stage 1: Group items strictly larger than 1 KB by identical byte size.
     */
    fun groupByIdenticalSize(
        items: List<DuplicateCandidateItem>,
    ): Map<Long, List<DuplicateCandidateItem>> {
        return items
            .filter { it.sizeBytes > MIN_DUPLICATE_SIZE_BYTES }
            .groupBy { it.sizeBytes }
            .filterValues { it.size >= 2 }
    }

    /**
     * Computes partial SHA-256 from first 4 KB + last 4 KB (plus size bytes for extra separation).
     */
    fun computePartialSha256(
        headBytes: ByteArray,
        tailBytes: ByteArray,
        totalSizeBytes: Long,
    ): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(headBytes)
        digest.update(tailBytes)
        val sizeBytes = ByteArray(8) { i -> ((totalSizeBytes ushr (i * 8)) and 0xFFL).toByte() }
        digest.update(sizeBytes)
        return digest.digest().toHexString()
    }

    /**
     * Stage 3: Full streaming SHA-256 using a 64 KB buffer. Invokes [onCheckCancel] between chunks.
     */
    fun computeStreamingSha256(
        input: InputStream,
        onCheckCancel: () -> Unit = {},
    ): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(FULL_HASH_BUFFER_BYTES)
        while (true) {
            onCheckCancel()
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().toHexString()
    }

    /**
     * Computes a 64-bit difference hash (`dHash`) from a `9x8` row-major grayscale luminance array.
     */
    fun computeDHash64(gray9x8: DoubleArray): Long {
        require(gray9x8.size >= DHASH_WIDTH * DHASH_HEIGHT) {
            "dHash requires at least ${DHASH_WIDTH * DHASH_HEIGHT} grayscale samples, got ${gray9x8.size}"
        }
        var hash = 0L
        var bit = 0
        for (y in 0 until DHASH_HEIGHT) {
            val rowOffset = y * DHASH_WIDTH
            for (x in 0 until DHASH_WIDTH - 1) {
                if (gray9x8[rowOffset + x] > gray9x8[rowOffset + x + 1]) {
                    hash = hash or (1L shl bit)
                }
                bit++
            }
        }
        return hash
    }

    fun hammingDistance64(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /**
     * Anchor-based perceptual grouping so unrelated photos cannot chain through transitive edges.
     */
    fun groupSimilarByDHash(
        items: List<DuplicateCandidateItem>,
        maxDistance: Int = DHASH_MAX_HAMMING_DISTANCE,
    ): List<DuplicateGroup> {
        val hashed = items
            .filter { it.dHash != null }
            .sortedWith(
                compareByDescending<DuplicateCandidateItem> { it.width.toLong() * it.height.toLong() }
                    .thenBy { it.lastModifiedEpochMs },
            )

        val assignedIds = HashSet<String>()
        val groups = mutableListOf<DuplicateGroup>()

        for (i in hashed.indices) {
            val anchor = hashed[i]
            if (anchor.id in assignedIds) continue
            val anchorHash = anchor.dHash ?: continue

            val members = mutableListOf(anchor)
            var maxDistSeen = 0
            for (j in i + 1 until hashed.size) {
                val candidate = hashed[j]
                if (candidate.id in assignedIds) continue
                val candidateHash = candidate.dHash ?: continue
                val dist = hammingDistance64(anchorHash, candidateHash)
                if (dist <= maxDistance) {
                    members.add(candidate)
                    if (dist > maxDistSeen) maxDistSeen = dist
                }
            }

            if (members.size >= 2) {
                members.forEach { assignedIds.add(it.id) }
                val ordered = sortOriginalFirst(members)
                groups.add(
                    DuplicateGroup(
                        groupId = "sim_${anchor.id}",
                        kind = DuplicateGroupKind.SIMILAR,
                        items = ordered,
                        referenceItemId = ordered.first().id,
                        maxHammingDistance = maxDistSeen,
                    ),
                )
            }
        }
        return groups.sortedByDescending { it.reclaimableBytes }
    }

    /**
     * Computes variance of the 3x3 discrete Laplacian operator over a row-major grayscale image.
     * Higher variance = sharper edges; lower variance = blurrier / flatter image.
     */
    fun computeLaplacianVariance(
        gray: DoubleArray,
        width: Int,
        height: Int,
    ): Double {
        if (width < 3 || height < 3 || gray.size < width * height) return Double.MAX_VALUE
        var count = 0L
        var sum = 0.0
        var sumSq = 0.0

        for (y in 1 until height - 1) {
            val row = y * width
            for (x in 1 until width - 1) {
                val center = gray[row + x]
                val lap = gray[row - width + x] +
                    gray[row + width + x] +
                    gray[row + x - 1] +
                    gray[row + x + 1] -
                    (4.0 * center)
                sum += lap
                sumSq += lap * lap
                count++
            }
        }

        if (count == 0L) return Double.MAX_VALUE
        val mean = sum / count.toDouble()
        return (sumSq / count.toDouble() - mean * mean).coerceAtLeast(0.0)
    }

    fun isBlurry(
        laplacianVariance: Double,
        threshold: Double = CONSERVATIVE_BLUR_VARIANCE_THRESHOLD,
    ): Boolean = laplacianVariance < threshold

    /**
     * Smart selection keeps the chosen reference/original item unchecked and returns ONLY copy IDs.
     * Always guarantees at least 1 item remains unselected in any group.
     */
    fun selectSmartCopies(group: DuplicateGroup): Set<String> {
        if (group.items.size <= 1) return emptySet()
        val keepId = if (group.items.any { it.id == group.referenceItemId }) {
            group.referenceItemId
        } else {
            sortOriginalFirst(group.items).first().id
        }
        return group.items.asSequence()
            .map { it.id }
            .filter { it != keepId }
            .toSet()
    }

    fun sortOriginalFirst(items: List<DuplicateCandidateItem>): List<DuplicateCandidateItem> =
        items.sortedWith(
            compareByDescending<DuplicateCandidateItem> { it.width.toLong() * it.height.toLong() }
                .thenBy { it.lastModifiedEpochMs.takeIf { ts -> ts > 0L } ?: Long.MAX_VALUE }
                .thenBy { it.displayPath.length }
                .thenBy { it.displayPath }
                .thenBy { it.id },
        )

    private fun ByteArray.toHexString(): String {
        val hex = CharArray(size * 2)
        val digits = "0123456789abcdef"
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            hex[i * 2] = digits[v ushr 4]
            hex[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hex)
    }
}
