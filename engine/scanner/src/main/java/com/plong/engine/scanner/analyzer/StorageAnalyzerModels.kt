package com.plong.engine.scanner.analyzer

import com.plong.core.common.permission.MediaPermissionSnapshot

enum class StorageCategoryType(val label: String) {
    VIDEO("Video"),
    IMAGE("Foto"),
    AUDIO("Audio"),
    DOCUMENT_DOWNLOAD("Dokumen & Unduhan"),
    APK("File APK"),
    SYSTEM_OTHER("Sistem & Lainnya"),
}

data class StorageCategorySlice(
    val type: StorageCategoryType,
    val bytes: Long,
    val itemCount: Int,
    val fractionOfUsed: Float,
)

/**
 * Normalized Treemap rectangle in `[0f..1f]` space computed by [StorageAnalyzerPolicy].
 */
data class TreemapRect(
    val slice: StorageCategorySlice,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val area: Float get() = width * height
}

data class AppStorageEntry(
    val packageName: String,
    val appLabel: String,
    val appBytes: Long,
    val dataBytes: Long,
    val cacheBytes: Long,
) {
    val totalBytes: Long get() = (appBytes + dataBytes + cacheBytes).coerceAtLeast(0L)
}

data class StorageAnalysisResult(
    val totalBytes: Long,
    val usedBytes: Long,
    val availableBytes: Long,
    val categories: List<StorageCategorySlice>,
    val treemapRects: List<TreemapRect>,
    val mediaPermission: MediaPermissionSnapshot,
    val usageAccessGranted: Boolean,
    val appEntries: List<AppStorageEntry>,
    val scannedAtMs: Long,
)
