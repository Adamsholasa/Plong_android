package com.plong.core.common.safety

/**
 * Segment-boundary whitelist matcher supporting SAF tree/document URIs, MediaStore URIs,
 * MediaStore relative paths, absolute `/storage/emulated/0/...` paths, encoded URIs,
 * parent folders, and subfolders without raw `startsWith` false-positives (e.g. `Doc` vs `Documents`).
 */
object WhitelistMatcher {

    private val EXTERNAL_STORAGE_PREFIXES = listOf(
        "/storage/emulated/0/",
        "/storage/self/primary/",
        "/sdcard/",
    )

    /**
     * Returns true if [targetPathOrUri] (or optional [targetSecondaryPath]) is protected by
     * any entry in [whitelistEntries].
     */
    fun isWhitelisted(
        targetPathOrUri: String?,
        whitelistEntries: Set<String>,
        targetSecondaryPath: String? = null,
    ): Boolean {
        if (whitelistEntries.isEmpty()) return false
        val candidates = listOfNotNull(targetPathOrUri, targetSecondaryPath)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (candidates.isEmpty()) return false

        val normalizedTargets = candidates.map(::normalizeReference)

        return whitelistEntries.any { rawEntry ->
            val trimmedEntry = rawEntry.trim()
            if (trimmedEntry.isEmpty()) return@any false
            val entryRef = normalizeReference(trimmedEntry)
            normalizedTargets.any { targetRef -> matches(targetRef, entryRef) }
        }
    }

    internal data class NormalizedRef(
        val rawLower: String,
        val relativeSegments: List<String>?,
    )

    internal fun normalizeReference(raw: String): NormalizedRef {
        val decoded = ChatDatabaseSafetyPolicy.decodePercentEscapes(raw)
            .replace('\\', '/')
            .trim()
        val lower = decoded.lowercase().trimEnd('/')

        val relative = extractRelativePath(decoded)
        val segments = relative
            ?.split('/')
            ?.map { it.trim().lowercase() }
            ?.filter { it.isNotEmpty() && it != "." }
            ?.takeIf { it.isNotEmpty() }

        return NormalizedRef(
            rawLower = lower,
            relativeSegments = segments,
        )
    }

    private fun matches(target: NormalizedRef, whitelistEntry: NormalizedRef): Boolean {
        // 1. Exact raw URI / path match
        if (target.rawLower == whitelistEntry.rawLower) return true

        // 2. Segment-boundary match on normalized relative storage paths
        val targetSegs = target.relativeSegments
        val entrySegs = whitelistEntry.relativeSegments
        if (targetSegs != null && entrySegs != null) {
            if (hasSegmentPrefix(targetSegs, entrySegs)) return true
        }

        // 3. Fallback raw URI segment-boundary prefix match (only when both are URIs without relative path)
        if (targetSegs == null && entrySegs == null && whitelistEntry.rawLower.isNotEmpty()) {
            if (target.rawLower.startsWith("${whitelistEntry.rawLower}/")) return true
        }

        return false
    }

    private fun hasSegmentPrefix(target: List<String>, prefix: List<String>): Boolean {
        if (prefix.isEmpty() || target.size < prefix.size) return false
        for (i in prefix.indices) {
            if (target[i] != prefix[i]) return false
        }
        return true
    }

    /**
     * Extracts normalized relative storage path (e.g. `Documents/Kerja/file.pdf`) from:
     * - SAF tree/document URIs: `content://com.android.externalstorage.documents/tree/primary:Documents/Kerja/document/primary:Documents/Kerja/sub/a.pdf`
     * - SAF tree URIs: `content://com.android.externalstorage.documents/tree/primary:Documents/Kerja`
     * - Absolute paths: `/storage/emulated/0/Documents/Kerja/a.pdf`
     * - MediaStore relative paths: `Documents/Kerja/a.pdf`
     * Returns null for opaque URIs without path segments (e.g. `content://media/external/file/42`).
     */
    internal fun extractRelativePath(decodedInput: String): String? {
        val trimmed = decodedInput.trim()
        if (trimmed.isEmpty()) return null

        val lower = trimmed.lowercase()

        // Opaque MediaStore content URI without relative path
        if (lower.startsWith("content://media/")) {
            return null
        }

        // SAF externalstorage document/tree URI — prefer `/document/<vol>:<path>` if present, else `/tree/<vol>:<path>`
        if (lower.startsWith("content://")) {
            val docMarker = "/document/"
            val treeMarker = "/tree/"
            val tail = when {
                lower.contains(docMarker) -> trimmed.substring(lower.indexOf(docMarker) + docMarker.length)
                lower.contains(treeMarker) -> trimmed.substring(lower.indexOf(treeMarker) + treeMarker.length)
                else -> return null
            }
            val colonIdx = tail.indexOf(':')
            if (colonIdx < 0) return null
            val pathAfterVolume = tail.substring(colonIdx + 1).trim('/')
            return pathAfterVolume.takeIf { it.isNotEmpty() }
        }

        // Absolute external storage paths
        for (prefix in EXTERNAL_STORAGE_PREFIXES) {
            if (lower.startsWith(prefix)) {
                return trimmed.substring(prefix.length).trim('/').takeIf { it.isNotEmpty() }
            }
        }

        // Direct relative path (e.g., MediaStore RELATIVE_PATH + DISPLAY_NAME: `Documents/Kerja/report.pdf`)
        if (!trimmed.startsWith("/")) {
            return trimmed.trim('/').takeIf { it.isNotEmpty() }
        }

        // Other absolute paths (e.g., unit test temp dirs) — keep segments intact
        return trimmed.trim('/').takeIf { it.isNotEmpty() }
    }
}
