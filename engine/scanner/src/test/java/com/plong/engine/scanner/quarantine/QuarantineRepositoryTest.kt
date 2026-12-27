package com.plong.engine.scanner.quarantine

import com.plong.core.database.entity.QuarantineItemEntity
import com.plong.core.database.model.QuarantineSourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class QuarantineRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun moveLocalFileToQuarantine_successCopiesVerifiesAndRemovesOriginal() {
        val root = tempFolder.newFolder("q_ok")
        val srcDir = tempFolder.newFolder("src_ok")
        val src = File(srcDir, "cache.tmp").apply { writeText("hello quarantine world") }
        val db = mutableMapOf<Long, QuarantineItemEntity>()
        var nextId = 1L

        val result = LocalQuarantineCore.moveLocalFileToQuarantine(
            sourceFile = src,
            quarantineRoot = root,
            availableBytes = src.length() + QuarantinePolicy.FREE_SPACE_SAFETY_MARGIN_BYTES + 4096L,
            retentionDays = 7,
            nowMs = 10_000L,
            isAllowedBySafetyGuard = { null },
            insertDbRecord = { entity ->
                val id = nextId++
                db[id] = entity.copy(id = id)
                id
            },
            deleteDbRecord = { id -> db.remove(id) },
            deleteOriginal = { it.delete() },
        )

        assertTrue(result is QuarantineMoveResult.Success)
        val saved = (result as QuarantineMoveResult.Success).item
        assertFalse(src.exists())
        assertEquals(1, db.size)
        val copied = File(root, saved.quarantinedFileName)
        assertTrue(copied.exists())
        assertEquals("hello quarantine world", copied.readText())
    }

    @Test
    fun moveLocalFileToQuarantine_insufficientSpaceFailsClosed() {
        val root = tempFolder.newFolder("q_space")
        val srcDir = tempFolder.newFolder("src_space")
        val src = File(srcDir, "big.bin").apply { writeText("123456") }
        var dbInsertCalls = 0

        val result = LocalQuarantineCore.moveLocalFileToQuarantine(
            sourceFile = src,
            quarantineRoot = root,
            availableBytes = QuarantinePolicy.FREE_SPACE_SAFETY_MARGIN_BYTES, // missing file size!
            retentionDays = 7,
            nowMs = 10_000L,
            isAllowedBySafetyGuard = { null },
            insertDbRecord = { dbInsertCalls++; 1L },
            deleteDbRecord = {},
            deleteOriginal = { it.delete() },
        )

        assertTrue(result is QuarantineMoveResult.InsufficientSpace)
        assertTrue(src.exists())
        assertEquals(0, dbInsertCalls)
        assertEquals(0, root.listFiles()?.size ?: 0)
    }

    @Test
    fun moveLocalFileToQuarantine_blockedByDatabaseOrWhitelist_failsClosed() {
        val root = tempFolder.newFolder("q_blocked")
        val srcDir = tempFolder.newFolder("src_blocked")
        val dbFile = File(srcDir, "msgstore.db.crypt14").apply { writeText("chat") }
        var copied = false

        val result = LocalQuarantineCore.moveLocalFileToQuarantine(
            sourceFile = dbFile,
            quarantineRoot = root,
            availableBytes = 100L * 1024L * 1024L,
            retentionDays = 7,
            nowMs = 10_000L,
            isAllowedBySafetyGuard = { "Database chat dilindungi permanen." },
            insertDbRecord = { copied = true; 1L },
            deleteDbRecord = {},
            deleteOriginal = { it.delete() },
        )

        assertTrue(result is QuarantineMoveResult.BlockedBySafety)
        assertTrue(dbFile.exists())
        assertFalse(copied)
    }

    @Test
    fun moveLocalFileToQuarantine_sourceDeleteFailure_rollsBackCopyAndDbRow() {
        val root = tempFolder.newFolder("q_rollback")
        val srcDir = tempFolder.newFolder("src_rollback")
        val src = File(srcDir, "locked.tmp").apply { writeText("rollback test content") }
        val db = mutableMapOf<Long, QuarantineItemEntity>()

        val result = LocalQuarantineCore.moveLocalFileToQuarantine(
            sourceFile = src,
            quarantineRoot = root,
            availableBytes = src.length() + QuarantinePolicy.FREE_SPACE_SAFETY_MARGIN_BYTES + 1024L,
            retentionDays = 7,
            nowMs = 10_000L,
            isAllowedBySafetyGuard = { null },
            insertDbRecord = { entity ->
                db[42L] = entity.copy(id = 42L)
                42L
            },
            deleteDbRecord = { id -> db.remove(id) },
            deleteOriginal = { false }, // simulate failed source deletion
        )

        assertTrue(result is QuarantineMoveResult.SourceDeleteFailedRolledBack)
        assertTrue(src.exists())
        assertTrue("DB row must be rolled back", db.isEmpty())
        assertEquals("Quarantined copy must be rolled back", 0, root.listFiles()?.size ?: 0)
    }

    @Test
    fun restoreLocalFile_resolvesNameCollisionWithNumericSuffix() {
        val root = tempFolder.newFolder("q_restore")
        val origDir = tempFolder.newFolder("orig_restore")
        val existingFile = File(origDir, "clip.mp4").apply { writeText("new clip") }
        val qFile = File(root, "uuid-1.qfile").apply { writeText("old clip") }
        var deletedId: Long? = null

        val item = QuarantineItemEntity(
            id = 7L,
            quarantinedFileName = "uuid-1.qfile",
            originalDisplayName = "clip.mp4",
            originalPathOrUri = existingFile.absolutePath,
            originalParentUri = origDir.absolutePath,
            sourceType = QuarantineSourceType.LOCAL_FILE,
            sizeBytes = qFile.length(),
            mimeType = "video/mp4",
            quarantinedAt = 1L,
            expiresAt = 100_000L,
        )

        val result = LocalQuarantineCore.restoreLocalFile(
            quarantineRoot = root,
            item = item,
            deleteDbRecord = { deletedId = it },
        )

        assertTrue(result is QuarantineRestoreResult.Success)
        val success = result as QuarantineRestoreResult.Success
        assertTrue(success.renamedDueToCollision)
        assertEquals("clip (1).mp4", success.restoredDisplayName)
        assertEquals("new clip", existingFile.readText())
        assertEquals("old clip", File(origDir, "clip (1).mp4").readText())
        assertFalse(qFile.exists())
        assertEquals(7L, deletedId)
    }

    @Test
    fun purgeExpired_deletesOnlyExpiredAndBlocksTraversalOutsideRoot() {
        val root = tempFolder.newFolder("q_purge")
        val outsideDir = tempFolder.newFolder("outside")
        val outsideSecret = File(outsideDir, "secret.txt").apply { writeText("do not touch") }
        val expiredFile = File(root, "expired.qfile").apply { writeText("old") }
        val activeFile = File(root, "active.qfile").apply { writeText("keep") }
        val deletedIds = mutableListOf<Long>()

        val items = listOf(
            QuarantineItemEntity(
                id = 1L,
                quarantinedFileName = "expired.qfile",
                originalDisplayName = "old.tmp",
                originalPathOrUri = "/x/old.tmp",
                sourceType = QuarantineSourceType.LOCAL_FILE,
                sizeBytes = expiredFile.length(),
                quarantinedAt = 1L,
                expiresAt = 500L,
            ),
            QuarantineItemEntity(
                id = 2L,
                quarantinedFileName = "active.qfile",
                originalDisplayName = "keep.tmp",
                originalPathOrUri = "/x/keep.tmp",
                sourceType = QuarantineSourceType.LOCAL_FILE,
                sizeBytes = activeFile.length(),
                quarantinedAt = 1L,
                expiresAt = 2_000L,
            ),
            QuarantineItemEntity(
                id = 3L,
                quarantinedFileName = "../outside/secret.txt",
                originalDisplayName = "secret.txt",
                originalPathOrUri = outsideSecret.absolutePath,
                sourceType = QuarantineSourceType.LOCAL_FILE,
                sizeBytes = outsideSecret.length(),
                quarantinedAt = 1L,
                expiresAt = 100L,
            ),
        )

        val result = LocalQuarantineCore.purgeExpired(
            quarantineRoot = root,
            items = items,
            nowMs = 1_000L,
            deleteDbRecord = { deletedIds.add(it) },
        )

        assertEquals(1, result.purgedCount)
        assertEquals(1, result.skippedSafetyCount)
        assertEquals(0, result.failedCount)
        assertFalse(expiredFile.exists())
        assertTrue(activeFile.exists())
        assertTrue("File outside quarantine root must never be deleted", outsideSecret.exists())
        assertEquals(listOf(1L), deletedIds)
    }
}
