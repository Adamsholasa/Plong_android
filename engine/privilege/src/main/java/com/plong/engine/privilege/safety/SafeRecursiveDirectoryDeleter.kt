package com.plong.engine.privilege.safety

import com.plong.core.common.safety.ChatDatabaseSafetyPolicy
import com.plong.core.common.safety.WhitelistMatcher
import com.plong.engine.privilege.DeletionTarget
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

/**
 * Conservative, fail-closed recursive directory deleter backed by [FileTargetSafetyValidator].
 *
 * Guarantees:
 * - Never calls Kotlin's `File.deleteRecursively()`.
 * - Re-validates every subdirectory and every child file prior to deletion.
 * - Never follows symbolic links and never escapes allowed root boundaries.
 * - Never deletes protected chat databases, backups, or whitelisted entries.
 * - Detects mid-operation parent directory swaps/changes and aborts immediately.
 * - Reports [rootDeleted] = true ONLY when the target directory is verified non-existent after removal.
 */
object SafeRecursiveDirectoryDeleter {

    private const val MAX_RECURSION_DEPTH = 16

    data class RecursiveDeleteReport(
        val rootDeleted: Boolean,
        val deletedFilesCount: Int,
        val deletedDirsCount: Int,
        val skippedCount: Int,
        val failedCount: Int,
        val blockedBySafetyCount: Int,
        val bytesDeleted: Long,
        val abortedDueToSafety: Boolean = false,
        val abortReason: String? = null,
    )

    fun deleteDirectorySafely(
        target: DeletionTarget.FileTarget,
        allowedRoots: List<File>,
        latestWhitelist: Set<String>,
        isAppPackageProtectedOrActive: (String) -> Boolean = { true },
        fileDeleter: (File) -> Boolean = { it.delete() },
        onBeforeChildProcess: (File) -> Unit = {},
    ): RecursiveDeleteReport {
        val rootFile = File(target.absolutePath)
        val rootPath = rootFile.toPath()

        if (!Files.exists(rootPath, LinkOption.NOFOLLOW_LINKS)) {
            return RecursiveDeleteReport(
                rootDeleted = false,
                deletedFilesCount = 0,
                deletedDirsCount = 0,
                skippedCount = 1,
                failedCount = 0,
                blockedBySafetyCount = 0,
                bytesDeleted = 0L,
            )
        }

        // Pre-validate root directory through FileTargetSafetyValidator (includes symlink, root scope,
        // parent stability, active app check, whitelist, and protected DB/backup inspection).
        when (
            val rootVerdict = FileTargetSafetyValidator.validateFileTarget(
                target = target,
                allowedRoots = allowedRoots,
                latestWhitelist = latestWhitelist,
                isAppPackageProtectedOrActive = isAppPackageProtectedOrActive,
            )
        ) {
            is GuardVerdict.Missing -> {
                return RecursiveDeleteReport(
                    rootDeleted = false,
                    deletedFilesCount = 0,
                    deletedDirsCount = 0,
                    skippedCount = 1,
                    failedCount = 0,
                    blockedBySafetyCount = 0,
                    bytesDeleted = 0L,
                )
            }

            is GuardVerdict.Blocked -> {
                return RecursiveDeleteReport(
                    rootDeleted = false,
                    deletedFilesCount = 0,
                    deletedDirsCount = 0,
                    skippedCount = 1,
                    failedCount = 0,
                    blockedBySafetyCount = 1,
                    bytesDeleted = 0L,
                    abortedDueToSafety = true,
                    abortReason = rootVerdict.detail,
                )
            }

            is GuardVerdict.Allowed -> Unit
        }

        if (!Files.isDirectory(rootPath, LinkOption.NOFOLLOW_LINKS)) {
            return RecursiveDeleteReport(
                rootDeleted = false,
                deletedFilesCount = 0,
                deletedDirsCount = 0,
                skippedCount = 0,
                failedCount = 1,
                blockedBySafetyCount = 1,
                bytesDeleted = 0L,
                abortedDueToSafety = true,
                abortReason = "Target bukan direktori reguler",
            )
        }

        val initialRootCanonical = runCatching { rootFile.canonicalFile }.getOrNull()
            ?: return failAborted("Gagal menyelesaikan canonical path direktori target")
        val initialParentCanonical = runCatching { rootFile.parentFile?.canonicalPath }.getOrNull()
            ?: return failAborted("Direktori induk tidak dapat diverifikasi")
        val expectedParentCanonical = target.expectedParentPath
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { File(it).canonicalPath }.getOrNull() }
            ?: initialParentCanonical

        if (initialParentCanonical != expectedParentCanonical) {
            return failAborted("Direktori induk berubah sebelum penghapusan dimulai")
        }

        val effectiveRoots = buildList {
            target.allowedRootPath?.takeIf { it.isNotBlank() }?.let { add(File(it)) }
            if (isEmpty()) addAll(allowedRoots)
        }.mapNotNull { runCatching { it.canonicalFile }.getOrNull() }

        if (effectiveRoots.isEmpty()) {
            return failAborted("Tidak ada root cakupan yang valid")
        }

        val state = MutableState()

        val rootSafeToDelete = if (target.allowRecursiveDirectory) {
            // Deterministic pre-scan pass: inspect entire subtree for protected databases, backups,
            // symlinks, or whitelisted items BEFORE deleting even a single file (NTFS & ext4 safe).
            val preScanBlockReason = preScanDirectorySafety(
                dir = rootFile,
                initialRootCanonical = initialRootCanonical,
                effectiveRoots = effectiveRoots,
                latestWhitelist = latestWhitelist,
                isAppPackageProtectedOrActive = isAppPackageProtectedOrActive,
                depth = 0,
            )
            if (preScanBlockReason != null) {
                state.blockedBySafetyCount++
                state.skippedCount++
                state.aborted = true
                state.abortReason = preScanBlockReason
                false
            } else {
                walkAndDeleteDirectory(
                    dir = rootFile,
                    expectedParentCanonicalPath = expectedParentCanonical,
                    rootFile = rootFile,
                    rootExpectedParentCanonicalPath = expectedParentCanonical,
                    initialRootCanonical = initialRootCanonical,
                    effectiveRoots = effectiveRoots,
                    latestWhitelist = latestWhitelist,
                    isAppPackageProtectedOrActive = isAppPackageProtectedOrActive,
                    fileDeleter = fileDeleter,
                    onBeforeChildProcess = onBeforeChildProcess,
                    depth = 0,
                    state = state,
                )
            }
        } else {
            // Non-recursive mode: only remove if verified strictly empty.
            val children = rootFile.listFiles()
            if (children == null) {
                state.failedCount++
                false
            } else if (children.isNotEmpty()) {
                state.skippedCount++
                false
            } else {
                verifyParentAndRootStable(rootFile, expectedParentCanonical, initialRootCanonical)
            }
        }

        var rootDeleted = false
        if (rootSafeToDelete && !state.aborted && state.failedCount == 0 && state.blockedBySafetyCount == 0) {
            if (!verifyParentAndRootStable(rootFile, expectedParentCanonical, initialRootCanonical)) {
                state.blockedBySafetyCount++
                state.aborted = true
                state.abortReason = "Direktori induk berubah tepat sebelum menghapus folder utama"
            } else {
                val remaining = rootFile.listFiles()
                if (remaining != null && remaining.isEmpty()) {
                    val removed = runCatching { fileDeleter(rootFile) }.getOrDefault(false) &&
                        !Files.exists(rootFile.toPath(), LinkOption.NOFOLLOW_LINKS)
                    if (removed) {
                        rootDeleted = true
                        state.deletedDirsCount++
                    } else {
                        state.failedCount++
                    }
                } else {
                    // Folder still contains entries or cannot be listed -> NEVER claim deleted.
                    state.failedCount++
                }
            }
        } else if (!rootSafeToDelete && state.failedCount == 0 && state.blockedBySafetyCount == 0 && state.skippedCount == 0) {
            state.failedCount++
        }

        // Final ground-truth existence verification
        if (rootDeleted && Files.exists(rootFile.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            rootDeleted = false
            state.failedCount++
        }

        return RecursiveDeleteReport(
            rootDeleted = rootDeleted,
            deletedFilesCount = state.deletedFilesCount,
            deletedDirsCount = state.deletedDirsCount,
            skippedCount = state.skippedCount,
            failedCount = state.failedCount,
            blockedBySafetyCount = state.blockedBySafetyCount,
            bytesDeleted = state.bytesDeleted,
            abortedDueToSafety = state.aborted,
            abortReason = state.abortReason,
        )
    }

    private fun preScanDirectorySafety(
        dir: File,
        initialRootCanonical: File,
        effectiveRoots: List<File>,
        latestWhitelist: Set<String>,
        isAppPackageProtectedOrActive: (String) -> Boolean,
        depth: Int,
    ): String? {
        if (depth > MAX_RECURSION_DEPTH) return "Kedalaman direktori melebihi batas aman"
        val dirPath = dir.toPath()
        if (Files.isSymbolicLink(dirPath)) return "Subdirektori adalah symbolic link"
        val dirCanonical = runCatching { dir.canonicalFile }.getOrNull()
            ?: return "Canonical path subdirektori tidak dapat diverifikasi"

        val inAllowedRoot = effectiveRoots.any { root ->
            FileTargetSafetyValidator.isWithinRootBoundary(dirCanonical.path, root.path)
        }
        val inTargetTree = dirCanonical.path == initialRootCanonical.path ||
            FileTargetSafetyValidator.isWithinRootBoundary(dirCanonical.path, initialRootCanonical.path)
        if (!inAllowedRoot || !inTargetTree) return "Subdirektori keluar dari batas root yang diizinkan"

        if (
            ChatDatabaseSafetyPolicy.isProtectedDirectoryName(dir.name) ||
            ChatDatabaseSafetyPolicy.isProtectedChatOrDatabase(dirCanonical.path, dir.name)
        ) {
            return "Direktori berisi database/backup chat terlindungi"
        }
        if (WhitelistMatcher.isWhitelisted(dirCanonical.path, latestWhitelist)) {
            return "Direktori termasuk dalam Whitelist"
        }

        val children = dir.listFiles() ?: return "Isi direktori tidak dapat dibaca untuk verifikasi keamanan"
        for (child in children) {
            val childPath = child.toPath()
            if (!Files.exists(childPath, LinkOption.NOFOLLOW_LINKS)) continue
            if (Files.isSymbolicLink(childPath)) return "Folder berisi symbolic link terlindungi"

            val childTarget = DeletionTarget.FileTarget(
                absolutePath = child.absolutePath,
                expectedBytes = 0L,
                expectedName = child.name,
                expectedParentPath = dirCanonical.path,
                allowedRootPath = initialRootCanonical.path,
                allowRecursiveDirectory = true,
            )
            when (
                val verdict = FileTargetSafetyValidator.validateFileTarget(
                    target = childTarget,
                    allowedRoots = listOf(initialRootCanonical),
                    latestWhitelist = latestWhitelist,
                    isAppPackageProtectedOrActive = isAppPackageProtectedOrActive,
                )
            ) {
                is GuardVerdict.Blocked -> return verdict.detail
                is GuardVerdict.Missing -> continue
                is GuardVerdict.Allowed -> Unit
            }

            if (Files.isDirectory(childPath, LinkOption.NOFOLLOW_LINKS)) {
                val subReason = preScanDirectorySafety(
                    dir = child,
                    initialRootCanonical = initialRootCanonical,
                    effectiveRoots = effectiveRoots,
                    latestWhitelist = latestWhitelist,
                    isAppPackageProtectedOrActive = isAppPackageProtectedOrActive,
                    depth = depth + 1,
                )
                if (subReason != null) return subReason
            }
        }
        return null
    }

    private fun walkAndDeleteDirectory(
        dir: File,
        expectedParentCanonicalPath: String,
        rootFile: File,
        rootExpectedParentCanonicalPath: String,
        initialRootCanonical: File,
        effectiveRoots: List<File>,
        latestWhitelist: Set<String>,
        isAppPackageProtectedOrActive: (String) -> Boolean,
        fileDeleter: (File) -> Boolean,
        onBeforeChildProcess: (File) -> Unit,
        depth: Int,
        state: MutableState,
    ): Boolean {
        if (state.aborted) return false
        if (depth > MAX_RECURSION_DEPTH) {
            state.blockedBySafetyCount++
            state.aborted = true
            state.abortReason = "Kedalaman direktori melebihi batas aman"
            return false
        }

        if (!verifyParentAndRootStable(rootFile, rootExpectedParentCanonicalPath, initialRootCanonical)) {
            state.blockedBySafetyCount++
            state.aborted = true
            state.abortReason = "Direktori induk berubah saat penghapusan berlangsung"
            return false
        }

        val dirPath = dir.toPath()
        if (Files.isSymbolicLink(dirPath)) {
            state.blockedBySafetyCount++
            state.aborted = true
            state.abortReason = "Subdirektori adalah symbolic link"
            return false
        }

        val dirCanonical = runCatching { dir.canonicalFile }.getOrNull()
        val actualParentCanonical = runCatching { dir.parentFile?.canonicalPath }.getOrNull()
        if (dirCanonical == null || actualParentCanonical != expectedParentCanonicalPath) {
            state.blockedBySafetyCount++
            state.aborted = true
            state.abortReason = "Parent subdirektori tidak stabil"
            return false
        }

        // Ensure directory remains within allowed root and (if nested) within initialRootCanonical
        val inAllowedRoot = effectiveRoots.any { root ->
            FileTargetSafetyValidator.isWithinRootBoundary(dirCanonical.path, root.path)
        }
        val inTargetTree = dirCanonical.path == initialRootCanonical.path ||
            FileTargetSafetyValidator.isWithinRootBoundary(dirCanonical.path, initialRootCanonical.path)
        if (!inAllowedRoot || !inTargetTree) {
            state.blockedBySafetyCount++
            state.aborted = true
            state.abortReason = "Subdirektori keluar dari batas root yang diizinkan"
            return false
        }

        if (
            ChatDatabaseSafetyPolicy.isProtectedDirectoryName(dir.name) ||
            ChatDatabaseSafetyPolicy.isProtectedChatOrDatabase(dirCanonical.path, dir.name) ||
            WhitelistMatcher.isWhitelisted(dirCanonical.path, latestWhitelist)
        ) {
            state.blockedBySafetyCount++
            state.skippedCount++
            return false
        }

        val children = dir.listFiles()
        if (children == null) {
            state.failedCount++
            return false
        }

        var allChildrenCleared = true
        for (child in children) {
            if (state.aborted) {
                allChildrenCleared = false
                break
            }

            // Allow test hooks to simulate mid-operation mutations (e.g., parent directory swap)
            onBeforeChildProcess(child)

            if (!verifyParentAndRootStable(rootFile, rootExpectedParentCanonicalPath, initialRootCanonical)) {
                state.blockedBySafetyCount++
                state.aborted = true
                state.abortReason = "Direktori induk berubah saat memproses anak direktori"
                allChildrenCleared = false
                break
            }

            val childPath = child.toPath()
            if (!Files.exists(childPath, LinkOption.NOFOLLOW_LINKS)) {
                state.skippedCount++
                continue
            }

            if (Files.isSymbolicLink(childPath)) {
                state.blockedBySafetyCount++
                state.skippedCount++
                allChildrenCleared = false
                continue
            }

            val childTarget = DeletionTarget.FileTarget(
                absolutePath = child.absolutePath,
                expectedBytes = 0L,
                expectedName = child.name,
                expectedParentPath = dirCanonical.path,
                allowedRootPath = initialRootCanonical.path,
                allowRecursiveDirectory = true,
            )

            val childVerdict = FileTargetSafetyValidator.validateFileTarget(
                target = childTarget,
                allowedRoots = listOf(initialRootCanonical),
                latestWhitelist = latestWhitelist,
                isAppPackageProtectedOrActive = isAppPackageProtectedOrActive,
            )

            when (childVerdict) {
                is GuardVerdict.Missing -> {
                    state.skippedCount++
                    continue
                }

                is GuardVerdict.Blocked -> {
                    state.blockedBySafetyCount++
                    state.skippedCount++
                    allChildrenCleared = false
                    continue
                }

                is GuardVerdict.Allowed -> Unit
            }

            if (Files.isDirectory(childPath, LinkOption.NOFOLLOW_LINKS)) {
                val subCleared = walkAndDeleteDirectory(
                    dir = child,
                    expectedParentCanonicalPath = dirCanonical.path,
                    rootFile = rootFile,
                    rootExpectedParentCanonicalPath = rootExpectedParentCanonicalPath,
                    initialRootCanonical = initialRootCanonical,
                    effectiveRoots = effectiveRoots,
                    latestWhitelist = latestWhitelist,
                    isAppPackageProtectedOrActive = isAppPackageProtectedOrActive,
                    fileDeleter = fileDeleter,
                    onBeforeChildProcess = onBeforeChildProcess,
                    depth = depth + 1,
                    state = state,
                )
                if (!subCleared || state.aborted) {
                    allChildrenCleared = false
                    continue
                }
                val subRemaining = child.listFiles()
                if (subRemaining == null || subRemaining.isNotEmpty()) {
                    state.failedCount++
                    allChildrenCleared = false
                    continue
                }
                val removedSubDir = runCatching { fileDeleter(child) }.getOrDefault(false) &&
                    !Files.exists(childPath, LinkOption.NOFOLLOW_LINKS)
                if (removedSubDir) {
                    state.deletedDirsCount++
                } else {
                    state.failedCount++
                    allChildrenCleared = false
                }
            } else if (Files.isRegularFile(childPath, LinkOption.NOFOLLOW_LINKS)) {
                val length = child.length().coerceAtLeast(0L)
                val removedFile = runCatching { fileDeleter(child) }.getOrDefault(false) &&
                    !Files.exists(childPath, LinkOption.NOFOLLOW_LINKS)
                if (removedFile) {
                    state.deletedFilesCount++
                    state.bytesDeleted += length
                } else {
                    state.failedCount++
                    allChildrenCleared = false
                }
            } else {
                state.blockedBySafetyCount++
                allChildrenCleared = false
            }
        }

        return allChildrenCleared && !state.aborted
    }

    private fun verifyParentAndRootStable(
        rootFile: File,
        expectedParentCanonicalPath: String,
        initialRootCanonical: File,
    ): Boolean {
        val rootPath = rootFile.toPath()
        if (!Files.exists(rootPath, LinkOption.NOFOLLOW_LINKS)) return false
        if (Files.isSymbolicLink(rootPath)) return false

        val parentFile = rootFile.parentFile ?: return false
        val parentPath = parentFile.toPath()
        if (!Files.exists(parentPath, LinkOption.NOFOLLOW_LINKS)) return false
        if (Files.isSymbolicLink(parentPath)) return false

        val currentParentCanonical = runCatching { parentFile.canonicalPath }.getOrNull() ?: return false
        if (currentParentCanonical != expectedParentCanonicalPath) return false

        val currentRootCanonical = runCatching { rootFile.canonicalPath }.getOrNull() ?: return false
        return currentRootCanonical == initialRootCanonical.path
    }

    private fun failAborted(reason: String): RecursiveDeleteReport = RecursiveDeleteReport(
        rootDeleted = false,
        deletedFilesCount = 0,
        deletedDirsCount = 0,
        skippedCount = 0,
        failedCount = 0,
        blockedBySafetyCount = 1,
        bytesDeleted = 0L,
        abortedDueToSafety = true,
        abortReason = reason,
    )

    private class MutableState {
        var deletedFilesCount: Int = 0
        var deletedDirsCount: Int = 0
        var skippedCount: Int = 0
        var failedCount: Int = 0
        var blockedBySafetyCount: Int = 0
        var bytesDeleted: Long = 0L
        var aborted: Boolean = false
        var abortReason: String? = null
    }
}
