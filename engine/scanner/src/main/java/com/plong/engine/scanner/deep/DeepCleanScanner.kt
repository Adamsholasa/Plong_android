package com.plong.engine.scanner.deep

import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.plong.core.common.coroutines.IoDispatcher
import com.plong.core.common.safety.ChatDatabaseSafetyPolicy
import com.plong.core.common.safety.ProtectedPackageRegistry
import com.plong.core.common.storage.StorageStatsHelper
import com.plong.core.database.dao.CleanupHistoryDao
import com.plong.core.database.entity.CleanupHistoryEntity
import com.plong.core.database.model.CleanupCategory
import com.plong.core.database.model.CleanupStatus
import com.plong.core.database.model.EngineType
import com.plong.core.datastore.PlongPreferencesDataSource
import com.plong.engine.privilege.DeletionResult
import com.plong.engine.privilege.DeletionTarget
import com.plong.engine.privilege.PrivilegeEngine
import com.plong.engine.privilege.PrivilegeMode
import com.plong.engine.scanner.model.CleanupExecutionResult
import com.plong.engine.scanner.model.DeepCleanCategory
import com.plong.engine.scanner.model.DeepCleanItem
import com.plong.engine.scanner.safety.SocialMediaSafetyFilter
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Scans large files, empty folders, and basic residual app folders inside permitted
 * shared storage / SAF trees on [Dispatchers.IO] without requiring MANAGE_EXTERNAL_STORAGE (FR-06).
 */
@Singleton
class DeepCleanScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val privilegeEngine: PrivilegeEngine,
    private val storageStatsHelper: StorageStatsHelper,
    private val preferencesDataSource: PlongPreferencesDataSource,
    private val cleanupHistoryDao: CleanupHistoryDao,
    private val protectedPackageRegistry: ProtectedPackageRegistry,
) {

    suspend fun scanAll(
        largeFileThresholdMb: Int,
        includeSharedMediaScan: Boolean = true,
    ): List<DeepCleanItem> = withContext(ioDispatcher) {
        val prefs = preferencesDataSource.preferencesFlow.first()
        val whitelistUris = prefs.whitelistUris
        val items = mutableListOf<DeepCleanItem>()

        if (includeSharedMediaScan) {
            scanLargeFiles(
                thresholdBytes = largeFileThresholdMb.toLong() * BYTES_PER_MB,
                whitelistUris = whitelistUris,
                out = items,
            )
        }
        scanEmptyFolders(
            safTreeUris = listOfNotNull(prefs.waSafTreeUri, prefs.tgSafTreeUri),
            whitelistUris = whitelistUris,
            out = items,
        )
        scanBasicResidualFolders(
            whitelistUris = whitelistUris,
            out = items,
        )

        items.distinctBy { it.id }
    }

    /**
     * Scans targeted quick-filter items (`Screenshot > 30 Hari`, `Screenshot > 90 Hari`,
     * `Video Besar`) independently of the `> 50 MB` large-file threshold so small old
     * screenshots are surfaced honestly (FR-28).
     */
    suspend fun scanQuickFilter(
        filter: DeepCleanQuickFilter,
        largeFileThresholdMb: Int,
        includeSharedMediaScan: Boolean = true,
    ): List<DeepCleanItem> = withContext(ioDispatcher) {
        if (filter == DeepCleanQuickFilter.NONE || !includeSharedMediaScan) {
            return@withContext emptyList()
        }
        val whitelistUris = preferencesDataSource.preferencesFlow.first().whitelistUris
        val items = mutableListOf<DeepCleanItem>()
        val pathColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.MediaColumns.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION")
            MediaStore.MediaColumns.DATA
        }
        val nowMs = System.currentTimeMillis()
        val thresholdBytes = largeFileThresholdMb.toLong() * BYTES_PER_MB

        when (filter) {
            DeepCleanQuickFilter.SCREENSHOTS_30D,
            DeepCleanQuickFilter.SCREENSHOTS_90D,
            -> {
                val minDays = if (filter == DeepCleanQuickFilter.SCREENSHOTS_90D) 90 else 30
                val collectionUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                } else {
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                }
                val projection = arrayOf(
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.SIZE,
                    MediaStore.Images.Media.DATE_MODIFIED,
                    MediaStore.Images.Media.MIME_TYPE,
                    pathColumn,
                )
                com.plong.core.common.coroutines.runCatchingCancellable {
                    context.contentResolver.query(
                        collectionUri,
                        projection,
                        null,
                        null,
                        "${MediaStore.Images.Media.DATE_MODIFIED} ASC",
                    )?.use { cursor ->
                        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                        val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                        val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                        val modCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
                        val mimeCol = cursor.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)
                        val pathCol = cursor.getColumnIndex(pathColumn)
                        while (cursor.moveToNext()) {
                            currentCoroutineContext().ensureActive()
                            val id = cursor.getLong(idCol)
                            val name = cursor.getString(nameCol) ?: continue
                            val size = cursor.getLong(sizeCol)
                            val modifiedMs = cursor.getLong(modCol) * 1000L
                            val mime = if (mimeCol >= 0) cursor.getString(mimeCol) else "image/*"
                            val relPath = if (pathCol >= 0) cursor.getString(pathCol).orEmpty() else ""
                            if (!MediaQuickFilterPolicy.matchesOldScreenshot(relPath, name, modifiedMs, minDays, nowMs)) {
                                continue
                            }
                            val fullPath = if (relPath.endsWith(name)) relPath else "$relPath$name"
                            if (!SocialMediaSafetyFilter.isSafeForSocialMediaCleanup(fullPath, name)) continue
                            val contentUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                            if (SocialMediaSafetyFilter.isWhitelisted(contentUri.toString(), whitelistUris, fullPath)) continue
                            items += DeepCleanItem(
                                id = "ss$minDays:$id",
                                name = name,
                                displayPath = fullPath.ifBlank { name },
                                uriString = contentUri.toString(),
                                filePath = null,
                                sizeBytes = size,
                                lastModifiedEpochMs = modifiedMs,
                                category = DeepCleanCategory.LARGE_FILE,
                                mimeType = mime,
                                isSafDocument = false,
                            )
                        }
                    }
                }
            }

            DeepCleanQuickFilter.LARGE_VIDEOS -> {
                val collectionUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                } else {
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                }
                val projection = arrayOf(
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.DATE_MODIFIED,
                    MediaStore.Video.Media.MIME_TYPE,
                    pathColumn,
                )
                com.plong.core.common.coroutines.runCatchingCancellable {
                    context.contentResolver.query(
                        collectionUri,
                        projection,
                        "${MediaStore.Video.Media.SIZE} >= ?",
                        arrayOf(thresholdBytes.toString()),
                        "${MediaStore.Video.Media.SIZE} DESC",
                    )?.use { cursor ->
                        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                        val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                        val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                        val modCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)
                        val mimeCol = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
                        val pathCol = cursor.getColumnIndex(pathColumn)
                        while (cursor.moveToNext()) {
                            currentCoroutineContext().ensureActive()
                            val id = cursor.getLong(idCol)
                            val name = cursor.getString(nameCol) ?: continue
                            val size = cursor.getLong(sizeCol)
                            val modifiedMs = cursor.getLong(modCol) * 1000L
                            val mime = if (mimeCol >= 0) cursor.getString(mimeCol) else "video/mp4"
                            if (!MediaQuickFilterPolicy.matchesLargeVideo(mime, size, thresholdBytes)) continue
                            val relPath = if (pathCol >= 0) cursor.getString(pathCol).orEmpty() else ""
                            val fullPath = if (relPath.endsWith(name)) relPath else "$relPath$name"
                            if (!SocialMediaSafetyFilter.isSafeForSocialMediaCleanup(fullPath, name)) continue
                            val contentUri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                            if (SocialMediaSafetyFilter.isWhitelisted(contentUri.toString(), whitelistUris, fullPath)) continue
                            items += DeepCleanItem(
                                id = "vid:$id",
                                name = name,
                                displayPath = fullPath.ifBlank { name },
                                uriString = contentUri.toString(),
                                filePath = null,
                                sizeBytes = size,
                                lastModifiedEpochMs = modifiedMs,
                                category = DeepCleanCategory.LARGE_FILE,
                                mimeType = mime,
                                isSafDocument = false,
                            )
                        }
                    }
                }
            }

            DeepCleanQuickFilter.NONE -> Unit
        }
        items.distinctBy { it.id }
    }

    suspend fun clean(items: List<DeepCleanItem>): CleanupExecutionResult =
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
            val allowedExternalRoot = com.plong.core.common.coroutines.runCatchingCancellable {
                Environment.getExternalStorageDirectory()?.absolutePath
            }.getOrNull()

            var preFilteredSkippedCount = 0
            val targets = mutableListOf<DeletionTarget>()

            for (item in items) {
                currentCoroutineContext().ensureActive()
                val primaryIdentifier = item.filePath ?: item.uriString ?: item.displayPath
                val isChatOrMessagingProtected =
                    !SocialMediaSafetyFilter.isSafeForSocialMediaCleanup(primaryIdentifier, item.name) ||
                        !SocialMediaSafetyFilter.isSafeForSocialMediaCleanup(item.displayPath, item.name) ||
                        SocialMediaSafetyFilter.isProtectedMessagingAppRoot(primaryIdentifier, item.name) ||
                        SocialMediaSafetyFilter.isProtectedMessagingAppRoot(item.displayPath, item.name)

                val isWhitelistedNow =
                    SocialMediaSafetyFilter.isWhitelisted(primaryIdentifier, latestWhitelist, item.displayPath) ||
                        (!item.uriString.isNullOrBlank() && SocialMediaSafetyFilter.isWhitelisted(item.uriString, latestWhitelist, item.displayPath)) ||
                        (!item.filePath.isNullOrBlank() && SocialMediaSafetyFilter.isWhitelisted(item.filePath, latestWhitelist, item.displayPath))

                if (isChatOrMessagingProtected || isWhitelistedNow) {
                    preFilteredSkippedCount++
                    continue
                }

                when {
                    !item.uriString.isNullOrBlank() -> targets += DeletionTarget.UriTarget(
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
                        targets += DeletionTarget.FileTarget(
                            absolutePath = item.filePath,
                            expectedBytes = item.sizeBytes,
                            expectedName = file.name.ifBlank { item.name },
                            expectedLastModifiedMs = item.lastModifiedEpochMs,
                            displayPath = item.displayPath,
                            expectedParentPath = file.parent,
                            allowedRootPath = allowedExternalRoot,
                            allowRecursiveDirectory = item.category == DeepCleanCategory.RESIDUAL,
                        )
                    }

                    else -> preFilteredSkippedCount++
                }
            }

            val deletionResult = if (targets.isNotEmpty()) {
                privilegeEngine.deleteTargets(targets)
            } else {
                DeletionResult(0, 0, 0, 0L)
            }
            val afterAvailable = storageStatsHelper.getInternalStorageInfo().availableBytes
            val measuredStorageDelta = StorageStatsHelper.calculateFreedDelta(beforeAvailable, afterAvailable)
            val reportedBytesDeleted = deletionResult.reportedBytesDeleted
            val totalSkipped = preFilteredSkippedCount + deletionResult.skippedCount

            val status = com.plong.core.database.model.CleanupStatusResolver.resolve(
                requestedCount = items.size,
                deletedCount = deletionResult.deletedCount,
                skippedCount = totalSkipped,
                failedCount = deletionResult.failedCount,
                pendingConfirmationCount = deletionResult.requiresUserConfirmationUris.size,
            )

            val now = System.currentTimeMillis()
            if (deletionResult.deletedCount > 0 || reportedBytesDeleted > 0L) {
                cleanupHistoryDao.insert(
                    CleanupHistoryEntity(
                        category = CleanupCategory.DEEP_CLEAN,
                        engineUsed = if (privilegeEngine.mode == PrivilegeMode.SHIZUKU) {
                            EngineType.SHIZUKU
                        } else {
                            EngineType.STANDARD
                        },
                        itemsAffected = deletionResult.deletedCount,
                        bytesFreed = reportedBytesDeleted,
                        status = status,
                        note = "Deep Clean selesai (${deletionResult.deletedCount} item terverifikasi)",
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
            }

            CleanupExecutionResult(
                deletedItemsCount = deletionResult.deletedCount,
                skippedItemsCount = totalSkipped,
                failedItemsCount = deletionResult.failedCount,
                estimatedTargetBytes = estimatedTargetBytes,
                reportedBytesDeleted = reportedBytesDeleted,
                measuredStorageDeltaBytes = measuredStorageDelta,
                requiresUserConfirmationUris = deletionResult.requiresUserConfirmationUris,
                status = status,
                failedTargetNames = deletionResult.failedTargetNames,
                unsupportedNonMediaCount = deletionResult.unsupportedNonMediaCount,
            )
        }

    private suspend fun scanLargeFiles(
        thresholdBytes: Long,
        whitelistUris: Set<String>,
        out: MutableList<DeepCleanItem>,
    ) {
        val collectionUri = MediaStore.Files.getContentUri("external")
        val pathColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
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
            pathColumn,
        )

        val selection = "${MediaStore.MediaColumns.SIZE} >= ?"
        val selectionArgs = arrayOf(thresholdBytes.toString())

        com.plong.core.common.coroutines.runCatchingCancellable {
            context.contentResolver.query(
                collectionUri,
                projection,
                selection,
                selectionArgs,
                "${MediaStore.MediaColumns.SIZE} DESC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val modifiedCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val pathCol = cursor.getColumnIndex(pathColumn)

                while (cursor.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: continue
                    val size = cursor.getLong(sizeCol)
                    val modifiedSec = cursor.getLong(modifiedCol)
                    val mime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                    val rawPath = if (pathCol >= 0) cursor.getString(pathCol).orEmpty() else ""
                    val fullPath = if (rawPath.endsWith(name)) rawPath else "$rawPath$name"

                    if (!SocialMediaSafetyFilter.isSafeForSocialMediaCleanup(fullPath, name)) {
                        continue
                    }

                    val contentUri = ContentUris.withAppendedId(collectionUri, id)
                    if (SocialMediaSafetyFilter.isWhitelisted(contentUri.toString(), whitelistUris, fullPath)) {
                        continue
                    }

                    out += DeepCleanItem(
                        id = "large:$id",
                        name = name,
                        displayPath = fullPath.ifBlank { name },
                        uriString = contentUri.toString(),
                        filePath = null,
                        sizeBytes = size,
                        lastModifiedEpochMs = modifiedSec * 1000L,
                        category = DeepCleanCategory.LARGE_FILE,
                        mimeType = mime,
                        isSafDocument = false,
                    )
                }
            }
        }
    }

    private suspend fun scanEmptyFolders(
        safTreeUris: List<String>,
        whitelistUris: Set<String>,
        out: MutableList<DeepCleanItem>,
    ) {
        // 1. Permitted public subdirectories (best-effort within scoped storage)
        val publicRoots = listOf(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
        )
        for (root in publicRoots) {
            if (root != null && root.exists() && root.canRead() && !Files.isSymbolicLink(root.toPath())) {
                scanEmptyFileDirs(
                    directory = root,
                    isRoot = true,
                    depth = 0,
                    whitelistUris = whitelistUris,
                    out = out,
                )
            }
        }

        // 2. User-granted SAF trees
        for (uriString in safTreeUris) {
            val rootDoc = DocumentFile.fromTreeUri(context, Uri.parse(uriString)) ?: continue
            if (!rootDoc.exists() || !rootDoc.canRead()) continue
            scanEmptySafDirs(
                directory = rootDoc,
                relativePath = rootDoc.name ?: "SAF",
                isRoot = true,
                depth = 0,
                whitelistUris = whitelistUris,
                out = out,
            )
        }
    }

    private suspend fun scanEmptyFileDirs(
        directory: File,
        isRoot: Boolean,
        depth: Int,
        whitelistUris: Set<String>,
        out: MutableList<DeepCleanItem>,
    ) {
        if (depth > MAX_DIR_DEPTH) return
        currentCoroutineContext().ensureActive()
        if (Files.isSymbolicLink(directory.toPath())) return

        val name = directory.name
        if (!isRoot && (name in SYSTEM_CRITICAL_FOLDERS || SocialMediaSafetyFilter.isProtectedDirectoryName(name))) {
            return
        }
        if (SocialMediaSafetyFilter.isWhitelisted(directory.absolutePath, whitelistUris)) {
            return
        }

        val children = directory.listFiles() ?: return
        if (!isRoot && children.isEmpty()) {
            out += DeepCleanItem(
                id = "empty:file:${directory.absolutePath}",
                name = name,
                displayPath = directory.absolutePath,
                uriString = null,
                filePath = directory.absolutePath,
                sizeBytes = 0L,
                lastModifiedEpochMs = directory.lastModified(),
                category = DeepCleanCategory.EMPTY_FOLDER,
            )
            return
        }

        for (child in children) {
            if (child.isDirectory && !Files.isSymbolicLink(child.toPath())) {
                scanEmptyFileDirs(
                    directory = child,
                    isRoot = false,
                    depth = depth + 1,
                    whitelistUris = whitelistUris,
                    out = out,
                )
            }
        }
    }

    private suspend fun scanEmptySafDirs(
        directory: DocumentFile,
        relativePath: String,
        isRoot: Boolean,
        depth: Int,
        whitelistUris: Set<String>,
        out: MutableList<DeepCleanItem>,
    ) {
        if (depth > MAX_DIR_DEPTH) return
        currentCoroutineContext().ensureActive()

        val name = directory.name.orEmpty()
        if (!isRoot && (name in SYSTEM_CRITICAL_FOLDERS || SocialMediaSafetyFilter.isProtectedDirectoryName(name))) {
            return
        }
        if (SocialMediaSafetyFilter.isWhitelisted(directory.uri.toString(), whitelistUris, relativePath)) {
            return
        }

        val children = com.plong.core.common.coroutines.runCatchingCancellable {
            directory.listFiles()
        }.getOrDefault(emptyArray())
        if (!isRoot && children.isEmpty()) {
            out += DeepCleanItem(
                id = "empty:saf:${directory.uri}",
                name = name.ifBlank { "Folder Kosong" },
                displayPath = relativePath,
                uriString = directory.uri.toString(),
                filePath = null,
                sizeBytes = 0L,
                lastModifiedEpochMs = directory.lastModified(),
                category = DeepCleanCategory.EMPTY_FOLDER,
                isSafDocument = true,
            )
            return
        }

        for (child in children) {
            if (child.isDirectory) {
                val childName = child.name ?: continue
                scanEmptySafDirs(
                    directory = child,
                    relativePath = "$relativePath/$childName",
                    isRoot = false,
                    depth = depth + 1,
                    whitelistUris = whitelistUris,
                    out = out,
                )
            }
        }
    }

    /**
     * Phase 1B hardened residual scan:
     * - Always protects WhatsApp (`com.whatsapp`, `com.whatsapp.w4b`), Telegram (`org.telegram.*`),
     *   and any folder containing `Databases`, `Backups`, or chat DB files even if PackageManager
     *   cannot detect the app.
     * - Accounts for Android 11+ (API 30+) package visibility restrictions without `QUERY_ALL_PACKAGES`:
     *   if folder ownership cannot be positively verified as uninstalled, fails closed and skips it.
     */
    private suspend fun scanBasicResidualFolders(
        whitelistUris: Set<String>,
        out: MutableList<DeepCleanItem>,
    ) {
        val externalRoot = Environment.getExternalStorageDirectory() ?: return
        val androidMediaDir = File(externalRoot, "Android/media")
        if (!androidMediaDir.exists() || !androidMediaDir.canRead() || Files.isSymbolicLink(androidMediaDir.toPath())) {
            return
        }

        val dynamicProtectedPackages = protectedPackageRegistry.collectDynamicProtectedPackages()
        val legacyInstalledPackages = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            getInstalledPackageNamesLegacy()
        } else {
            null
        }

        val children = androidMediaDir.listFiles() ?: return
        for (dir in children) {
            currentCoroutineContext().ensureActive()
            if (!dir.isDirectory || Files.isSymbolicLink(dir.toPath())) continue

            val candidatePkg = dir.name.trim()
            if (candidatePkg.lowercase() in dynamicProtectedPackages) continue

            val ownership = resolvePackageOwnership(
                packageName = candidatePkg,
                legacyInstalledPackages = legacyInstalledPackages,
            )

            val hasProtectedContent = containsProtectedChatOrBackupContent(
                dir = dir,
                whitelistUris = whitelistUris,
                depth = 0,
            )

            val isEligible = ResidualFolderPolicy.isEligibleResidualFolder(
                packageName = candidatePkg,
                folderPath = dir.absolutePath,
                sdkInt = Build.VERSION.SDK_INT,
                ownership = ownership,
                containsProtectedChatOrBackupFiles = hasProtectedContent,
                whitelistUris = whitelistUris,
                ownPackageName = context.packageName,
            )
            if (!isEligible) continue

            val folderSize = computeFolderSizeLimited(dir, depth = 0)
            out += DeepCleanItem(
                id = "residual:${dir.absolutePath}",
                name = candidatePkg,
                displayPath = "Android/media/$candidatePkg",
                uriString = null,
                filePath = dir.absolutePath,
                sizeBytes = folderSize,
                lastModifiedEpochMs = dir.lastModified(),
                category = DeepCleanCategory.RESIDUAL,
            )
        }
    }

    private fun resolvePackageOwnership(
        packageName: String,
        legacyInstalledPackages: Set<String>?,
    ): ResidualFolderPolicy.PackageOwnership {
        if (isPackageVisibleInstalled(packageName)) {
            return ResidualFolderPolicy.PackageOwnership.INSTALLED
        }

        // Android 11+ package visibility prevents proving an arbitrary package is uninstalled
        // without QUERY_ALL_PACKAGES. Fail closed by marking ownership as UNVERIFIABLE.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return ResidualFolderPolicy.PackageOwnership.UNVERIFIABLE
        }

        val installed = legacyInstalledPackages ?: return ResidualFolderPolicy.PackageOwnership.UNVERIFIABLE
        return if (packageName in installed) {
            ResidualFolderPolicy.PackageOwnership.INSTALLED
        } else {
            ResidualFolderPolicy.PackageOwnership.DEFINITELY_UNINSTALLED
        }
    }

    private fun getInstalledPackageNamesLegacy(): Set<String>? {
        return runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getInstalledPackages(0)
                .map { it.packageName }
                .toSet()
        }.getOrNull()
    }

    private fun isPackageVisibleInstalled(packageName: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }

    private fun containsProtectedChatOrBackupContent(
        dir: File,
        whitelistUris: Set<String>,
        depth: Int,
    ): Boolean {
        // Fail closed when nesting exceeds inspection depth or directory cannot be read.
        if (depth > MAX_PROTECTED_INSPECT_DEPTH) return true
        if (Files.isSymbolicLink(dir.toPath())) return true
        val children = dir.listFiles() ?: return true
        for (child in children) {
            if (Files.isSymbolicLink(child.toPath())) return true
            if (
                ChatDatabaseSafetyPolicy.isProtectedDirectoryName(child.name) ||
                ChatDatabaseSafetyPolicy.isProtectedChatOrDatabase(child.absolutePath, child.name) ||
                SocialMediaSafetyFilter.isWhitelisted(child.absolutePath, whitelistUris)
            ) {
                return true
            }
            if (child.isDirectory && containsProtectedChatOrBackupContent(child, whitelistUris, depth + 1)) {
                return true
            }
        }
        return false
    }

    private fun computeFolderSizeLimited(dir: File, depth: Int): Long {
        if (depth > MAX_PROTECTED_INSPECT_DEPTH) return 0L
        if (Files.isSymbolicLink(dir.toPath())) return 0L
        val children = dir.listFiles() ?: return 0L
        var sum = 0L
        for (child in children) {
            if (Files.isSymbolicLink(child.toPath())) continue
            sum += if (child.isDirectory) {
                computeFolderSizeLimited(child, depth + 1)
            } else {
                child.length()
            }
        }
        return sum
    }

    private companion object {
        const val BYTES_PER_MB = 1_000_000L
        const val MAX_DIR_DEPTH = 5
        const val MAX_PROTECTED_INSPECT_DEPTH = 4
        val SYSTEM_CRITICAL_FOLDERS = setOf(
            "DCIM",
            "Android",
            "Pictures",
            "Music",
            "Movies",
            "Alarms",
            "Notifications",
            "Ringtones",
            "Databases",
            "Backups",
        )
    }
}
