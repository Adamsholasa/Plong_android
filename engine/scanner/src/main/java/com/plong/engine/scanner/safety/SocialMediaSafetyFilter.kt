package com.plong.engine.scanner.safety

import com.plong.core.common.safety.ChatDatabaseSafetyPolicy
import com.plong.core.common.safety.WhitelistMatcher

/**
 * Hardcoded, non-overridable safety guard enforced inside the scanner engine layer (FR-11, Principle #2).
 *
 * Delegates core database/backup protection to [ChatDatabaseSafetyPolicy] and segment-boundary
 * whitelist matching to [WhitelistMatcher].
 */
object SocialMediaSafetyFilter {

    private val QUICK_CLEAN_SAFE_EXTENSIONS = setOf(
        ".tmp",
        ".temp",
        ".log",
        ".apk",
    )

    fun isProtectedChatOrDatabase(
        pathOrUri: String,
        fileName: String? = null,
    ): Boolean = ChatDatabaseSafetyPolicy.isProtectedChatOrDatabase(pathOrUri, fileName)

    fun isProtectedMessagingPackage(packageName: String?): Boolean =
        ChatDatabaseSafetyPolicy.isProtectedMessagingPackage(packageName)

    fun isProtectedMessagingAppRoot(pathOrUri: String, folderName: String? = null): Boolean =
        ChatDatabaseSafetyPolicy.isProtectedMessagingAppRoot(pathOrUri, folderName)

    fun isSafeForSocialMediaCleanup(
        pathOrUri: String,
        fileName: String? = null,
    ): Boolean = !isProtectedChatOrDatabase(pathOrUri = pathOrUri, fileName = fileName)

    fun isProtectedDirectoryName(directoryName: String?): Boolean =
        ChatDatabaseSafetyPolicy.isProtectedDirectoryName(directoryName)

    fun isSafeQuickCleanCandidate(
        pathOrUri: String,
        fileName: String,
    ): Boolean {
        if (isProtectedChatOrDatabase(pathOrUri = pathOrUri, fileName = fileName)) {
            return false
        }
        val normalizedPath = ChatDatabaseSafetyPolicy.decodePercentEscapes(pathOrUri)
            .lowercase()
            .replace('\\', '/')
        val normalizedName = fileName.trim().lowercase()

        val isThumbnailCache = normalizedName.startsWith(".thumbdata") ||
            normalizedPath.contains("/.thumbnails/")
        if (isThumbnailCache) return true

        // Never auto-target normal user media inside DCIM or Pictures.
        if (normalizedPath.contains("/dcim/") && !normalizedName.endsWith(".tmp") && !normalizedName.endsWith(".log")) {
            return false
        }

        return QUICK_CLEAN_SAFE_EXTENSIONS.any { ext -> normalizedName.endsWith(ext) }
    }

    fun isWhitelisted(
        pathOrUri: String,
        whitelistUris: Set<String>,
        secondaryPath: String? = null,
    ): Boolean = WhitelistMatcher.isWhitelisted(
        targetPathOrUri = pathOrUri,
        whitelistEntries = whitelistUris,
        targetSecondaryPath = secondaryPath,
    )
}
