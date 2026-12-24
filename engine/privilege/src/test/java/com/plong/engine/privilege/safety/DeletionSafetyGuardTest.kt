package com.plong.engine.privilege.safety

import com.plong.engine.privilege.DeletionTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class DeletionSafetyGuardTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun fileTarget_validRegularFileInsideAllowedRoot_isAllowed() {
        val root = tempFolder.newFolder("external")
        val targetFile = File(root, "Downloads/old_temp.tmp").apply {
            parentFile?.mkdirs()
            writeText("safe temp data")
        }

        val target = DeletionTarget.FileTarget(
            absolutePath = targetFile.absolutePath,
            expectedBytes = targetFile.length(),
            expectedName = targetFile.name,
            expectedLastModifiedMs = targetFile.lastModified(),
            displayPath = "Downloads/old_temp.tmp",
            expectedParentPath = targetFile.parentFile?.absolutePath,
            allowedRootPath = root.absolutePath,
        )

        val verdict = FileTargetSafetyValidator.validateFileTarget(
            target = target,
            allowedRoots = listOf(root),
            latestWhitelist = emptySet(),
            isAppPackageProtectedOrActive = { false },
        )
        assertEquals(GuardVerdict.Allowed, verdict)
    }

    @Test
    fun fileTarget_missingFile_returnsMissing() {
        val root = tempFolder.newFolder("external_missing")
        val missing = File(root, "Downloads/gone.tmp")

        val verdict = FileTargetSafetyValidator.validateFileTarget(
            target = DeletionTarget.FileTarget(
                absolutePath = missing.absolutePath,
                expectedBytes = 100L,
                allowedRootPath = root.absolutePath,
            ),
            allowedRoots = listOf(root),
            latestWhitelist = emptySet(),
        )
        assertEquals(GuardVerdict.Missing, verdict)
    }

    @Test
    fun fileTarget_directSymlink_isBlocked() {
        val root = tempFolder.newFolder("external_sym")
        val outside = tempFolder.newFile("secret_outside.txt").apply { writeText("important") }
        val symlink = File(root, "Downloads/link.tmp").apply { parentFile?.mkdirs() }
        Files.createSymbolicLink(symlink.toPath(), outside.toPath())

        val verdict = FileTargetSafetyValidator.validateFileTarget(
            target = DeletionTarget.FileTarget(
                absolutePath = symlink.absolutePath,
                expectedBytes = outside.length(),
                allowedRootPath = root.absolutePath,
            ),
            allowedRoots = listOf(root),
            latestWhitelist = emptySet(),
        )

        assertTrue(verdict is GuardVerdict.Blocked)
        assertEquals(
            GuardBlockReason.SYMLINK_OR_PATH_TRAVERSAL,
            (verdict as GuardVerdict.Blocked).reason,
        )
    }

    @Test
    fun fileTarget_symlinkParentDirectory_isBlocked() {
        val root = tempFolder.newFolder("external_sym_parent")
        val outsideDir = tempFolder.newFolder("outside_target_dir")
        val outsideFile = File(outsideDir, "victim.tmp").apply { writeText("victim") }

        val symlinkDir = File(root, "Downloads/linked_dir").apply { parentFile?.mkdirs() }
        Files.createSymbolicLink(symlinkDir.toPath(), outsideDir.toPath())

        val targetThroughLink = File(symlinkDir, "victim.tmp")
        val verdict = FileTargetSafetyValidator.validateFileTarget(
            target = DeletionTarget.FileTarget(
                absolutePath = targetThroughLink.absolutePath,
                expectedBytes = outsideFile.length(),
                allowedRootPath = root.absolutePath,
            ),
            allowedRoots = listOf(root),
            latestWhitelist = emptySet(),
        )

        assertTrue(verdict is GuardVerdict.Blocked)
        val reason = (verdict as GuardVerdict.Blocked).reason
        assertTrue(
            reason == GuardBlockReason.OUT_OF_ALLOWED_SCOPE ||
                reason == GuardBlockReason.SYMLINK_OR_PATH_TRAVERSAL,
        )
    }

    @Test
    fun fileTarget_pathTraversalDotDot_isBlocked() {
        val root = tempFolder.newFolder("external_traversal")
        val verdict = FileTargetSafetyValidator.validateFileTarget(
            target = DeletionTarget.FileTarget(
                absolutePath = "${root.absolutePath}/Downloads/../../secret.txt",
                expectedBytes = 10L,
                allowedRootPath = root.absolutePath,
            ),
            allowedRoots = listOf(root),
            latestWhitelist = emptySet(),
        )

        assertTrue(verdict is GuardVerdict.Blocked)
        assertEquals(
            GuardBlockReason.SYMLINK_OR_PATH_TRAVERSAL,
            (verdict as GuardVerdict.Blocked).reason,
        )
    }

    @Test
    fun fileTarget_outsideAllowedRoot_isBlocked() {
        val allowedRoot = tempFolder.newFolder("allowed_root")
        val otherRoot = tempFolder.newFolder("other_root")
        val outsideFile = File(otherRoot, "temp.tmp").apply { writeText("nope") }

        val verdict = FileTargetSafetyValidator.validateFileTarget(
            target = DeletionTarget.FileTarget(
                absolutePath = outsideFile.absolutePath,
                expectedBytes = outsideFile.length(),
                allowedRootPath = allowedRoot.absolutePath,
            ),
            allowedRoots = listOf(allowedRoot),
            latestWhitelist = emptySet(),
        )

        assertTrue(verdict is GuardVerdict.Blocked)
        assertEquals(
            GuardBlockReason.OUT_OF_ALLOWED_SCOPE,
            (verdict as GuardVerdict.Blocked).reason,
        )
    }

    @Test
    fun fileTarget_identityChangedSinceScan_isBlocked() {
        val root = tempFolder.newFolder("external_identity")
        val file = File(root, "Downloads/report.tmp").apply {
            parentFile?.mkdirs()
            writeText("v1")
        }
        val scannedSize = file.length()
        val scannedModified = file.lastModified()

        // Mutate file after scan
        file.writeText("v2_longer_content_after_scan")

        val verdict = FileTargetSafetyValidator.validateFileTarget(
            target = DeletionTarget.FileTarget(
                absolutePath = file.absolutePath,
                expectedBytes = scannedSize,
                expectedName = file.name,
                expectedLastModifiedMs = scannedModified,
                expectedParentPath = file.parentFile?.absolutePath,
                allowedRootPath = root.absolutePath,
            ),
            allowedRoots = listOf(root),
            latestWhitelist = emptySet(),
        )

        assertTrue(verdict is GuardVerdict.Blocked)
        assertEquals(
            GuardBlockReason.IDENTITY_CHANGED,
            (verdict as GuardVerdict.Blocked).reason,
        )
    }

    @Test
    fun fileTarget_directoryContainingProtectedDatabase_isBlocked() {
        val root = tempFolder.newFolder("external_dir_db")
        val appDir = File(root, "Downloads/OldApp").apply { mkdirs() }
        val dbDir = File(appDir, "Databases").apply { mkdirs() }
        File(dbDir, "msgstore.db.crypt14").writeText("encrypted chat")

        val verdict = FileTargetSafetyValidator.validateFileTarget(
            target = DeletionTarget.FileTarget(
                absolutePath = appDir.absolutePath,
                expectedBytes = 0L,
                allowedRootPath = root.absolutePath,
                allowRecursiveDirectory = true,
            ),
            allowedRoots = listOf(root),
            latestWhitelist = emptySet(),
            isAppPackageProtectedOrActive = { false },
        )

        assertTrue(verdict is GuardVerdict.Blocked)
        assertEquals(
            GuardBlockReason.PROTECTED_DATABASE_OR_BACKUP,
            (verdict as GuardVerdict.Blocked).reason,
        )
    }

    @Test
    fun fileTarget_newlyAddedWhitelistEntry_blocksPreviouslyScannedFile() {
        val root = tempFolder.newFolder("external_wl")
        val file = File(root, "Documents/Kerja/scan_old.tmp").apply {
            parentFile?.mkdirs()
            writeText("keep me")
        }

        val verdict = FileTargetSafetyValidator.validateFileTarget(
            target = DeletionTarget.FileTarget(
                absolutePath = file.absolutePath,
                expectedBytes = file.length(),
                expectedName = file.name,
                expectedLastModifiedMs = file.lastModified(),
                displayPath = "Documents/Kerja/scan_old.tmp",
                allowedRootPath = root.absolutePath,
            ),
            allowedRoots = listOf(root),
            latestWhitelist = setOf(
                "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FKerja",
            ),
        )

        assertTrue(verdict is GuardVerdict.Blocked)
        assertEquals(GuardBlockReason.WHITELISTED, (verdict as GuardVerdict.Blocked).reason)
    }

    @Test
    fun uriTarget_validMediaStoreOrSafMedia_isAllowedWithoutFalseRejection() {
        val verdict = UriTargetSafetyValidator.validateUriMetadata(
            uriString = "content://media/external/images/media/1024",
            targetDisplayPath = "WhatsApp/Media/WhatsApp Images/IMG-20260101.jpg",
            expectedName = "IMG-20260101.jpg",
            expectedBytes = 250_000L,
            latestWhitelist = emptySet(),
            live = UriTargetSafetyValidator.LiveUriMetadata(
                exists = true,
                hasAccessPermission = true,
                liveName = "IMG-20260101.jpg",
                liveSizeBytes = 250_000L,
            ),
        )
        assertEquals(GuardVerdict.Allowed, verdict)
    }

    @Test
    fun uriTarget_revokedSafPermission_isBlocked() {
        val verdict = UriTargetSafetyValidator.validateUriMetadata(
            uriString = "content://com.android.externalstorage.documents/tree/primary%3AWhatsApp/document/primary%3AWhatsApp%2FMedia%2Fclip.mp4",
            targetDisplayPath = "WhatsApp/Media/clip.mp4",
            expectedName = "clip.mp4",
            expectedBytes = 5_000_000L,
            latestWhitelist = emptySet(),
            live = UriTargetSafetyValidator.LiveUriMetadata(
                exists = true,
                hasAccessPermission = false,
                liveName = "clip.mp4",
                liveSizeBytes = 5_000_000L,
            ),
        )
        assertTrue(verdict is GuardVerdict.Blocked)
        assertEquals(
            GuardBlockReason.PERMISSION_REVOKED_OR_DENIED,
            (verdict as GuardVerdict.Blocked).reason,
        )
    }

    @Test
    fun uriTarget_chatDatabaseOrWhitelistedMedia_isBlocked() {
        val dbVerdict = UriTargetSafetyValidator.validateUriMetadata(
            uriString = "content://com.android.externalstorage.documents/tree/primary%3AWhatsApp/document/primary%3AWhatsApp%2FDatabases%2Fmsgstore.db.crypt14",
            targetDisplayPath = "WhatsApp/Databases/msgstore.db.crypt14",
            expectedName = "msgstore.db.crypt14",
            expectedBytes = 12_000_000L,
            latestWhitelist = emptySet(),
            live = UriTargetSafetyValidator.LiveUriMetadata(
                exists = true,
                hasAccessPermission = true,
                liveName = "msgstore.db.crypt14",
                liveSizeBytes = 12_000_000L,
            ),
        )
        assertTrue(dbVerdict is GuardVerdict.Blocked)
        assertEquals(
            GuardBlockReason.PROTECTED_DATABASE_OR_BACKUP,
            (dbVerdict as GuardVerdict.Blocked).reason,
        )

        val wlVerdict = UriTargetSafetyValidator.validateUriMetadata(
            uriString = "content://media/external/file/555",
            targetDisplayPath = "Documents/Kerja/file.pdf",
            expectedName = "file.pdf",
            expectedBytes = 4096L,
            latestWhitelist = setOf(
                "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FKerja",
            ),
            live = UriTargetSafetyValidator.LiveUriMetadata(
                exists = true,
                hasAccessPermission = true,
                liveName = "file.pdf",
                liveSizeBytes = 4096L,
            ),
        )
        assertTrue(wlVerdict is GuardVerdict.Blocked)
        assertEquals(GuardBlockReason.WHITELISTED, (wlVerdict as GuardVerdict.Blocked).reason)
    }

    @Test
    fun uriTarget_changedMetadata_isBlocked() {
        val verdict = UriTargetSafetyValidator.validateUriMetadata(
            uriString = "content://media/external/file/888",
            targetDisplayPath = "Download/archive.tmp",
            expectedName = "archive.tmp",
            expectedBytes = 1024L,
            latestWhitelist = emptySet(),
            live = UriTargetSafetyValidator.LiveUriMetadata(
                exists = true,
                hasAccessPermission = true,
                liveName = "archive.tmp",
                liveSizeBytes = 2048L,
            ),
        )
        assertTrue(verdict is GuardVerdict.Blocked)
        assertEquals(GuardBlockReason.IDENTITY_CHANGED, (verdict as GuardVerdict.Blocked).reason)
    }

    @Test
    fun telegramDatabase_isBlockedInBothFileAndUriValidators() {
        val root = tempFolder.newFolder("external_tg_db")
        val tgFile = File(root, "Android/media/org.telegram.messenger/Telegram/Telegram Databases/cache4.db").apply {
            parentFile?.mkdirs()
            writeText("telegram sqlite db")
        }

        val fileVerdict = FileTargetSafetyValidator.validateFileTarget(
            target = DeletionTarget.FileTarget(
                absolutePath = tgFile.absolutePath,
                expectedBytes = tgFile.length(),
                expectedName = tgFile.name,
                allowedRootPath = root.absolutePath,
            ),
            allowedRoots = listOf(root),
            latestWhitelist = emptySet(),
            isAppPackageProtectedOrActive = { false },
        )
        assertTrue(fileVerdict is GuardVerdict.Blocked)
        assertEquals(
            GuardBlockReason.PROTECTED_DATABASE_OR_BACKUP,
            (fileVerdict as GuardVerdict.Blocked).reason,
        )

        val uriVerdict = UriTargetSafetyValidator.validateUriMetadata(
            uriString = "content://com.android.externalstorage.documents/tree/primary%3ATelegram/document/primary%3ATelegram%2FDatabases%2Ftgnet.dat",
            targetDisplayPath = "Telegram/Databases/tgnet.dat",
            expectedName = "tgnet.dat",
            expectedBytes = 2048L,
            latestWhitelist = emptySet(),
            live = UriTargetSafetyValidator.LiveUriMetadata(
                exists = true,
                hasAccessPermission = true,
                liveName = "tgnet.dat",
                liveSizeBytes = 2048L,
            ),
        )
        assertTrue(uriVerdict is GuardVerdict.Blocked)
        assertEquals(
            GuardBlockReason.PROTECTED_DATABASE_OR_BACKUP,
            (uriVerdict as GuardVerdict.Blocked).reason,
        )
    }

    @Test
    fun uriTarget_newlyAddedSafWhitelist_blocksPreviouslyScannedMediaStoreUri() {
        val verdict = UriTargetSafetyValidator.validateUriMetadata(
            uriString = "content://media/external/video/media/777",
            targetDisplayPath = "Documents/Kerja/presentasi.mp4",
            expectedName = "presentasi.mp4",
            expectedBytes = 15_000_000L,
            latestWhitelist = setOf(
                "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FKerja",
            ),
            live = UriTargetSafetyValidator.LiveUriMetadata(
                exists = true,
                hasAccessPermission = true,
                liveName = "presentasi.mp4",
                liveSizeBytes = 15_000_000L,
            ),
        )
        assertTrue(verdict is GuardVerdict.Blocked)
        assertEquals(GuardBlockReason.WHITELISTED, (verdict as GuardVerdict.Blocked).reason)
    }
}
