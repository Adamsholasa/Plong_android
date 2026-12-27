package com.plong.engine.scanner.model

import android.net.Uri
import com.plong.core.database.model.CleanupStatus

enum class QuickCleanCategory(val label: String) {
    APP_CACHE("Cache Aplikasi"),
    TEMP_AND_LOG("File Temp & Log"),
    THUMBNAIL("Cache Thumbnail"),
    LEFTOVER_APK("APK Bekas"),
}

data class QuickCleanItem(
    val id: String,
    val name: String,
    val displayPath: String,
    val uriString: String?,
    val filePath: String?,
    val sizeBytes: Long,
    val lastModifiedEpochMs: Long,
    val category: QuickCleanCategory,
    val isSafDocument: Boolean = false,
    val mimeType: String? = null,
)

data class QuickCleanScanResult(
    val items: List<QuickCleanItem>,
    val totalBytes: Long,
    val scannedAtEpochMs: Long,
)

enum class SocialPlatform(
    val label: String,
    val defaultSafRelativePath: String,
) {
    WHATSAPP(
        label = "WhatsApp",
        defaultSafRelativePath = "Android/media/com.whatsapp/WhatsApp/Media",
    ),
    TELEGRAM(
        label = "Telegram",
        defaultSafRelativePath = "Android/media/org.telegram.messenger/Telegram",
    ),
}

enum class SocialMediaCategory(val label: String) {
    VIDEO("Video"),
    IMAGE("Gambar"),
    VOICE_NOTE_AUDIO("Voice Note"),
    DOCUMENT("Dokumen"),
    STICKER_GIF("Stiker/GIF"),
    SENT("Sent"),
}

data class SocialMediaItem(
    val id: String,
    val name: String,
    val uriString: String,
    val displayPath: String,
    val sizeBytes: Long,
    val lastModifiedEpochMs: Long,
    val mimeType: String?,
    val platform: SocialPlatform,
    val category: SocialMediaCategory,
    val isSafDocument: Boolean,
)

enum class DeepCleanCategory(val label: String) {
    LARGE_FILE("File Besar"),
    EMPTY_FOLDER("Folder Kosong"),
    RESIDUAL("Residual"),
}

data class DeepCleanItem(
    val id: String,
    val name: String,
    val displayPath: String,
    val uriString: String?,
    val filePath: String?,
    val sizeBytes: Long,
    val lastModifiedEpochMs: Long,
    val category: DeepCleanCategory,
    val mimeType: String? = null,
    val isSafDocument: Boolean = false,
)

/**
 * Strictly separates the three distinct storage measurements (Phase 3A):
 * - [estimatedTargetBytes]: sum of target sizes estimated before deletion started.
 * - [reportedBytesDeleted]: verified bytes reported deleted by file/URI deletion operations.
 * - [measuredStorageDeltaBytes]: raw StatFs free-space delta before vs after (can be affected by other apps).
 * - [cacheTrimDeltaBytes]: StatFs delta measured specifically during Shizuku `pm trim-caches` or own-cache trim.
 */
data class StorageMeasurementSummary(
    val estimatedTargetBytes: Long,
    val reportedBytesDeleted: Long,
    val measuredStorageDeltaBytes: Long,
    val cacheTrimDeltaBytes: Long = 0L,
) {
    val hasStatFsDelta: Boolean get() = measuredStorageDeltaBytes > 0L

    /**
     * Verified bytes to highlight as primary file-deletion figure — NEVER conflates StatFs delta
     * with per-file deleted bytes.
     */
    val primaryReportedBytes: Long
        get() = reportedBytesDeleted.coerceAtLeast(0L)
}

data class CleanupExecutionResult(
    val deletedItemsCount: Int,
    val skippedItemsCount: Int,
    val failedItemsCount: Int,
    val estimatedTargetBytes: Long = 0L,
    val reportedBytesDeleted: Long,
    val measuredStorageDeltaBytes: Long,
    val cacheTrimDeltaBytes: Long = 0L,
    val requiresUserConfirmationUris: List<Uri> = emptyList(),
    val status: CleanupStatus,
    val manualAppInfoHint: Boolean = false,
    val failedTargetNames: List<String> = emptyList(),
    val unsupportedNonMediaCount: Int = 0,
    val cacheTrimFailureReason: com.plong.engine.privilege.CacheTrimFailureReason =
        com.plong.engine.privilege.CacheTrimFailureReason.NONE,
    val cacheTrimExitCode: Int? = null,
    val cacheTrimFailureNote: String? = null,
) {
    val storageMeasurement: StorageMeasurementSummary
        get() = StorageMeasurementSummary(
            estimatedTargetBytes = estimatedTargetBytes,
            reportedBytesDeleted = reportedBytesDeleted,
            measuredStorageDeltaBytes = measuredStorageDeltaBytes,
            cacheTrimDeltaBytes = cacheTrimDeltaBytes,
        )
}
