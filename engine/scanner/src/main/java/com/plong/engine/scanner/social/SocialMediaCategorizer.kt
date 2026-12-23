package com.plong.engine.scanner.social

import com.plong.engine.scanner.model.SocialMediaCategory

/**
 * Deterministic media classifier for WhatsApp & Telegram items (FR-10).
 */
object SocialMediaCategorizer {

    private val VIDEO_EXTENSIONS = setOf(".mp4", ".mkv", ".3gp", ".mov", ".webm", ".avi")
    private val IMAGE_EXTENSIONS = setOf(".jpg", ".jpeg", ".png", ".heic", ".bmp")
    private val AUDIO_EXTENSIONS = setOf(".opus", ".ogg", ".m4a", ".mp3", ".aac", ".wav", ".amr")
    private val STICKER_EXTENSIONS = setOf(".webp", ".tgs", ".gif")

    fun categorize(
        displayPath: String,
        fileName: String,
        mimeType: String? = null,
    ): SocialMediaCategory {
        val normalizedPath = displayPath.replace('\\', '/').lowercase()
        val normalizedName = fileName.trim().lowercase()
        val normalizedMime = mimeType?.lowercase().orEmpty()

        val pathSegments = normalizedPath.split('/')
        if (pathSegments.any { it == "sent" } || normalizedPath.contains("/sent/")) {
            return SocialMediaCategory.SENT
        }

        if (
            STICKER_EXTENSIONS.any { normalizedName.endsWith(it) } ||
            normalizedPath.contains("sticker") ||
            normalizedPath.contains("animated gif") ||
            normalizedMime == "image/webp" ||
            normalizedMime == "image/gif"
        ) {
            return SocialMediaCategory.STICKER_GIF
        }

        if (
            VIDEO_EXTENSIONS.any { normalizedName.endsWith(it) } ||
            normalizedMime.startsWith("video/") ||
            normalizedPath.contains("video")
        ) {
            return SocialMediaCategory.VIDEO
        }

        if (
            AUDIO_EXTENSIONS.any { normalizedName.endsWith(it) } ||
            normalizedMime.startsWith("audio/") ||
            normalizedPath.contains("voice note") ||
            normalizedPath.contains("audio")
        ) {
            return SocialMediaCategory.VOICE_NOTE_AUDIO
        }

        if (
            IMAGE_EXTENSIONS.any { normalizedName.endsWith(it) } ||
            normalizedMime.startsWith("image/") ||
            normalizedPath.contains("image")
        ) {
            return SocialMediaCategory.IMAGE
        }

        return SocialMediaCategory.DOCUMENT
    }
}
