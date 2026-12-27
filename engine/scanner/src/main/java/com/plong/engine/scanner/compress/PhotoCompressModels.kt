package com.plong.engine.scanner.compress

enum class PhotoCompressionPreset(
    val label: String,
    val quality: Int,
    val maxDimensionPx: Int,
    val description: String,
) {
    LIGHT(
        label = "Ringan",
        quality = 85,
        maxDimensionPx = 2560,
        description = "Detail tinggi, cocok buat disimpan lama",
    ),
    BALANCED(
        label = "Seimbang",
        quality = 75,
        maxDimensionPx = 1920,
        description = "Pas buat galeri & kirim chat",
    ),
    MAX_SAVE(
        label = "Hemat Maksimal",
        quality = 62,
        maxDimensionPx = 1440,
        description = "Ukuran paling ramping untuk ruang lega",
    ),
}

data class CompressiblePhotoItem(
    val id: String,
    val name: String,
    val uriString: String,
    val displayPath: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val mimeType: String?,
    val lastModifiedEpochMs: Long,
)

data class ScaledDimensions(
    val width: Int,
    val height: Int,
)

data class CompressionSavingsSummary(
    val originalBytes: Long,
    val compressedBytes: Long,
) {
    val savedBytes: Long get() = (originalBytes - compressedBytes).coerceAtLeast(0L)
    val isSmaller: Boolean get() = compressedBytes in 1 until originalBytes
    val savedPercent: Float
        get() = if (originalBytes <= 0L || !isSmaller) {
            0f
        } else {
            (savedBytes.toFloat() / originalBytes.toFloat()) * 100f
        }
}

sealed interface PhotoCompressionOutcome {
    data class SavedCopy(
        val originalItem: CompressiblePhotoItem,
        val savedDisplayName: String,
        val savedUriString: String,
        val summary: CompressionSavingsSummary,
    ) : PhotoCompressionOutcome

    data class NotSmaller(
        val originalItem: CompressiblePhotoItem,
        val summary: CompressionSavingsSummary,
    ) : PhotoCompressionOutcome

    data class Failed(
        val originalItem: CompressiblePhotoItem,
        val reason: String,
    ) : PhotoCompressionOutcome
}
