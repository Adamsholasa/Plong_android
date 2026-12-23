package com.plong.engine.scanner.social

import com.plong.engine.scanner.model.SocialMediaCategory
import org.junit.Assert.assertEquals
import org.junit.Test

class SocialMediaCategorizerTest {

    @Test
    fun categorize_mapsAllWhatsappAndTelegramMediaBucketsAccurately() {
        assertEquals(
            SocialMediaCategory.SENT,
            SocialMediaCategorizer.categorize("WhatsApp/Media/WhatsApp Video/Sent/vid.mp4", "vid.mp4", "video/mp4"),
        )
        assertEquals(
            SocialMediaCategory.STICKER_GIF,
            SocialMediaCategorizer.categorize("WhatsApp/Media/WhatsApp Stickers/stk.webp", "stk.webp", "image/webp"),
        )
        assertEquals(
            SocialMediaCategory.VIDEO,
            SocialMediaCategorizer.categorize("Telegram/Telegram Video/movie.mp4", "movie.mp4", "video/mp4"),
        )
        assertEquals(
            SocialMediaCategory.VOICE_NOTE_AUDIO,
            SocialMediaCategorizer.categorize("WhatsApp/Media/WhatsApp Voice Notes/ptt.opus", "ptt.opus", "audio/ogg"),
        )
        assertEquals(
            SocialMediaCategory.IMAGE,
            SocialMediaCategorizer.categorize("WhatsApp/Media/WhatsApp Images/photo.jpg", "photo.jpg", "image/jpeg"),
        )
        assertEquals(
            SocialMediaCategory.DOCUMENT,
            SocialMediaCategorizer.categorize("WhatsApp/Media/WhatsApp Documents/nota.pdf", "nota.pdf", "application/pdf"),
        )
    }
}
