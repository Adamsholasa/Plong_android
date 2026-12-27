package com.plong.engine.scanner.quarantine

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import kotlin.math.ceil

/**
 * Pure JVM-testable safety and naming rules for local quarantine storage (`filesDir/plong_quarantine/`).
 */
object QuarantinePolicy {

    const val QUARANTINE_DIR_NAME = "plong_quarantine"
    const val FREE_SPACE_SAFETY_MARGIN_BYTES: Long = 16L * 1024L * 1024L // 16 MB buffer
    const val MILLIS_PER_DAY: Long = 24L * 60L * 60L * 1_000L

    fun requiredAvailableBytes(fileSizeBytes: Long): Long {
        val safeSize = fileSizeBytes.coerceAtLeast(0L)
        return safeSize + FREE_SPACE_SAFETY_MARGIN_BYTES
    }

    /**
     * Fail-closed storage check: requires strictly more available space than `sizeBytes + 16 MB`.
     */
    fun hasSufficientSpace(
        availableBytes: Long,
        fileSizeBytes: Long,
    ): Boolean {
        if (fileSizeBytes < 0L || availableBytes <= 0L) return false
        return availableBytes > requiredAvailableBytes(fileSizeBytes)
    }

    fun computeExpiresAtMs(
        quarantinedAtMs: Long,
        retentionDays: Int,
    ): Long {
        val safeDays = retentionDays.coerceAtLeast(1)
        return quarantinedAtMs + (safeDays * MILLIS_PER_DAY)
    }

    fun computeRemainingDays(
        expiresAtMs: Long,
        nowMs: Long,
    ): Int {
        val remainingMs = expiresAtMs - nowMs
        if (remainingMs <= 0L) return 0
        return ceil(remainingMs.toDouble() / MILLIS_PER_DAY.toDouble()).toInt()
    }

    /**
     * Strictly validates that [relativeFileName] is a single plain filename (no `/`, `\`, `..`,
     * null byte) AND that the resolved path resides strictly inside [quarantineRoot]'s canonical
     * directory boundary and is NOT a symbolic link.
     */
    fun resolveSafeQuarantineFile(
        quarantineRoot: File,
        relativeFileName: String,
    ): File? {
        val trimmed = relativeFileName.trim()
        if (trimmed.isEmpty() || trimmed == "." || trimmed == "..") return null
        if (trimmed.contains('/') || trimmed.contains('\\') || trimmed.contains('\u0000')) return null
        if (trimmed.contains("..")) return null

        val rootCanonical = runCatching { quarantineRoot.canonicalFile }.getOrNull() ?: return null
        if (Files.isSymbolicLink(rootCanonical.toPath())) return null

        val candidate = File(rootCanonical, trimmed)
        val candidatePath = candidate.toPath()
        if (Files.exists(candidatePath, LinkOption.NOFOLLOW_LINKS) && Files.isSymbolicLink(candidatePath)) {
            return null
        }

        val candidateCanonical = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
        val rootPrefix = rootCanonical.path.trimEnd(File.separatorChar) + File.separatorChar
        if (!candidateCanonical.path.startsWith(rootPrefix)) return null

        return candidateCanonical
    }

    /**
     * Deletes a file inside [quarantineRoot] strictly after canonical-boundary and symlink checks.
     */
    fun safeDeleteQuarantineFile(
        quarantineRoot: File,
        relativeFileName: String,
    ): Boolean {
        val resolved = resolveSafeQuarantineFile(quarantineRoot, relativeFileName) ?: return false
        val path = resolved.toPath()
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return true
        if (Files.isSymbolicLink(path) || Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) return false
        return runCatching {
            Files.deleteIfExists(path)
            !Files.exists(path, LinkOption.NOFOLLOW_LINKS)
        }.getOrDefault(false)
    }

    /**
     * Generates a collision-free display filename by appending ` (1)`, ` (2)`, etc. before the
     * extension when [desiredName] already exists in [existingNames].
     */
    fun resolveNonCollidingFileName(
        desiredName: String,
        existingNames: Set<String>,
    ): String {
        val cleanDesired = desiredName.trim().ifEmpty { "file_plong" }
        val normalizedExisting = existingNames.map { it.lowercase() }.toSet()
        if (cleanDesired.lowercase() !in normalizedExisting) return cleanDesired

        val dotIndex = cleanDesired.lastIndexOf('.')
        val (baseName, extension) = if (dotIndex > 0 && dotIndex < cleanDesired.length - 1) {
            cleanDesired.substring(0, dotIndex) to cleanDesired.substring(dotIndex)
        } else {
            cleanDesired to ""
        }

        var counter = 1
        while (counter <= 10_000) {
            val candidate = "$baseName ($counter)$extension"
            if (candidate.lowercase() !in normalizedExisting) {
                return candidate
            }
            counter++
        }
        return "${baseName}_${System.currentTimeMillis()}$extension"
    }
}
