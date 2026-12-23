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
) {

    suspend fun scanAll(largeFileThresholdMb: Int): List<DeepCleanItem> = withContext(ioDispatcher) {
        val prefs = preferencesDataSource.preferencesFlow.first()
        val whitelistUris = prefs.whitelistUris
        val items = mutableListOf<DeepCleanItem>()

        scanLargeFiles(
            thresholdBytes = largeFileThresholdMb.toLong() * BYTES_PER_MB,
            whitelistUris = whitelistUris,
            out = items,
        )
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

    suspend fun clean(items: List<DeepCleanItem>): CleanupExecutionResult =
        withContext(ioDispatcher) {
            val beforeAvailable = storageStatsHelper.getInternalStorageInfo().availableBytes
            val safeItems = items.filter { item ->
                SocialMediaSafetyFilter.isSafeForSocialMediaCleanup(
                    pathOrUri = item.filePath ?: item.uriString ?: item.displayPath,
                    fileName = item.name,
                )
            }

            val targets = safeItems.mapNotNull { item ->
                when {
                    !item.uriString.isNullOrBlank() -> DeletionTarget.UriTarget(
                        uri = Uri.parse(item.uriString),
                        expectedBytes = item.sizeBytes,
                        isSafDocument = item.isSafDocument,
                    )
                    !item.filePath.isNullOrBlank() -> DeletionTarget.FileTarget(
                        absolutePath = item.filePath,
                        expectedBytes = item.sizeBytes,
                    )
                    else -> null
                }
            }

            val deletionResult = privilegeEngine.deleteTargets(targets)
            val afterAvailable = storageStatsHelper.getInternalStorageInfo().availableBytes
            val statFsDelta = StorageStatsHelper.calculateFreedDelta(beforeAvailable, afterAvailable)
            val finalFreed = if (statFsDelta > 0L) statFsDelta else deletionResult.reportedBytesDeleted

            val status = when {
                deletionResult.requiresUserConfirmationUris.isNotEmpty() -> CleanupStatus.PARTIAL
                deletionResult.failedCount > 0 && deletionResult.deletedCount == 0 -> CleanupStatus.FAILED
                deletionResult.failedCount > 0 -> CleanupStatus.PARTIAL
                else -> CleanupStatus.SUCCESS
            }

            val now = System.currentTimeMillis()
            if (deletionResult.deletedCount > 0 || finalFreed > 0L) {
                cleanupHistoryDao.insert(
                    CleanupHistoryEntity(
                        category = CleanupCategory.DEEP_CLEAN,
                        engineUsed = if (privilegeEngine.mode == PrivilegeMode.SHIZUKU) {
                            EngineType.SHIZUKU
                        } else {
                            EngineType.STANDARD
                        },
                        itemsAffected = deletionResult.deletedCount,
                        bytesFreed = finalFreed,
                        status = status,
                        note = "Deep Clean selesai (${deletionResult.deletedCount} item)",
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
            }

            CleanupExecutionResult(
                deletedItemsCount = deletionResult.deletedCount,
                skippedItemsCount = deletionResult.skippedCount,
                failedItemsCount = deletionResult.failedCount,
                reportedBytesFreed = deletionResult.reportedBytesDeleted,
                statFsDeltaBytes = statFsDelta,
                finalBytesFreed = finalFreed,
                requiresUserConfirmationUris = deletionResult.requiresUserConfirmationUris,
                status = status,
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

        runCatching {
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
                    if (
                        SocialMediaSafetyFilter.isWhitelisted(contentUri.toString(), whitelistUris) ||
                        SocialMediaSafetyFilter.isWhitelisted(fullPath, whitelistUris)
                    ) {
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
            if (root != null && root.exists() && root.canRead()) {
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
            if (child.isDirectory) {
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
        if (SocialMediaSafetyFilter.isWhitelisted(directory.uri.toString(), whitelistUris)) {
            return
        }

        val children = runCatching { directory.listFiles() }.getOrDefault(emptyArray())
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

    private suspend fun scanBasicResidualFolders(
        whitelistUris: Set<String>,
        out: MutableList<DeepCleanItem>,
    ) {
        val externalRoot = Environment.getExternalStorageDirectory() ?: return
        val androidMediaDir = File(externalRoot, "Android/media")
        if (!androidMediaDir.exists() || !androidMediaDir.canRead()) return

        val children = androidMediaDir.listFiles() ?: return
        for (dir in children) {
            currentCoroutineContext().ensureActive()
            if (!dir.isDirectory) continue
            val candidatePkg = dir.name
            if (!candidatePkg.contains('.')) continue
            if (SocialMediaSafetyFilter.isProtectedChatOrDatabase(dir.absolutePath, candidatePkg)) continue
            if (SocialMediaSafetyFilter.isWhitelisted(dir.absolutePath, whitelistUris)) continue

            if (!isPackageInstalled(candidatePkg)) {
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
    }

    private fun isPackageInstalled(packageName: String): Boolean {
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

    private fun computeFolderSizeLimited(dir: File, depth: Int): Long {
        if (depth > 4) return 0L
        val children = dir.listFiles() ?: return 0L
        var sum = 0L
        for (child in children) {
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
