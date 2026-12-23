package com.plong.engine.privilege.safety

/**
 * Pure JVM-testable classifier for content URIs distinguishing SAF documents,
 * MediaStore media collections (Images, Video, Audio) supported by
 * `MediaStore.createDeleteRequest`, and non-media MediaStore Files URIs.
 */
object MediaStoreUriClassifier {

    enum class UriKind {
        SAF_DOCUMENT,
        MEDIA_IMAGE,
        MEDIA_VIDEO,
        MEDIA_AUDIO,
        NON_MEDIA_FILE,
        UNKNOWN,
    }

    private val IMAGE_EXTENSIONS = setOf(
        ".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp", ".heic", ".heif", ".avif",
    )
    private val VIDEO_EXTENSIONS = setOf(
        ".mp4", ".mkv", ".webm", ".3gp", ".mov", ".avi", ".m4v", ".ts",
    )
    private val AUDIO_EXTENSIONS = setOf(
        ".mp3", ".m4a", ".aac", ".ogg", ".opus", ".wav", ".flac", ".amr", ".3ga",
    )
    private val NON_MEDIA_EXTENSIONS = setOf(
        ".apk", ".tmp", ".temp", ".log", ".pdf", ".doc", ".docx", ".xls", ".xlsx",
        ".ppt", ".pptx", ".txt", ".zip", ".rar", ".7z", ".tar", ".gz", ".json", ".xml",
    )

    private val FILES_URI_REGEX = Regex(
        pattern = """^(content://media/[^/]+)/file/(\d+)$""",
        option = RegexOption.IGNORE_CASE,
    )

    fun classify(
        uriString: String,
        isSafDocument: Boolean,
        mimeType: String? = null,
        fileName: String? = null,
    ): UriKind {
        val normalized = uriString.trim()
        val lower = normalized.lowercase()

        if (
            isSafDocument ||
            lower.contains("com.android.externalstorage.documents") ||
            lower.contains("/document/") ||
            lower.contains("/tree/")
        ) {
            return UriKind.SAF_DOCUMENT
        }

        if (!lower.startsWith("content://media/")) {
            return UriKind.UNKNOWN
        }

        // 1. Explicit typed MediaStore collection URI
        if (lower.contains("/images/media/")) return UriKind.MEDIA_IMAGE
        if (lower.contains("/video/media/")) return UriKind.MEDIA_VIDEO
        if (lower.contains("/audio/media/")) return UriKind.MEDIA_AUDIO

        // 2. Check explicit MIME type
        val mime = mimeType?.trim()?.lowercase().orEmpty()
        if (mime.startsWith("image/")) return UriKind.MEDIA_IMAGE
        if (mime.startsWith("video/")) return UriKind.MEDIA_VIDEO
        if (mime.startsWith("audio/")) return UriKind.MEDIA_AUDIO
        if (mime.isNotEmpty() && mime != "application/octet-stream") {
            return UriKind.NON_MEDIA_FILE
        }

        // 3. Fallback to file extension when MIME type is unavailable or generic
        val lowerName = fileName?.trim()?.lowercase().orEmpty()
        if (lowerName.isNotEmpty()) {
            if (lowerName.startsWith(".thumbdata")) return UriKind.NON_MEDIA_FILE
            if (NON_MEDIA_EXTENSIONS.any { lowerName.endsWith(it) }) return UriKind.NON_MEDIA_FILE
            if (IMAGE_EXTENSIONS.any { lowerName.endsWith(it) }) return UriKind.MEDIA_IMAGE
            if (VIDEO_EXTENSIONS.any { lowerName.endsWith(it) }) return UriKind.MEDIA_VIDEO
            if (AUDIO_EXTENSIONS.any { lowerName.endsWith(it) }) return UriKind.MEDIA_AUDIO
        }

        return UriKind.NON_MEDIA_FILE
    }

    /**
     * `MediaStore.createDeleteRequest` on Android 11+ (API 30+) only reliably supports
     * Images, Video, and Audio media collections (never arbitrary non-media Files or SAF URIs).
     */
    fun supportsCreateDeleteRequest(kind: UriKind): Boolean =
        kind == UriKind.MEDIA_IMAGE || kind == UriKind.MEDIA_VIDEO || kind == UriKind.MEDIA_AUDIO

    /**
     * Converts a generic `content://media/<vol>/file/<id>` URI to its canonical typed media URI
     * (`images/media/<id>`, `video/media/<id>`, or `audio/media/<id>`) when classified as media,
     * so `MediaStore.createDeleteRequest` does not fail on OEMs that reject generic `file/` URIs.
     */
    fun toCanonicalMediaDeleteUriString(
        uriString: String,
        kind: UriKind,
    ): String? {
        if (!supportsCreateDeleteRequest(kind)) return null
        val trimmed = uriString.trim()
        val match = FILES_URI_REGEX.matchEntire(trimmed) ?: return trimmed
        val prefix = match.groupValues[1]
        val id = match.groupValues[2]
        return when (kind) {
            UriKind.MEDIA_IMAGE -> "$prefix/images/media/$id"
            UriKind.MEDIA_VIDEO -> "$prefix/video/media/$id"
            UriKind.MEDIA_AUDIO -> "$prefix/audio/media/$id"
            else -> null
        }
    }
}
