package com.plong.engine.scanner.compress

import kotlin.math.roundToInt

/**
 * Pure JVM-testable rules for offline photo compression presets, aspect-preserving downscale math,
 * non-destructive output naming, and honest savings validation (FR-28).
 */
object PhotoCompressPolicy {

    const val MIN_COMPRESS_PHOTO_BYTES: Long = 1024L * 1024L // strictly > 1 MB
    val SUPPORTED_MIME_TYPES: Set<String> = setOf("image/jpeg", "image/jpg", "image/png", "image/webp")

    fun isSupportedPhotoMime(mimeType: String?, fileName: String): Boolean {
        val m = mimeType?.trim()?.lowercase().orEmpty()
        if (m in SUPPORTED_MIME_TYPES) return true
        val n = fileName.trim().lowercase()
        return n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp")
    }

    /**
     * Scales `(width, height)` down so the longest side does not exceed [maxDimensionPx] while
     * preserving aspect ratio and never upscaling smaller images.
     */
    fun computeScaledDimensions(
        width: Int,
        height: Int,
        maxDimensionPx: Int,
    ): ScaledDimensions {
        if (width <= 0 || height <= 0 || maxDimensionPx <= 0) {
            return ScaledDimensions(width.coerceAtLeast(1), height.coerceAtLeast(1))
        }
        val longest = maxOf(width, height)
        if (longest <= maxDimensionPx) {
            return ScaledDimensions(width, height)
        }
        val ratio = maxDimensionPx.toDouble() / longest.toDouble()
        val newW = (width * ratio).roundToInt().coerceAtLeast(1)
        val newH = (height * ratio).roundToInt().coerceAtLeast(1)
        return ScaledDimensions(newW, newH)
    }

    fun buildOutputFileName(
        originalName: String,
        outputExtension: String = "webp",
    ): String {
        val clean = originalName.trim().ifEmpty { "foto" }
        val dot = clean.lastIndexOf('.')
        val base = if (dot > 0) clean.substring(0, dot) else clean
        val safeBase = base.removeSuffix("_plong")
        val ext = outputExtension.trim().trimStart('.').lowercase().ifEmpty { "webp" }
        return "${safeBase}_plong.$ext"
    }

    fun shouldAcceptCompressedOutput(
        originalBytes: Long,
        compressedBytes: Long,
    ): Boolean = originalBytes > 0L && compressedBytes > 0L && compressedBytes < originalBytes

    fun computeSavings(
        originalBytes: Long,
        compressedBytes: Long,
    ): CompressionSavingsSummary = CompressionSavingsSummary(
        originalBytes = originalBytes.coerceAtLeast(0L),
        compressedBytes = compressedBytes.coerceAtLeast(0L),
    )
}
