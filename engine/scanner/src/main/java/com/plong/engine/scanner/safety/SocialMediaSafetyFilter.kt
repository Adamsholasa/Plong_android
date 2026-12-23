package com.plong.engine.scanner.safety

/**
 * Hardcoded, non-overridable safety guard enforced inside the scanner engine layer (FR-11, Principle #2).
 *
 * Chat databases and backup folders from WhatsApp and Telegram are NEVER returned to UI state
 * and are ALWAYS rejected again prior to deletion.
 */
object SocialMediaSafetyFilter {

    private val PROTECTED_PATH_SEGMENTS = setOf(
        "databases",
        "database",
        "backups",
        "backup",
        ".shared",
        "telegram databases",
    )

    private val PROTECTED_FILE_PREFIXES = setOf(
        "msgstore",
        "wa.db",
        "chatsettings",
        "axolotl",
        "commerce",
        "companion",
        "stickers.db",
        "cache4.db",
        "tgnet",
        "userconfing",
    )

    private val PROTECTED_EXTENSIONS = setOf(
        ".db",
        ".db-wal",
        ".db-shm",
        ".db-journal",
        ".sqlite",
        ".sqlite3",
        ".bak",
        ".key",
    )

    private val CRYPT_REGEX = Regex(""".*\.crypt\d*$""", RegexOption.IGNORE_CASE)

    private val QUICK_CLEAN_SAFE_EXTENSIONS = setOf(
        ".tmp",
        ".temp",
        ".log",
        ".apk",
    )

    /**
     * Returns true if the given path, URI, or filename belongs to a WhatsApp/Telegram
     * chat database, backup directory, or encrypted database artifact.
     */
    fun isProtectedChatOrDatabase(
        pathOrUri: String,
        fileName: String? = null,
    ): Boolean {
        val decodedPath = decodeBasicPercentEscapes(pathOrUri).lowercase()
        val normalizedName = (fileName ?: extractFileName(decodedPath)).trim().lowercase()

        val pathSegments = decodedPath
            .replace('\\', '/')
            .split('/', ':')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (pathSegments.any { segment -> segment in PROTECTED_PATH_SEGMENTS }) {
            return true
        }

        if (normalizedName.isEmpty()) return false

        if (PROTECTED_FILE_PREFIXES.any { prefix -> normalizedName.startsWith(prefix) }) {
            return true
        }

        if (PROTECTED_EXTENSIONS.any { ext -> normalizedName.endsWith(ext) }) {
            return true
        }

        if (CRYPT_REGEX.matches(normalizedName)) {
            return true
        }

        return false
    }

    /**
     * Returns true ONLY when the file/folder is safe to expose or delete in Social Media Cleaner.
     */
    fun isSafeForSocialMediaCleanup(
        pathOrUri: String,
        fileName: String? = null,
    ): Boolean = !isProtectedChatOrDatabase(pathOrUri = pathOrUri, fileName = fileName)

    /**
     * Returns true if the directory name itself should be skipped during recursive traversal.
     */
    fun isProtectedDirectoryName(directoryName: String?): Boolean {
        val normalized = directoryName?.trim()?.lowercase().orEmpty()
        if (normalized.isEmpty()) return false
        return normalized in PROTECTED_PATH_SEGMENTS
    }

    /**
     * Returns true ONLY for safe Quick Clean candidates (temp, log, thumbnail cache, leftover APK),
     * strictly excluding personal camera photos (DCIM) and chat databases.
     */
    fun isSafeQuickCleanCandidate(
        pathOrUri: String,
        fileName: String,
    ): Boolean {
        if (isProtectedChatOrDatabase(pathOrUri = pathOrUri, fileName = fileName)) {
            return false
        }
        val normalizedPath = decodeBasicPercentEscapes(pathOrUri).lowercase().replace('\\', '/')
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

    /**
     * Checks whether a path or URI is protected by user-configured whitelist entries.
     */
    fun isWhitelisted(
        pathOrUri: String,
        whitelistUris: Set<String>,
    ): Boolean {
        if (whitelistUris.isEmpty()) return false
        val normalizedTarget = decodeBasicPercentEscapes(pathOrUri).lowercase()
        return whitelistUris.any { rawEntry ->
            val normalizedEntry = decodeBasicPercentEscapes(rawEntry).trim().lowercase()
            normalizedEntry.isNotEmpty() &&
                (normalizedTarget == normalizedEntry || normalizedTarget.startsWith(normalizedEntry))
        }
    }

    private fun extractFileName(path: String): String {
        val slashIndex = path.lastIndexOf('/')
        val colonIndex = path.lastIndexOf(':')
        val cut = maxOf(slashIndex, colonIndex)
        return if (cut >= 0 && cut < path.lastIndex) path.substring(cut + 1) else path
    }

    private fun decodeBasicPercentEscapes(input: String): String =
        input
            .replace("%2F", "/", ignoreCase = true)
            .replace("%3A", ":", ignoreCase = true)
            .replace("%20", " ", ignoreCase = true)
}
