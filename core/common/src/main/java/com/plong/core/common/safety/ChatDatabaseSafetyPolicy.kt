package com.plong.core.common.safety

/**
 * Centralized, non-overridable safety rules protecting WhatsApp & Telegram chat databases,
 * backups, encrypted crypt files, and messaging app root directories.
 */
object ChatDatabaseSafetyPolicy {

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

    private val PROTECTED_MESSAGING_PACKAGES = setOf(
        "com.whatsapp",
        "com.whatsapp.w4b",
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "org.telegram.plus",
        "org.thunderdog.challegram",
    )

    private val PROTECTED_MESSAGING_PACKAGE_PREFIXES = setOf(
        "com.whatsapp",
        "org.telegram.",
    )

    fun isProtectedMessagingPackage(packageName: String?): Boolean {
        val normalized = packageName?.trim()?.lowercase().orEmpty()
        if (normalized.isEmpty()) return false
        if (normalized in PROTECTED_MESSAGING_PACKAGES) return true
        return PROTECTED_MESSAGING_PACKAGE_PREFIXES.any { prefix ->
            normalized == prefix || normalized.startsWith(prefix)
        }
    }

    /**
     * Returns true if [pathOrUri] points directly to a WhatsApp or Telegram app root directory
     * (such as `Android/media/com.whatsapp` or `Android/media/org.telegram.messenger`) which
     * must NEVER be offered as a residual deletion target.
     */
    fun isProtectedMessagingAppRoot(pathOrUri: String, folderName: String? = null): Boolean {
        val decoded = decodePercentEscapes(pathOrUri).replace('\\', '/').trim().trimEnd('/').lowercase()
        val lastSegment = (folderName ?: decoded.substringAfterLast('/').substringAfterLast(':')).trim().lowercase()
        if (isProtectedMessagingPackage(lastSegment)) return true
        if (
            decoded.endsWith("/whatsapp") ||
            decoded.endsWith("/whatsapp business") ||
            decoded.endsWith("/telegram")
        ) {
            return true
        }
        return false
    }

    fun isProtectedChatOrDatabase(
        pathOrUri: String,
        fileName: String? = null,
    ): Boolean {
        val decodedPath = decodePercentEscapes(pathOrUri).lowercase()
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

    fun isProtectedDirectoryName(directoryName: String?): Boolean {
        val normalized = directoryName?.trim()?.lowercase().orEmpty()
        if (normalized.isEmpty()) return false
        return normalized in PROTECTED_PATH_SEGMENTS || isProtectedMessagingPackage(normalized)
    }

    private fun extractFileName(path: String): String {
        val slashIndex = path.lastIndexOf('/')
        val colonIndex = path.lastIndexOf(':')
        val cut = maxOf(slashIndex, colonIndex)
        return if (cut >= 0 && cut < path.lastIndex) path.substring(cut + 1) else path
    }

    fun decodePercentEscapes(input: String): String {
        var result = input
        repeat(2) {
            result = result
                .replace("%2F", "/", ignoreCase = true)
                .replace("%3A", ":", ignoreCase = true)
                .replace("%20", " ", ignoreCase = true)
                .replace("%25", "%", ignoreCase = true)
        }
        return result
    }
}
