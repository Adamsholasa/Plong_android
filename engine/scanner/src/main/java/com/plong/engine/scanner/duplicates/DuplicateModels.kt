package com.plong.engine.scanner.duplicates

import com.plong.core.common.permission.MediaPermissionSnapshot

enum class DuplicateGroupKind {
    EXACT,
    SIMILAR,
}

enum class VisualScanScope(
    val label: String,
    val maxPhotos: Int?,
) {
    RECENT_300("300 foto terbaru", 300),
    ALL("Semua foto", null),
}

data class DuplicateCandidateItem(
    val id: String,
    val name: String,
    val uriString: String,
    val displayPath: String,
    val sizeBytes: Long,
    val lastModifiedEpochMs: Long,
    val mimeType: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val isImage: Boolean = false,
    val dHash: Long? = null,
    val blurVariance: Double? = null,
)

data class DuplicateGroup(
    val groupId: String,
    val kind: DuplicateGroupKind,
    val items: List<DuplicateCandidateItem>,
    val referenceItemId: String,
    val maxHammingDistance: Int = 0,
) {
    val reclaimableBytes: Long
        get() = items.filter { it.id != referenceItemId }.sumOf { it.sizeBytes.coerceAtLeast(0L) }
}

data class DuplicateScanProgress(
    val stageLabel: String,
    val processedCount: Int,
    val totalCount: Int,
    val foundExactGroupsCount: Int = 0,
    val foundSimilarGroupsCount: Int = 0,
    val foundBlurryCount: Int = 0,
    val totalAvailablePhotos: Int = 0,
)

data class DuplicateScanResult(
    val exactGroups: List<DuplicateGroup>,
    val similarGroups: List<DuplicateGroup>,
    val blurryPhotos: List<DuplicateCandidateItem>,
    val mediaPermission: MediaPermissionSnapshot,
    val totalScannedCount: Int,
    val scannedAtMs: Long,
)
