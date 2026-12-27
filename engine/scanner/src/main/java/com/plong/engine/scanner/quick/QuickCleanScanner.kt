package com.plong.engine.scanner.quick

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.plong.core.common.coroutines.IoDispatcher
import com.plong.core.common.storage.StorageStatsHelper
import com.plong.core.database.dao.CleanupHistoryDao
import com.plong.core.database.entity.CleanupHistoryEntity
import com.plong.core.database.model.CleanupCategory
import com.plong.core.database.model.CleanupStatus
import com.plong.core.database.model.EngineType
import com.plong.core.datastore.PlongPreferencesDataSource
import com.plong.engine.privilege.DeletionTarget
import com.plong.engine.privilege.PrivilegeEngine
import com.plong.engine.privilege.PrivilegeMode
import com.plong.engine.scanner.model.CleanupExecutionResult
import com.plong.engine.scanner.model.QuickCleanCategory
import com.plong.engine.scanner.model.QuickCleanItem
import com.plong.engine.scanner.model.QuickCleanScanResult
import com.plong.engine.scanner.safety.SocialMediaSafetyFilter
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Scans and cleans safe junk files (app cache, .tmp/.log, thumbnail caches, leftover APKs)
 * strictly on [Dispatchers.IO] without touching personal photos or chat databases (FR-02..FR-05).
 */
@Singleton
class QuickCleanScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val privilegeEngine: PrivilegeEngine,
    private val storageStatsHelper: StorageStatsHelper,
    private val preferencesDataSource: PlongPreferencesDataSource,
    private val cleanupHistoryDao: CleanupHistoryDao,
) {

    suspend fun scan(): QuickCleanScanResult = withContext(ioDispatcher) {
        val prefs = preferencesDataSource.preferencesFlow.first()
        val whitelistUris = prefs.whitelistUris
        val items = mutableListOf<QuickCleanItem>()

        // 1. App own cache directories (always safe and accessible on API 26-35)
        scanOwnCacheDir(context.cacheDir, items)
        context.externalCacheDir?.let { scanOwnCacheDir(it, items) }

        // 2. Shared storage safe junk via MediaStore (temp, log, thumbnail cache, leftover APK)
        scanMediaStoreSafeJunk(whitelistUris, items)

        val sorted = items
            .distinctBy { it.id }
            .sortedByDescending { it.sizeBytes }

        QuickCleanScanResult(
            items = sorted,
            totalBytes = sorted.sumOf { it.sizeBytes },
            scannedAtEpochMs = System.currentTimeMillis(),
        )
    }

    suspend fun clean(items: List<QuickCleanItem>): CleanupExecutionResult =
        withContext(ioDispatcher) {
            if (items.isEmpty()) {
                return@withContext CleanupExecutionResult(
                    deletedItemsCount = 0,
                    skippedItemsCount = 0,
                    failedItemsCount = 0,
                    estimatedTargetBytes = 0L,
                    reportedBytesDeleted = 0L,
                    measuredStorageDeltaBytes = 0L,
                    status = CleanupStatus.SUCCESS,
                )
            }

            val estimatedTargetBytes = items.sumOf { it.sizeBytes.coerceAtLeast(0L) }

            // Phase 1D + 3C: Always re-fetch latest whitelist right before execution without swallowing CancellationException.
            val latestWhitelist = com.plong.core.common.coroutines.runCatchingCancellable {
                preferencesDataSource.preferencesFlow.first().whitelistUris
            }.getOrElse {
                return@withContext CleanupExecutionResult(
                    deletedItemsCount = 0,
                    skippedItemsCount = 0,
                    failedItemsCount = items.size,
                    estimatedTargetBytes = estimatedTargetBytes,
                    reportedBytesDeleted = 0L,
                    measuredStorageDeltaBytes = 0L,
                    status = CleanupStatus.FAILED,
                )
            }

            val beforeAvailable = storageStatsHelper.getInternalStorageInfo().availableBytes
            val safeItems = mutableListOf<QuickCleanItem>()
            var preFilteredSkippedCount = 0

            for (item in items) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val primaryIdentifier = item.filePath ?: item.uriString ?: item.displayPath
                val isProtected =
                    !SocialMediaSafetyFilter.isSafeForSocialMediaCleanup(primaryIdentifier, item.name) ||
                        !SocialMediaSafetyFilter.isSafeForSocialMediaCleanup(item.displayPath, item.name) ||
                        SocialMediaSafetyFilter.isProtectedMessagingAppRoot(primaryIdentifier, item.name) ||
                        SocialMediaSafetyFilter.isProtectedMessagingAppRoot(item.displayPath, item.name)

                val isWhitelistedNow =
                    item.category != QuickCleanCategory.APP_CACHE && (
                        SocialMediaSafetyFilter.isWhitelisted(primaryIdentifier, latestWhitelist, item.displayPath) ||
                            (!item.uriString.isNullOrBlank() && SocialMediaSafetyFilter.isWhitelisted(item.uriString, latestWhitelist, item.displayPath)) ||
                            (!item.filePath.isNullOrBlank() && SocialMediaSafetyFilter.isWhitelisted(item.filePath, latestWhitelist, item.displayPath))
                        )

                if (isProtected || isWhitelistedNow) {
                    preFilteredSkippedCount++
                } else {
                    safeItems += item
                }
            }

            val hasCacheItems = safeItems.any { it.category == QuickCleanCategory.APP_CACHE }
            val nonCacheItems = safeItems.filter { it.category != QuickCleanCategory.APP_CACHE }

            val targets = nonCacheItems.mapNotNull { item ->
                when {
                    !item.uriString.isNullOrBlank() -> DeletionTarget.UriTarget(
                        uri = Uri.parse(item.uriString),
                        expectedBytes = item.sizeBytes,
                        isSafDocument = item.isSafDocument,
                        expectedName = item.name,
                        expectedLastModifiedMs = item.lastModifiedEpochMs,
                        displayPath = item.displayPath,
                        mimeType = item.mimeType,
                    )

                    !item.filePath.isNullOrBlank() -> {
                        val file = File(item.filePath)
                        DeletionTarget.FileTarget(
                            absolutePath = item.filePath,
                            expectedBytes = item.sizeBytes,
                            expectedName = file.name.ifBlank { item.name },
                            expectedLastModifiedMs = item.lastModifiedEpochMs,
                            displayPath = item.displayPath,
                            expectedParentPath = file.parent,
                        )
                    }

                    else -> null
                }
            }

            val deletionResult = if (targets.isNotEmpty()) {
                privilegeEngine.deleteTargets(targets)
            } else {
                com.plong.engine.privilege.DeletionResult(0, 0, 0, 0L)
            }

            var ownCacheReportedBytes = 0L
            var shizukuCacheDeltaBytes = 0L
            var manualHint = false
            var resolvedEngineMode = privilegeEngine.mode
            if (hasCacheItems || privilegeEngine.activeModeFlow.first() == PrivilegeMode.SHIZUKU) {
                val trimResult = privilegeEngine.trimAppCaches()
                if (trimResult.engineMode == PrivilegeMode.SHIZUKU) {
                    shizukuCacheDeltaBytes = trimResult.bytesFreed
                } else {
                    ownCacheReportedBytes = trimResult.bytesFreed
                }
                manualHint = trimResult.requiresManualAppInfo
                resolvedEngineMode = trimResult.engineMode
            }

            val afterAvailable = storageStatsHelper.getInternalStorageInfo().availableBytes
            val measuredStorageDelta = StorageStatsHelper.calculateFreedDelta(beforeAvailable, afterAvailable)
            // Phase 3A: Strictly keep reported deleted bytes separate from StatFs storage delta!
            val reportedBytesDeleted = deletionResult.reportedBytesDeleted + ownCacheReportedBytes
            val totalSkipped = preFilteredSkippedCount + deletionResult.skippedCount

            val totalDeletedCount = deletionResult.deletedCount + if (ownCacheReportedBytes > 0L || shizukuCacheDeltaBytes > 0L) {
                safeItems.count { it.category == QuickCleanCategory.APP_CACHE }.coerceAtLeast(1)
            } else {
                0
            }

            val status = com.plong.core.database.model.CleanupStatusResolver.resolve(
                requestedCount = items.size,
                deletedCount = totalDeletedCount,
                skippedCount = totalSkipped,
                failedCount = deletionResult.failedCount,
                pendingConfirmationCount = deletionResult.requiresUserConfirmationUris.size,
            )

            val now = System.currentTimeMillis()
            val historyBytes = if (reportedBytesDeleted > 0L) reportedBytesDeleted else shizukuCacheDeltaBytes
            if (totalDeletedCount > 0 || historyBytes > 0L) {
                cleanupHistoryDao.insert(
                    CleanupHistoryEntity(
                        category = CleanupCategory.QUICK_CLEAN,
                        engineUsed = if (resolvedEngineMode == PrivilegeMode.SHIZUKU) {
                            EngineType.SHIZUKU
                        } else {
                            EngineType.STANDARD
                        },
                        itemsAffected = totalDeletedCount,
                        bytesFreed = historyBytes,
                        status = status,
                        note = if (shizukuCacheDeltaBytes > 0L && reportedBytesDeleted == 0L) {
                            "Quick Clean + trim cache sistem Shizuku (delta StatFs)"
                        } else {
                            "Quick Clean selesai ($totalDeletedCount item terverifikasi)"
                        },
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
            }

            CleanupExecutionResult(
                deletedItemsCount = totalDeletedCount,
                skippedItemsCount = totalSkipped,
                failedItemsCount = deletionResult.failedCount,
                estimatedTargetBytes = estimatedTargetBytes,
                reportedBytesDeleted = reportedBytesDeleted,
                measuredStorageDeltaBytes = measuredStorageDelta,
                cacheTrimDeltaBytes = shizukuCacheDeltaBytes,
                requiresUserConfirmationUris = deletionResult.requiresUserConfirmationUris,
                status = status,
                manualAppInfoHint = manualHint,
                failedTargetNames = deletionResult.failedTargetNames,
                unsupportedNonMediaCount = deletionResult.unsupportedNonMediaCount,
            )
        }

    /**
     * Allows running `pm trim-caches` via Shizuku directly even when Quick Clean finds 0 junk files (AUDIT P2).
     */
    suspend fun trimSystemCachesViaShizuku(): CleanupExecutionResult = withContext(ioDispatcher) {
        val beforeAvailable = storageStatsHelper.getInternalStorageInfo().availableBytes
        val trimResult = privilegeEngine.trimAppCaches()
        val afterAvailable = storageStatsHelper.getInternalStorageInfo().availableBytes
        val measuredDelta = StorageStatsHelper.calculateFreedDelta(beforeAvailable, afterAvailable)
        val ranShizuku = trimResult.engineMode == PrivilegeMode.SHIZUKU

        val status = if (ranShizuku) CleanupStatus.SUCCESS else CleanupStatus.FAILED
        val now = System.currentTimeMillis()
        if (ranShizuku) {
            cleanupHistoryDao.insert(
                CleanupHistoryEntity(
                    category = CleanupCategory.QUICK_CLEAN,
                    engineUsed = EngineType.SHIZUKU,
                    itemsAffected = 1,
                    bytesFreed = trimResult.bytesFreed.coerceAtLeast(0L),
                    status = status,
                    note = "Trim cache sistem via Shizuku (delta StatFs terukur)",
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }

        CleanupExecutionResult(
            deletedItemsCount = if (ranShizuku) 1 else 0,
            skippedItemsCount = 0,
            failedItemsCount = if (ranShizuku) 0 else 1,
            estimatedTargetBytes = 0L,
            reportedBytesDeleted = 0L,
            measuredStorageDeltaBytes = measuredDelta,
            cacheTrimDeltaBytes = if (ranShizuku) trimResult.bytesFreed else 0L,
            status = status,
            manualAppInfoHint = trimResult.requiresManualAppInfo,
            cacheTrimFailureReason = trimResult.failureReason,
            cacheTrimExitCode = trimResult.commandExitCode,
            cacheTrimFailureNote = if (!ranShizuku) trimResult.summaryNote else null,
        )
    }

    private suspend fun scanOwnCacheDir(
        rootDir: File,
        out: MutableList<QuickCleanItem>,
    ) {
        if (!rootDir.exists() || !rootDir.isDirectory) return
        val stack = ArrayDeque<File>()
        stack.add(rootDir)

        while (stack.isNotEmpty()) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val current = stack.removeFirst()
            val children = current.listFiles() ?: continue
            for (child in children) {
                if (child.isDirectory) {
                    stack.add(child)
                } else if (child.isFile && child.length() > 0L) {
                    out += QuickCleanItem(
                        id = "cache:${child.absolutePath}",
                        name = child.name,
                        displayPath = "Cache Plong/${child.name}",
                        uriString = null,
                        filePath = child.absolutePath,
                        sizeBytes = child.length(),
                        lastModifiedEpochMs = child.lastModified(),
                        category = QuickCleanCategory.APP_CACHE,
                    )
                }
            }
        }
    }

    private suspend fun scanMediaStoreSafeJunk(
        whitelistUris: Set<String>,
        out: MutableList<QuickCleanItem>,
    ) {
        val collectionUri = MediaStore.Files.getContentUri("external")
        val relativeOrDataColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.MediaColumns.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION")
            MediaStore.MediaColumns.DATA
        }

        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE,
            relativeOrDataColumn,
        )

        val selection = "${MediaStore.MediaColumns.SIZE} > 0 AND (" +
            "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE '%.tmp' OR " +
            "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE '%.temp' OR " +
            "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE '%.log' OR " +
            "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE '%.apk' OR " +
            "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE '.thumbdata%')"

        com.plong.core.common.coroutines.runCatchingCancellable {
            context.contentResolver.query(
                collectionUri,
                projection,
                selection,
                null,
                "${MediaStore.MediaColumns.SIZE} DESC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val modifiedCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val pathCol = cursor.getColumnIndex(relativeOrDataColumn)

                while (cursor.moveToNext()) {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: continue
                    val size = cursor.getLong(sizeCol)
                    if (size <= 0L) continue
                    val modifiedSec = cursor.getLong(modifiedCol)
                    val mime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                    val path = if (pathCol >= 0) cursor.getString(pathCol).orEmpty() else ""
                    val contentUri = ContentUris.withAppendedId(collectionUri, id)
                    val fullDisplayPath = if (path.endsWith(name)) path else "$path$name"

                    if (!SocialMediaSafetyFilter.isSafeQuickCleanCandidate(fullDisplayPath, name)) {
                        continue
                    }
                    if (SocialMediaSafetyFilter.isWhitelisted(contentUri.toString(), whitelistUris, fullDisplayPath)) {
                        continue
                    }

                    val category = when {
                        name.endsWith(".apk", ignoreCase = true) -> QuickCleanCategory.LEFTOVER_APK
                        name.startsWith(".thumbdata", ignoreCase = true) ||
                            fullDisplayPath.contains(".thumbnails", ignoreCase = true) -> QuickCleanCategory.THUMBNAIL
                        else -> QuickCleanCategory.TEMP_AND_LOG
                    }

                    out += QuickCleanItem(
                        id = "ms:$id",
                        name = name,
                        displayPath = fullDisplayPath.ifBlank { name },
                        uriString = contentUri.toString(),
                        filePath = null,
                        sizeBytes = size,
                        lastModifiedEpochMs = modifiedSec * 1000L,
                        category = category,
                        mimeType = mime,
                    )
                }
            }
        }
    }
}
