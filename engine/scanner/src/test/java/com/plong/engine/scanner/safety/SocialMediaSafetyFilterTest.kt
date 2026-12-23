package com.plong.engine.scanner.safety

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SocialMediaSafetyFilterTest {

    @Test
    fun whatsappChatDatabasesAndBackups_areAlwaysBlocked() {
        val blockedPaths = listOf(
            "Android/media/com.whatsapp/WhatsApp/Databases/msgstore.db.crypt14",
            "Android/media/com.whatsapp/WhatsApp/Databases/msgstore-2026-12-23.1.db.crypt15",
            "Android/media/com.whatsapp/WhatsApp/Databases/msgstore.db.crypt12",
            "Android/media/com.whatsapp/WhatsApp/Backups/chatsettingsbackup.db.crypt14",
            "Android/media/com.whatsapp.w4b/WhatsApp Business/Databases/wa.db",
            "content://com.android.externalstorage.documents/document/primary%3AAndroid%2Fmedia%2Fcom.whatsapp%2FWhatsApp%2FDatabases%2Fmsgstore.db.crypt14",
            "/storage/emulated/0/WhatsApp/Backups/wallpaper.bkup",
            "/storage/emulated/0/WhatsApp/.Shared/tmp_secret",
        )

        blockedPaths.forEach { path ->
            assertTrue("Expected blocked: $path", SocialMediaSafetyFilter.isProtectedChatOrDatabase(path))
            assertFalse("Expected unsafe for cleanup: $path", SocialMediaSafetyFilter.isSafeForSocialMediaCleanup(path))
        }
    }

    @Test
    fun telegramDatabasesAndConfig_areAlwaysBlocked() {
        val blockedPaths = listOf(
            "Android/media/org.telegram.messenger/Telegram/Databases/cache4.db",
            "Android/data/org.telegram.messenger/files/cache4.db-wal",
            "Android/data/org.telegram.messenger/files/cache4.db-shm",
            "Android/media/org.telegram.messenger/Telegram/Telegram Databases/tgnet.dat",
            "/storage/emulated/0/Telegram/Backups/session.sqlite",
        )

        blockedPaths.forEach { path ->
            assertTrue("Expected blocked: $path", SocialMediaSafetyFilter.isProtectedChatOrDatabase(path))
            assertFalse("Expected unsafe for cleanup: $path", SocialMediaSafetyFilter.isSafeForSocialMediaCleanup(path))
        }
    }

    @Test
    fun normalWhatsappAndTelegramMedia_passSafetyFilter() {
        val allowedMedia = listOf(
            "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/VID-20261223-WA0001.mp4",
            "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/Sent/IMG-20261223-WA0002.jpg",
            "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/202651/PTT-20261223-WA0003.opus",
            "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Stickers/STK-20261223-WA0004.webp",
            "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/Tugas.pdf",
            "Android/media/org.telegram.messenger/Telegram/Telegram Video/clip_123.mp4",
        )

        allowedMedia.forEach { path ->
            assertFalse("Should not be protected: $path", SocialMediaSafetyFilter.isProtectedChatOrDatabase(path))
            assertTrue("Should be allowed for cleanup: $path", SocialMediaSafetyFilter.isSafeForSocialMediaCleanup(path))
        }
    }

    @Test
    fun quickCleanSafetyFilter_blocksPersonalDcimPhotosAndAllowsSafeJunk() {
        assertFalse(
            SocialMediaSafetyFilter.isSafeQuickCleanCandidate(
                pathOrUri = "/storage/emulated/0/DCIM/Camera/IMG_20261223.jpg",
                fileName = "IMG_20261223.jpg",
            ),
        )
        assertFalse(
            SocialMediaSafetyFilter.isSafeQuickCleanCandidate(
                pathOrUri = "Android/media/com.whatsapp/WhatsApp/Databases/msgstore.db.crypt14",
                fileName = "msgstore.db.crypt14",
            ),
        )
        assertTrue(
            SocialMediaSafetyFilter.isSafeQuickCleanCandidate(
                pathOrUri = "Download/app-release.apk",
                fileName = "app-release.apk",
            ),
        )
        assertTrue(
            SocialMediaSafetyFilter.isSafeQuickCleanCandidate(
                pathOrUri = "DCIM/.thumbnails/.thumbdata4--1967290299",
                fileName = ".thumbdata4--1967290299",
            ),
        )
        assertTrue(
            SocialMediaSafetyFilter.isSafeQuickCleanCandidate(
                pathOrUri = "Documents/debug.log",
                fileName = "debug.log",
            ),
        )
    }

    @Test
    fun whitelist_matchesExactAndChildPathsCaseInsensitively() {
        val whitelist = setOf("content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FKerja")
        assertTrue(
            SocialMediaSafetyFilter.isWhitelisted(
                pathOrUri = "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FKerja/report.pdf",
                whitelistUris = whitelist,
            ),
        )
        assertFalse(
            SocialMediaSafetyFilter.isWhitelisted(
                pathOrUri = "content://com.android.externalstorage.documents/tree/primary%3ADownload/junk.tmp",
                whitelistUris = whitelist,
            ),
        )
    }
}
