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
                    reportedBytesFreed = 0L,
                    statFsDeltaBytes = 0L,
                    finalBytesFreed = 0L,
                    status = CleanupStatus.SUCCESS,
                )
            }

            // Phase 1D: Always re-fetch latest whitelist from DataStore right before execution (fail closed).
            val latestWhitelist = runCatching {
                preferencesDataSource.preferencesFlow.first().whitelistUris
            }.getOrElse {
                return@withContext CleanupExecutionResult(
                    deletedItemsCount = 0,
                    skippedItemsCount = 0,
                    failedItemsCount = items.size,
                    reportedBytesFreed = 0L,
                    statFsDeltaBytes = 0L,
                    finalBytesFreed = 0L,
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

            var cacheFreedBytes = 0L
            var manualHint = false
            var resolvedEngineMode = privilegeEngine.mode
            if (hasCacheItems || privilegeEngine.activeModeFlow.first() == PrivilegeMode.SHIZUKU) {
                val trimResult = privilegeEngine.trimAppCaches()
                cacheFreedBytes = trimResult.bytesFreed
                manualHint = trimResult.requiresManualAppInfo
                resolvedEngineMode = trimResult.engineMode
            }

            val afterAvailable = storageStatsHelper.getInternalStorageInfo().availableBytes
            val statFsDelta = StorageStatsHelper.calculateFreedDelta(beforeAvailable, afterAvailable)
            val totalReported = deletionResult.reportedBytesDeleted + cacheFreedBytes
            // Honest reporting: prefer true StatFs delta when observed, falling back to verified deleted file bytes.
            val finalFreed = if (statFsDelta > 0L) statFsDelta else totalReported
            val totalSkipped = preFilteredSkippedCount + deletionResult.skippedCount

            val totalDeletedCount = deletionResult.deletedCount + if (cacheFreedBytes > 0L) {
                safeItems.count { it.category == QuickCleanCategory.APP_CACHE }.coerceAtLeast(1)
            } else {
                0
            }

            val status = when {
                deletionResult.requiresUserConfirmationUris.isNotEmpty() ->
                    CleanupStatus.PARTIAL
                deletionResult.failedCount > 0 && totalDeletedCount == 0 ->
                    CleanupStatus.FAILED
                deletionResult.failedCount > 0 ->
                    CleanupStatus.PARTIAL
                totalSkipped > 0 && totalDeletedCount > 0 ->
                    CleanupStatus.PARTIAL
                else -> CleanupStatus.SUCCESS
            }

            val now = System.currentTimeMillis()
            if (totalDeletedCount > 0 || finalFreed > 0L) {
                cleanupHistoryDao.insert(
                    CleanupHistoryEntity(
                        category = CleanupCategory.QUICK_CLEAN,
                        engineUsed = if (resolvedEngineMode == PrivilegeMode.SHIZUKU) {
                            EngineType.SHIZUKU
                        } else {
                            EngineType.STANDARD
                        },
                        itemsAffected = totalDeletedCount,
                        bytesFreed = finalFreed,
                        status = status,
                        note = "Quick Clean selesai (${totalDeletedCount} item)",
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
            }

            CleanupExecutionResult(
                deletedItemsCount = totalDeletedCount,
                skippedItemsCount = totalSkipped,
                failedItemsCount = deletionResult.failedCount,
                reportedBytesFreed = totalReported,
                statFsDeltaBytes = statFsDelta,
                finalBytesFreed = finalFreed,
                requiresUserConfirmationUris = deletionResult.requiresUserConfirmationUris,
                status = status,
                manualAppInfoHint = manualHint,
                failedTargetNames = deletionResult.failedTargetNames,
                unsupportedNonMediaCount = deletionResult.unsupportedNonMediaCount,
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

        runCatching {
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
