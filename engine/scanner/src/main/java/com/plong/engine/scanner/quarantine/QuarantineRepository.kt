package com.plong.engine.scanner.quarantine

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.plong.core.common.coroutines.IoDispatcher
import com.plong.core.common.storage.StorageStatsHelper
import com.plong.core.database.dao.QuarantineDao
import com.plong.core.database.entity.QuarantineItemEntity
import com.plong.core.database.model.QuarantineSourceType
import com.plong.core.datastore.PlongPreferencesDataSource
import com.plong.engine.privilege.DeletionTarget
import com.plong.engine.privilege.PrivilegeEngine
import com.plong.engine.privilege.safety.DeletionSafetyGuard
import com.plong.engine.privilege.safety.GuardVerdict
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local quarantine repository storing recoverable files under `filesDir/plong_quarantine/` (FR-25).
 *
 * Security invariants:
 * - Every move passes [DeletionSafetyGuard] & latest [PlongPreferencesDataSource] whitelist checks.
 * - Free space check (`availableBytes > sizeBytes + 16 MB`) fails closed before copying.
 * - Copied byte count is verified strictly before deleting the original file.
 * - If deleting the original fails after copy + DB insert, BOTH the copied file and DB row are
 *   rolled back so no orphaned duplicate remains.
 * - Purge and delete operations strictly refuse symlinks or paths escaping `plong_quarantine/`.
 */
@Singleton
class QuarantineRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val quarantineDao: QuarantineDao,
    private val preferencesDataSource: PlongPreferencesDataSource,
    private val deletionSafetyGuard: DeletionSafetyGuard,
    private val privilegeEngine: PrivilegeEngine,
    private val storageStatsHelper: StorageStatsHelper,
) {
    private val quarantineRoot: File
        get() = File(context.filesDir, QuarantinePolicy.QUARANTINE_DIR_NAME)

    fun observeItems(): Flow<List<QuarantineItemEntity>> = quarantineDao.observeAll()

    fun observeTotalSizeBytes(): Flow<Long> = quarantineDao.observeTotalSizeBytes()

    fun observeCount(): Flow<Int> = quarantineDao.observeCount()

    suspend fun moveToQuarantine(
        target: DeletionTarget,
        originalParentUri: String? = null,
        mimeType: String? = null,
    ): QuarantineMoveResult = withContext(ioDispatcher) {
        val prefs = preferencesDataSource.preferencesFlow.first()
        val nowMs = System.currentTimeMillis()
        val retentionDays = prefs.trashRetentionDays

        val verdict = deletionSafetyGuard.evaluate(target)
        when (verdict) {
            is GuardVerdict.Missing -> return@withContext QuarantineMoveResult.Failed("File asal sudah tidak ditemukan.")
            is GuardVerdict.Blocked -> return@withContext QuarantineMoveResult.BlockedBySafety(verdict.detail)
            is GuardVerdict.Allowed -> Unit
        }

        val sourceInfo = when (target) {
            is DeletionTarget.FileTarget -> {
                val src = File(target.absolutePath)
                if (!src.exists() || src.isDirectory || Files.isSymbolicLink(src.toPath())) {
                    return@withContext QuarantineMoveResult.BlockedBySafety("Target bukan file reguler yang aman.")
                }
                SourceDescriptor(
                    sourceType = QuarantineSourceType.LOCAL_FILE,
                    displayName = target.expectedName?.takeIf { it.isNotBlank() } ?: src.name,
                    originalPathOrUri = src.absolutePath,
                    parentUri = originalParentUri ?: src.parentFile?.absolutePath,
                    sizeBytes = src.length(),
                    mimeType = mimeType,
                    openInput = { FileInputStream(src) },
                )
            }

            is DeletionTarget.UriTarget -> {
                val doc = DocumentFile.fromSingleUri(context, target.uri)
                if (doc == null || !doc.exists() || doc.isDirectory) {
                    return@withContext QuarantineMoveResult.Failed("Dokumen SAF tidak ditemukan atau bukan file.")
                }
                val docSize = doc.length().takeIf { it >= 0L } ?: target.expectedBytes
                val displayName = target.expectedName?.takeIf { it.isNotBlank() }
                    ?: doc.name?.takeIf { it.isNotBlank() }
                    ?: "file_saf"
                SourceDescriptor(
                    sourceType = QuarantineSourceType.SAF_DOCUMENT,
                    displayName = displayName,
                    originalPathOrUri = target.uri.toString(),
                    parentUri = originalParentUri,
                    sizeBytes = docSize,
                    mimeType = mimeType ?: target.mimeType ?: doc.type,
                    openInput = {
                        context.contentResolver.openInputStream(target.uri)
                    },
                )
            }
        }

        val availableBytes = storageStatsHelper.getInternalStorageInfo().availableBytes
        if (!QuarantinePolicy.hasSufficientSpace(availableBytes, sourceInfo.sizeBytes)) {
            return@withContext QuarantineMoveResult.InsufficientSpace(
                requiredBytes = QuarantinePolicy.requiredAvailableBytes(sourceInfo.sizeBytes),
                availableBytes = availableBytes,
            )
        }

        val root = quarantineRoot
        if (!ensureQuarantineRoot(root)) {
            return@withContext QuarantineMoveResult.Failed("Gagal menyiapkan folder karantina lokal.")
        }

        val quarantineFileName = "${UUID.randomUUID()}.qfile"
        val destFile = QuarantinePolicy.resolveSafeQuarantineFile(root, quarantineFileName)
            ?: return@withContext QuarantineMoveResult.Failed("Nama file karantina tidak valid.")

        val copiedBytes = try {
            sourceInfo.openInput()?.use { input ->
                FileOutputStream(destFile).use { output ->
                    copyStream(input, output)
                }
            } ?: return@withContext QuarantineMoveResult.Failed("Gagal membuka file asal untuk disalin.")
        } catch (t: Throwable) {
            QuarantinePolicy.safeDeleteQuarantineFile(root, quarantineFileName)
            return@withContext QuarantineMoveResult.CopyVerificationFailed(
                t.message ?: "Gagal menyalin file ke karantina.",
            )
        }

        if (copiedBytes != sourceInfo.sizeBytes || destFile.length() != sourceInfo.sizeBytes) {
            QuarantinePolicy.safeDeleteQuarantineFile(root, quarantineFileName)
            return@withContext QuarantineMoveResult.CopyVerificationFailed(
                "Ukuran salinan ($copiedBytes B) tidak sesuai file asal (${sourceInfo.sizeBytes} B).",
            )
        }

        val entity = QuarantineItemEntity(
            quarantinedFileName = quarantineFileName,
            originalDisplayName = sourceInfo.displayName,
            originalPathOrUri = sourceInfo.originalPathOrUri,
            originalParentUri = sourceInfo.parentUri,
            sourceType = sourceInfo.sourceType,
            sizeBytes = copiedBytes,
            mimeType = sourceInfo.mimeType,
            quarantinedAt = nowMs,
            expiresAt = QuarantinePolicy.computeExpiresAtMs(nowMs, retentionDays),
        )

        val insertedId = try {
            quarantineDao.insert(entity)
        } catch (t: Throwable) {
            QuarantinePolicy.safeDeleteQuarantineFile(root, quarantineFileName)
            return@withContext QuarantineMoveResult.Failed(
                "Gagal mencatat item karantina ke database: ${t.message}",
            )
        }

        // Delete original ONLY after copy verification AND Room record succeeded.
        val deleteResult = privilegeEngine.deleteTargets(listOf(target))
        if (deleteResult.deletedCount < 1 || deleteResult.failedCount > 0 || deleteResult.blockedBySafetyCount > 0) {
            // Mandatory rollback: remove copied quarantine file & DB row to leave zero orphaned duplicate.
            QuarantinePolicy.safeDeleteQuarantineFile(root, quarantineFileName)
            runCatching { quarantineDao.deleteById(insertedId) }
            val reason = when {
                deleteResult.blockedBySafetyCount > 0 -> "File asal dilindungi aturan keamanan."
                deleteResult.requiresUserConfirmationUris.isNotEmpty() -> "File asal memerlukan konfirmasi sistem MediaStore."
                else -> "File asal gagal dihapus setelah disalin."
            }
            return@withContext QuarantineMoveResult.SourceDeleteFailedRolledBack(reason)
        }

        QuarantineMoveResult.Success(entity.copy(id = insertedId))
    }

    suspend fun restore(itemId: Long): QuarantineRestoreResult = withContext(ioDispatcher) {
        val item = quarantineDao.getById(itemId)
            ?: return@withContext QuarantineRestoreResult.MissingQuarantineFile("Item karantina tidak ditemukan.")

        val root = quarantineRoot
        val quarantinedFile = QuarantinePolicy.resolveSafeQuarantineFile(root, item.quarantinedFileName)
            ?: return@withContext QuarantineRestoreResult.MissingQuarantineFile("Lokasi file karantina tidak valid.")
        if (!Files.exists(quarantinedFile.toPath(), LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(quarantinedFile.toPath())) {
            quarantineDao.deleteById(item.id)
            return@withContext QuarantineRestoreResult.MissingQuarantineFile("File di folder karantina sudah tidak ada.")
        }

        when (item.sourceType) {
            QuarantineSourceType.LOCAL_FILE -> restoreLocalFile(root, quarantinedFile, item)
            QuarantineSourceType.SAF_DOCUMENT -> restoreSafDocument(root, quarantinedFile, item)
        }
    }

    private suspend fun restoreLocalFile(
        root: File,
        quarantinedFile: File,
        item: QuarantineItemEntity,
    ): QuarantineRestoreResult {
        val originalFile = File(item.originalPathOrUri)
        val parentDir = originalFile.parentFile
            ?: return QuarantineRestoreResult.ParentMissing("Folder asal tidak valid.")
        if (!parentDir.exists() && !parentDir.mkdirs()) {
            return QuarantineRestoreResult.ParentMissing("Folder asal tidak tersedia dan tidak bisa dibuat ulang.")
        }

        val existingNames = parentDir.list()?.toSet().orEmpty()
        val resolvedName = QuarantinePolicy.resolveNonCollidingFileName(item.originalDisplayName, existingNames)
        val renamed = resolvedName != item.originalDisplayName
        val destFile = File(parentDir, resolvedName)

        val copiedBytes = try {
            FileInputStream(quarantinedFile).use { input ->
                FileOutputStream(destFile).use { output ->
                    copyStream(input, output)
                }
            }
        } catch (t: Throwable) {
            runCatching { destFile.delete() }
            return QuarantineRestoreResult.Failed("Gagal memulihkan file: ${t.message}")
        }

        if (copiedBytes != item.sizeBytes || destFile.length() != item.sizeBytes) {
            runCatching { destFile.delete() }
            return QuarantineRestoreResult.Failed("Verifikasi ukuran hasil pulihan gagal; salinan karantina tetap disimpan.")
        }

        QuarantinePolicy.safeDeleteQuarantineFile(root, item.quarantinedFileName)
        quarantineDao.deleteById(item.id)
        return QuarantineRestoreResult.Success(resolvedName, renamed)
    }

    private suspend fun restoreSafDocument(
        root: File,
        quarantinedFile: File,
        item: QuarantineItemEntity,
    ): QuarantineRestoreResult {
        val parentUriString = item.originalParentUri
            ?: return QuarantineRestoreResult.ParentMissing(
                "Izin folder SAF asal tidak tersimpan. Hubungkan ulang folder di Pusat Izin.",
            )
        val parentUri = runCatching { Uri.parse(parentUriString) }.getOrNull()
            ?: return QuarantineRestoreResult.ParentMissing("URI folder SAF asal tidak valid.")

        val hasWriteGrant = hasPersistedWriteGrant(parentUri)
        if (!hasWriteGrant) {
            return QuarantineRestoreResult.PermissionRevoked(
                "Izin folder SAF sudah dicabut. Pilih ulang foldernya di Pusat Izin lalu coba pulihkan lagi.",
            )
        }

        val parentDoc = DocumentFile.fromTreeUri(context, parentUri)
            ?: DocumentFile.fromSingleUri(context, parentUri)
        if (parentDoc == null || !parentDoc.exists() || !parentDoc.isDirectory || !parentDoc.canWrite()) {
            return QuarantineRestoreResult.ParentMissing(
                "Folder SAF asal sudah hilang atau tidak bisa ditulis. File tetap aman di karantina.",
            )
        }

        val existingNames = parentDoc.listFiles().mapNotNull { it.name }.toSet()
        val resolvedName = QuarantinePolicy.resolveNonCollidingFileName(item.originalDisplayName, existingNames)
        val renamed = resolvedName != item.originalDisplayName
        val mime = item.mimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"

        val createdDoc = parentDoc.createFile(mime, resolvedName)
            ?: return QuarantineRestoreResult.Failed("Gagal membuat file tujuan di folder SAF.")

        val copiedBytes = try {
            FileInputStream(quarantinedFile).use { input ->
                context.contentResolver.openOutputStream(createdDoc.uri)?.use { output ->
                    copyStream(input, output)
                } ?: throw IllegalStateException("OutputStream SAF bernilai null")
            }
        } catch (t: Throwable) {
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, createdDoc.uri) }
            return QuarantineRestoreResult.Failed("Gagal menulis file pulihan SAF: ${t.message}")
        }

        if (copiedBytes != item.sizeBytes) {
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, createdDoc.uri) }
            return QuarantineRestoreResult.Failed("Ukuran file pulihan tidak cocok; file tetap aman di karantina.")
        }

        QuarantinePolicy.safeDeleteQuarantineFile(root, item.quarantinedFileName)
        quarantineDao.deleteById(item.id)
        return QuarantineRestoreResult.Success(resolvedName, renamed)
    }

    suspend fun deletePermanently(itemId: Long): Boolean = withContext(ioDispatcher) {
        val item = quarantineDao.getById(itemId) ?: return@withContext false
        val deleted = QuarantinePolicy.safeDeleteQuarantineFile(quarantineRoot, item.quarantinedFileName)
        if (deleted) {
            quarantineDao.deleteById(item.id)
        }
        deleted
    }

    suspend fun purgeExpired(nowMs: Long = System.currentTimeMillis()): QuarantinePurgeResult =
        withContext(ioDispatcher) {
            val expired = quarantineDao.getExpired(nowMs)
            purgeItems(expired)
        }

    suspend fun purgeAll(): QuarantinePurgeResult = withContext(ioDispatcher) {
        val all = quarantineDao.getAll()
        purgeItems(all)
    }

    private suspend fun purgeItems(items: List<QuarantineItemEntity>): QuarantinePurgeResult {
        val root = quarantineRoot
        var purged = 0
        var freedBytes = 0L
        var skippedSafety = 0
        var failed = 0

        for (item in items) {
            val safeFile = QuarantinePolicy.resolveSafeQuarantineFile(root, item.quarantinedFileName)
            if (safeFile == null) {
                skippedSafety++
                continue
            }
            val deleted = QuarantinePolicy.safeDeleteQuarantineFile(root, item.quarantinedFileName)
            if (deleted) {
                quarantineDao.deleteById(item.id)
                purged++
                freedBytes += item.sizeBytes.coerceAtLeast(0L)
            } else {
                failed++
            }
        }
        return QuarantinePurgeResult(
            purgedCount = purged,
            freedBytes = freedBytes,
            skippedSafetyCount = skippedSafety,
            failedCount = failed,
        )
    }

    private fun hasPersistedWriteGrant(targetUri: Uri): Boolean {
        val persisted = runCatching { context.contentResolver.persistedUriPermissions }
            .getOrDefault(emptyList())
        val targetStr = targetUri.toString()
        return persisted.any { perm ->
            perm.isWritePermission && (
                perm.uri.toString() == targetStr ||
                    targetStr.startsWith(perm.uri.toString())
                )
        }
    }

    private fun ensureQuarantineRoot(root: File): Boolean {
        if (root.exists()) {
            return root.isDirectory && !Files.isSymbolicLink(root.toPath())
        }
        return root.mkdirs()
    }

    private fun copyStream(input: InputStream, output: OutputStream): Long {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
            total += read
        }
        output.flush()
        return total
    }

    private data class SourceDescriptor(
        val sourceType: QuarantineSourceType,
        val displayName: String,
        val originalPathOrUri: String,
        val parentUri: String?,
        val sizeBytes: Long,
        val mimeType: String?,
        val openInput: () -> InputStream?,
    )
}
