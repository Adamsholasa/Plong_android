package com.plong.engine.scanner.social

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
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
import com.plong.engine.scanner.model.SocialMediaItem
import com.plong.engine.scanner.model.SocialPlatform
import com.plong.engine.scanner.safety.SocialMediaSafetyFilter
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Scans and cleans WhatsApp & Telegram media files via SAF or MediaStore on [Dispatchers.IO].
 *
 * Enforces [SocialMediaSafetyFilter] on both scan traversal and deletion so chat databases
 * (`msgstore*.db*`, `Databases`, `Backups`) can never be surfaced or deleted (FR-09..FR-11).
 */
@Singleton
class SocialMediaScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val privilegeEngine: PrivilegeEngine,
    private val storageStatsHelper: StorageStatsHelper,
    private val preferencesDataSource: PlongPreferencesDataSource,
    private val cleanupHistoryDao: CleanupHistoryDao,
) {

    suspend fun scan(
        platform: SocialPlatform,
        safTreeUriString: String?,
    ): List<SocialMediaItem> = withContext(ioDispatcher) {
        val prefs = preferencesDataSource.preferencesFlow.first()
        val whitelistUris = prefs.whitelistUris
        val results = mutableListOf<SocialMediaItem>()

        if (!safTreeUriString.isNullOrBlank()) {
            val treeUri = Uri.parse(safTreeUriString)
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            if (rootDoc != null && rootDoc.exists() && rootDoc.canRead()) {
                traverseSafTree(
                    directory = rootDoc,
                    relativePrefix = rootDoc.name ?: platform.label,
                    platform = platform,
                    whitelistUris = whitelistUris,
                    depth = 0,
                    out = results,
                )
            }
        }

        // Also include MediaStore matches for Android 8-10 or public WhatsApp/Telegram media folders.
        if (results.isEmpty()) {
            scanMediaStoreForPlatform(
                platform = platform,
                whitelistUris = whitelistUris,
                out = results,
            )
        }

        results
            .distinctBy { it.uriString }
            .sortedByDescending { it.sizeBytes }
    }

    suspend fun clean(
        platform: SocialPlatform,
        items: List<SocialMediaItem>,
    ): CleanupExecutionResult = withContext(ioDispatcher) {
        val beforeAvailable = storageStatsHelper.getInternalStorageInfo().availableBytes

        // Defense-in-depth: re-verify hardcoded safety filter prior to deleting any URI.
        val safeItems = items.filter { item ->
            SocialMediaSafetyFilter.isSafeForSocialMediaCleanup(
                pathOrUri = "${item.displayPath}/${item.uriString}",
                fileName = item.name,
            )
        }

        val targets = safeItems.map { item ->
            DeletionTarget.UriTarget(
                uri = Uri.parse(item.uriString),
                expectedBytes = item.sizeBytes,
                isSafDocument = item.isSafDocument,
            )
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
                    category = when (platform) {
                        SocialPlatform.WHATSAPP -> CleanupCategory.WHATSAPP
                        SocialPlatform.TELEGRAM -> CleanupCategory.TELEGRAM
                    },
                    engineUsed = if (privilegeEngine.mode == PrivilegeMode.SHIZUKU) {
                        EngineType.SHIZUKU
                    } else {
                        EngineType.STANDARD
                    },
                    itemsAffected = deletionResult.deletedCount,
                    bytesFreed = finalFreed,
                    status = status,
                    note = "Pembersihan media ${platform.label} (${deletionResult.deletedCount} item)",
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

    private suspend fun traverseSafTree(
        directory: DocumentFile,
        relativePrefix: String,
        platform: SocialPlatform,
        whitelistUris: Set<String>,
        depth: Int,
        out: MutableList<SocialMediaItem>,
    ) {
        if (depth > MAX_TRAVERSAL_DEPTH) return
        currentCoroutineContext().ensureActive()

        val dirName = directory.name
        if (SocialMediaSafetyFilter.isProtectedDirectoryName(dirName)) return
        if (SocialMediaSafetyFilter.isProtectedChatOrDatabase(relativePrefix, dirName)) return
        if (SocialMediaSafetyFilter.isWhitelisted(directory.uri.toString(), whitelistUris)) return

        val children = runCatching { directory.listFiles() }.getOrDefault(emptyArray())
        for (child in children) {
            currentCoroutineContext().ensureActive()
            val childName = child.name ?: continue
            val childPath = "$relativePrefix/$childName"

            if (SocialMediaSafetyFilter.isWhitelisted(child.uri.toString(), whitelistUris)) {
                continue
            }

            if (child.isDirectory) {
                if (!SocialMediaSafetyFilter.isProtectedDirectoryName(childName)) {
                    traverseSafTree(
                        directory = child,
                        relativePrefix = childPath,
                        platform = platform,
                        whitelistUris = whitelistUris,
                        depth = depth + 1,
                        out = out,
                    )
                }
            } else if (child.isFile) {
                if (!SocialMediaSafetyFilter.isSafeForSocialMediaCleanup(childPath, childName)) {
                    continue
                }
                val size = child.length()
                if (size <= 0L) continue
                val mimeType = child.type
                out += SocialMediaItem(
                    id = "saf:${child.uri}",
                    name = childName,
                    uriString = child.uri.toString(),
                    displayPath = childPath,
                    sizeBytes = size,
                    lastModifiedEpochMs = child.lastModified(),
                    mimeType = mimeType,
                    platform = platform,
                    category = SocialMediaCategorizer.categorize(
                        displayPath = childPath,
                        fileName = childName,
                        mimeType = mimeType,
                    ),
                    isSafDocument = true,
                )
            }
        }
    }

    private suspend fun scanMediaStoreForPlatform(
        platform: SocialPlatform,
        whitelistUris: Set<String>,
        out: MutableList<SocialMediaItem>,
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

        val pattern = when (platform) {
            SocialPlatform.WHATSAPP -> "%WhatsApp%"
            SocialPlatform.TELEGRAM -> "%Telegram%"
        }

        val selection = "${MediaStore.MediaColumns.SIZE} > 0 AND $pathColumn LIKE ?"
        val selectionArgs = arrayOf(pattern)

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
                    if (size <= 0L) continue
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

                    out += SocialMediaItem(
                        id = "ms:$id",
                        name = name,
                        uriString = contentUri.toString(),
                        displayPath = fullPath.ifBlank { name },
                        sizeBytes = size,
                        lastModifiedEpochMs = modifiedSec * 1000L,
                        mimeType = mime,
                        platform = platform,
                        category = SocialMediaCategorizer.categorize(
                            displayPath = fullPath,
                            fileName = name,
                            mimeType = mime,
                        ),
                        isSafDocument = false,
                    )
                }
            }
        }
    }

    private companion object {
        const val MAX_TRAVERSAL_DEPTH = 6
    }
}
