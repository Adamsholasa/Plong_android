package com.plong.engine.scanner.quarantine

import com.plong.core.database.entity.QuarantineItemEntity
import com.plong.core.database.model.QuarantineSourceType
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.UUID

/**
 * Pure JVM-testable local quarantine engine core implementing copy-verify-delete with mandatory
 * rollback, name-collision-safe restore, and strict canonical-root anti-traversal purge.
 */
object LocalQuarantineCore {

    fun moveLocalFileToQuarantine(
        sourceFile: File,
        quarantineRoot: File,
        availableBytes: Long,
        retentionDays: Int,
        nowMs: Long,
        isAllowedBySafetyGuard: (File) -> String?,
        insertDbRecord: (QuarantineItemEntity) -> Long,
        deleteDbRecord: (Long) -> Unit,
        deleteOriginal: (File) -> Boolean,
    ): QuarantineMoveResult {
        val blockReason = isAllowedBySafetyGuard(sourceFile)
        if (blockReason != null) {
            return QuarantineMoveResult.BlockedBySafety(blockReason)
        }
        if (!sourceFile.exists() || sourceFile.isDirectory || Files.isSymbolicLink(sourceFile.toPath())) {
            return QuarantineMoveResult.BlockedBySafety("Target bukan file reguler yang aman.")
        }

        val sizeBytes = sourceFile.length()
        if (!QuarantinePolicy.hasSufficientSpace(availableBytes, sizeBytes)) {
            return QuarantineMoveResult.InsufficientSpace(
                requiredBytes = QuarantinePolicy.requiredAvailableBytes(sizeBytes),
                availableBytes = availableBytes,
            )
        }

        if (!quarantineRoot.exists() && !quarantineRoot.mkdirs()) {
            return QuarantineMoveResult.Failed("Gagal membuat folder karantina lokal.")
        }
        if (Files.isSymbolicLink(quarantineRoot.toPath()) || !quarantineRoot.isDirectory) {
            return QuarantineMoveResult.BlockedBySafety("Folder karantina tidak valid.")
        }

        val quarantineFileName = "${UUID.randomUUID()}.qfile"
        val destFile = QuarantinePolicy.resolveSafeQuarantineFile(quarantineRoot, quarantineFileName)
            ?: return QuarantineMoveResult.Failed("Nama file karantina tidak aman.")

        val copiedBytes = try {
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(destFile).use { output ->
                    val buffer = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        total += read
                    }
                    output.flush()
                    total
                }
            }
        } catch (t: Throwable) {
            QuarantinePolicy.safeDeleteQuarantineFile(quarantineRoot, quarantineFileName)
            return QuarantineMoveResult.CopyVerificationFailed(t.message ?: "Gagal menyalin file.")
        }

        if (copiedBytes != sizeBytes || destFile.length() != sizeBytes) {
            QuarantinePolicy.safeDeleteQuarantineFile(quarantineRoot, quarantineFileName)
            return QuarantineMoveResult.CopyVerificationFailed("Ukuran salinan tidak cocok.")
        }

        val entity = QuarantineItemEntity(
            quarantinedFileName = quarantineFileName,
            originalDisplayName = sourceFile.name,
            originalPathOrUri = sourceFile.absolutePath,
            originalParentUri = sourceFile.parentFile?.absolutePath,
            sourceType = QuarantineSourceType.LOCAL_FILE,
            sizeBytes = copiedBytes,
            mimeType = null,
            quarantinedAt = nowMs,
            expiresAt = QuarantinePolicy.computeExpiresAtMs(nowMs, retentionDays),
        )

        val rowId = try {
            insertDbRecord(entity)
        } catch (t: Throwable) {
            QuarantinePolicy.safeDeleteQuarantineFile(quarantineRoot, quarantineFileName)
            return QuarantineMoveResult.Failed(t.message ?: "Gagal menyimpan record Room.")
        }

        val originalDeleted = runCatching { deleteOriginal(sourceFile) }.getOrDefault(false) &&
            !Files.exists(sourceFile.toPath(), LinkOption.NOFOLLOW_LINKS)
        if (!originalDeleted) {
            // Mandatory rollback to leave zero orphaned duplicate.
            QuarantinePolicy.safeDeleteQuarantineFile(quarantineRoot, quarantineFileName)
            deleteDbRecord(rowId)
            return QuarantineMoveResult.SourceDeleteFailedRolledBack(
                "File asal gagal dihapus; salinan karantina dan record database telah di-rollback.",
            )
        }

        return QuarantineMoveResult.Success(entity.copy(id = rowId))
    }

    fun restoreLocalFile(
        quarantineRoot: File,
        item: QuarantineItemEntity,
        deleteDbRecord: (Long) -> Unit,
    ): QuarantineRestoreResult {
        val quarantinedFile = QuarantinePolicy.resolveSafeQuarantineFile(quarantineRoot, item.quarantinedFileName)
            ?: return QuarantineRestoreResult.MissingQuarantineFile("Path karantina tidak valid.")
        if (!Files.exists(quarantinedFile.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            return QuarantineRestoreResult.MissingQuarantineFile("File karantina hilang.")
        }

        val originalFile = File(item.originalPathOrUri)
        val parentDir = originalFile.parentFile
            ?: return QuarantineRestoreResult.ParentMissing("Folder asal tidak valid.")
        if (!parentDir.exists() && !parentDir.mkdirs()) {
            return QuarantineRestoreResult.ParentMissing("Folder asal gagal dibuat ulang.")
        }

        val existingNames = parentDir.list()?.toSet().orEmpty()
        val resolvedName = QuarantinePolicy.resolveNonCollidingFileName(item.originalDisplayName, existingNames)
        val destFile = File(parentDir, resolvedName)

        val copiedBytes = try {
            FileInputStream(quarantinedFile).use { input ->
                FileOutputStream(destFile).use { output ->
                    val buffer = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        total += read
                    }
                    output.flush()
                    total
                }
            }
        } catch (t: Throwable) {
            runCatching { destFile.delete() }
            return QuarantineRestoreResult.Failed(t.message ?: "Gagal memulihkan file.")
        }

        if (copiedBytes != item.sizeBytes || destFile.length() != item.sizeBytes) {
            runCatching { destFile.delete() }
            return QuarantineRestoreResult.Failed("Verifikasi ukuran hasil pulihan gagal.")
        }

        QuarantinePolicy.safeDeleteQuarantineFile(quarantineRoot, item.quarantinedFileName)
        deleteDbRecord(item.id)
        return QuarantineRestoreResult.Success(resolvedName, resolvedName != item.originalDisplayName)
    }

    fun purgeExpired(
        quarantineRoot: File,
        items: List<QuarantineItemEntity>,
        nowMs: Long,
        deleteDbRecord: (Long) -> Unit,
    ): QuarantinePurgeResult {
        var purged = 0
        var freed = 0L
        var skippedSafety = 0
        var failed = 0

        for (item in items) {
            if (item.expiresAt > nowMs) continue
            val safeFile = QuarantinePolicy.resolveSafeQuarantineFile(quarantineRoot, item.quarantinedFileName)
            if (safeFile == null) {
                skippedSafety++
                continue
            }
            if (QuarantinePolicy.safeDeleteQuarantineFile(quarantineRoot, item.quarantinedFileName)) {
                deleteDbRecord(item.id)
                purged++
                freed += item.sizeBytes.coerceAtLeast(0L)
            } else {
                failed++
            }
        }
        return QuarantinePurgeResult(purged, freed, skippedSafety, failed)
    }
}
