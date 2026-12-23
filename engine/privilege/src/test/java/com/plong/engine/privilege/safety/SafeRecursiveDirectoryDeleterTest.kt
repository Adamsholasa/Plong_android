package com.plong.engine.privilege.safety

import com.plong.engine.privilege.DeletionTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class SafeRecursiveDirectoryDeleterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun emptyFolder_isDeletedCleanlyAndReportedAccurately() {
        val root = tempFolder.newFolder("root_empty")
        val emptyDir = File(root, "Downloads/EmptyFolder").apply { mkdirs() }

        val report = SafeRecursiveDirectoryDeleter.deleteDirectorySafely(
            target = DeletionTarget.FileTarget(
                absolutePath = emptyDir.absolutePath,
                expectedBytes = 0L,
                expectedName = emptyDir.name,
                expectedParentPath = emptyDir.parentFile?.absolutePath,
                allowedRootPath = root.absolutePath,
                allowRecursiveDirectory = true,
            ),
            allowedRoots = listOf(root),
            latestWhitelist = emptySet(),
            isAppPackageProtectedOrActive = { false },
        )

        assertTrue(report.rootDeleted)
        assertFalse(emptyDir.exists())
        assertEquals(0, report.deletedFilesCount)
        assertEquals(1, report.deletedDirsCount)
        assertEquals(0, report.failedCount)
        assertEquals(0, report.blockedBySafetyCount)
    }

    @Test
    fun folderWithNormalFiles_deletesAllFilesAndFolder() {
        val root = tempFolder.newFolder("root_normal")
        val targetDir = File(root, "Downloads/TempPack").apply { mkdirs() }
        val f1 = File(targetDir, "a.tmp").apply { writeText("hello world") }
        val f2 = File(targetDir, "b.log").apply { writeText("1234567890") }
        val expectedBytes = f1.length() + f2.length()

        val report = SafeRecursiveDirectoryDeleter.deleteDirectorySafely(
            target = DeletionTarget.FileTarget(
                absolutePath = targetDir.absolutePath,
                expectedBytes = expectedBytes,
                expectedName = targetDir.name,
                expectedParentPath = targetDir.parentFile?.absolutePath,
                allowedRootPath = root.absolutePath,
                allowRecursiveDirectory = true,
            ),
            allowedRoots = listOf(root),
            latestWhitelist = emptySet(),
            isAppPackageProtectedOrActive = { false },
        )

        assertTrue(report.rootDeleted)
        assertFalse(targetDir.exists())
        assertEquals(2, report.deletedFilesCount)
        assertEquals(1, report.deletedDirsCount)
        assertEquals(expectedBytes, report.bytesDeleted)
        assertEquals(0, report.failedCount)
    }

    @Test
    fun nestedFolders_deletesDeepHierarchyPostOrder() {
        val root = tempFolder.newFolder("root_nested")
        val targetDir = File(root, "Downloads/Nested").apply { mkdirs() }
        val subA = File(targetDir, "level1/level2a").apply { mkdirs() }
        val subB = File(targetDir, "level1/level2b").apply { mkdirs() }
        val fileA = File(subA, "cache1.tmp").apply { writeText("aaaa") }
        val fileB = File(subB, "cache2.log").apply { writeText("bbbbbb") }
        val expectedBytes = fileA.length() + fileB.length()

        val report = SafeRecursiveDirectoryDeleter.deleteDirectorySafely(
            target = DeletionTarget.FileTarget(
                absolutePath = targetDir.absolutePath,
                expectedBytes = expectedBytes,
                expectedName = targetDir.name,
                expectedParentPath = targetDir.parentFile?.absolutePath,
                allowedRootPath = root.absolutePath,
                allowRecursiveDirectory = true,
            ),
            allowedRoots = listOf(root),
            latestWhitelist = emptySet(),
            isAppPackageProtectedOrActive = { false },
        )

        assertTrue(report.rootDeleted)
        assertFalse(targetDir.exists())
        assertEquals(2, report.deletedFilesCount)
        assertEquals(4, report.deletedDirsCount) // level2a, level2b, level1, Nested
        assertEquals(expectedBytes, report.bytesDeleted)
        assertEquals(0, report.failedCount)
    }

    @Test
    fun folderContainingDatabase_isBlockedAndUntouched() {
        val root = tempFolder.newFolder("root_db")
        val targetDir = File(root, "Downloads/ChatExport").apply { mkdirs() }
        val safeFile = File(targetDir, "junk.tmp").apply { writeText("junk") }
        val dbDir = File(targetDir, "Databases").apply { mkdirs() }
        val dbFile = File(dbDir, "msgstore.db.crypt14").apply { writeText("chat backup") }

        val report = SafeRecursiveDirectoryDeleter.deleteDirectorySafely(
            target = DeletionTarget.FileTarget(
                absolutePath = targetDir.absolutePath,
                expectedBytes = safeFile.length() + dbFile.length(),
                expectedName = targetDir.name,
                expectedParentPath = targetDir.parentFile?.absolutePath,
                allowedRootPath = root.absolutePath,
                allowRecursiveDirectory = true,
            ),
            allowedRoots = listOf(root),
            latestWhitelist = emptySet(),
            isAppPackageProtectedOrActive = { false },
        )

        assertFalse(report.rootDeleted)
        assertTrue(report.blockedBySafetyCount > 0)
        assertTrue(dbFile.exists())
        assertTrue(targetDir.exists())
        assertEquals(0, report.deletedFilesCount)
    }

    @Test
    fun folderContainingWhitelistedFile_isBlockedAndProtected() {
        val root = tempFolder.newFolder("root_wl")
        val targetDir = File(root, "Documents/Project").apply { mkdirs() }
        val keepFile = File(targetDir, "important.pdf").apply { writeText("important pdf") }
        val tempFile = File(targetDir, "scratch.tmp").apply { writeText("scratch") }

        val report = SafeRecursiveDirectoryDeleter.deleteDirectorySafely(
            target = DeletionTarget.FileTarget(
                absolutePath = targetDir.absolutePath,
                expectedBytes = keepFile.length() + tempFile.length(),
                expectedName = targetDir.name,
                expectedParentPath = targetDir.parentFile?.absolutePath,
                allowedRootPath = root.absolutePath,
                allowRecursiveDirectory = true,
            ),
            allowedRoots = listOf(root),
            latestWhitelist = setOf(keepFile.absolutePath),
            isAppPackageProtectedOrActive = { false },
        )

        assertFalse(report.rootDeleted)
        assertTrue(report.blockedBySafetyCount > 0)
        assertTrue(keepFile.exists())
        assertTrue(targetDir.exists())
        assertEquals(0, report.deletedFilesCount)
    }

    @Test
    fun folderContainingSymlink_isBlockedAndTargetOutsideUntouched() {
        val root = tempFolder.newFolder("root_symlink")
        val outsideSecret = tempFolder.newFile("outside_secret.txt").apply { writeText("do not touch") }
        val targetDir = File(root, "Downloads/TrickyDir").apply { mkdirs() }
        val link = File(targetDir, "sneaky_link.tmp")
        Files.createSymbolicLink(link.toPath(), outsideSecret.toPath())

        val report = SafeRecursiveDirectoryDeleter.deleteDirectorySafely(
            target = DeletionTarget.FileTarget(
                absolutePath = targetDir.absolutePath,
                expectedBytes = 0L,
                expectedName = targetDir.name,
                expectedParentPath = targetDir.parentFile?.absolutePath,
                allowedRootPath = root.absolutePath,
                allowRecursiveDirectory = true,
            ),
            allowedRoots = listOf(root),
            latestWhitelist = emptySet(),
            isAppPackageProtectedOrActive = { false },
        )

        assertFalse(report.rootDeleted)
        assertTrue(report.blockedBySafetyCount > 0)
        assertTrue(outsideSecret.exists())
        assertEquals("do not touch", outsideSecret.readText())
        assertTrue(targetDir.exists())
    }

    @Test
    fun partialFileDeletionFailure_neverClaimsFolderDeleted() {
        val root = tempFolder.newFolder("root_partial")
        val targetDir = File(root, "Downloads/PartialDir").apply { mkdirs() }
        val deletableFile = File(targetDir, "ok.tmp").apply { writeText("ok123") }
        val lockedFile = File(targetDir, "locked.tmp").apply { writeText("locked") }
        val expectedDeletedBytes = deletableFile.length()

        val report = SafeRecursiveDirectoryDeleter.deleteDirectorySafely(
            target = DeletionTarget.FileTarget(
                absolutePath = targetDir.absolutePath,
                expectedBytes = expectedDeletedBytes + lockedFile.length(),
                expectedName = targetDir.name,
                expectedParentPath = targetDir.parentFile?.absolutePath,
                allowedRootPath = root.absolutePath,
                allowRecursiveDirectory = true,
            ),
            allowedRoots = listOf(root),
            latestWhitelist = emptySet(),
            isAppPackageProtectedOrActive = { false },
            fileDeleter = { file ->
                if (file.name == "locked.tmp") {
                    false
                } else {
                    file.delete()
                }
            },
        )

        assertFalse(report.rootDeleted)
        assertFalse(deletableFile.exists())
        assertTrue(lockedFile.exists())
        assertTrue(targetDir.exists())
        assertEquals(1, report.deletedFilesCount)
        assertEquals(1, report.failedCount)
        assertEquals(expectedDeletedBytes, report.bytesDeleted)
    }

    @Test
    fun parentDirectoryChangedMidOperation_abortsImmediately() {
        val root = tempFolder.newFolder("root_parent_swap")
        val parentDir = File(root, "StageA").apply { mkdirs() }
        val decoyParent = File(root, "StageB").apply { mkdirs() }
        val targetDir = File(parentDir, "ToDelete").apply { mkdirs() }
        val f1 = File(targetDir, "a.tmp").apply { writeText("first") }
        val f2 = File(targetDir, "b.tmp").apply { writeText("second") }

        var swapped = false
        val report = SafeRecursiveDirectoryDeleter.deleteDirectorySafely(
            target = DeletionTarget.FileTarget(
                absolutePath = targetDir.absolutePath,
                expectedBytes = f1.length() + f2.length(),
                expectedName = targetDir.name,
                expectedParentPath = parentDir.absolutePath,
                allowedRootPath = root.absolutePath,
                allowRecursiveDirectory = true,
            ),
            allowedRoots = listOf(root),
            latestWhitelist = emptySet(),
            isAppPackageProtectedOrActive = { false },
            onBeforeChildProcess = {
                if (!swapped) {
                    swapped = true
                    // Simulate parent directory being renamed and replaced with a symlink mid-operation
                    val movedParent = File(root, "StageA_moved")
                    assertTrue(parentDir.renameTo(movedParent))
                    Files.createSymbolicLink(parentDir.toPath(), decoyParent.toPath())
                }
            },
        )

        assertFalse(report.rootDeleted)
        assertTrue(report.abortedDueToSafety)
        assertTrue(report.blockedBySafetyCount > 0)
        assertEquals(0, report.deletedFilesCount)
        // Verify moved files are completely intact
        assertTrue(File(root, "StageA_moved/ToDelete/a.tmp").exists())
        assertTrue(File(root, "StageA_moved/ToDelete/b.tmp").exists())
    }
}
