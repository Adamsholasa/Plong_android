package com.plong.core.common.safety

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhitelistMatcherTest {

    @Test
    fun safTreeUri_protectsMediaStoreRelativePathAndSubfolders() {
        val whitelist = setOf(
            "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FKerja",
        )

        assertTrue(
            WhitelistMatcher.isWhitelisted(
                targetPathOrUri = "content://media/external/file/991",
                whitelistEntries = whitelist,
                targetSecondaryPath = "Documents/Kerja/laporan.pdf",
            ),
        )
        assertTrue(
            WhitelistMatcher.isWhitelisted(
                targetPathOrUri = "content://media/external/file/992",
                whitelistEntries = whitelist,
                targetSecondaryPath = "Documents/Kerja/2026/Q4/rekap.xlsx",
            ),
        )
        assertTrue(
            WhitelistMatcher.isWhitelisted(
                targetPathOrUri = "/storage/emulated/0/Documents/Kerja/catatan.txt",
                whitelistEntries = whitelist,
            ),
        )
    }

    @Test
    fun safTreeUri_protectsEncodedSafDocumentUrisInsideFolder() {
        val whitelist = setOf(
            "content://com.android.externalstorage.documents/tree/primary%3AWhatsApp%2FMedia%2FWhatsApp%20Images",
        )

        val encodedDocUri =
            "content://com.android.externalstorage.documents/tree/primary%3AWhatsApp%2FMedia/document/primary%3AWhatsApp%2FMedia%2FWhatsApp%20Images%2FIMG-2026.jpg"
        assertTrue(WhitelistMatcher.isWhitelisted(encodedDocUri, whitelist))
    }

    @Test
    fun segmentBoundary_preventsFalsePositivePrefixMatches() {
        val whitelist = setOf(
            "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FKerja",
        )

        // Must NOT match sibling folder whose name merely starts with "Kerja"
        assertFalse(
            WhitelistMatcher.isWhitelisted(
                targetPathOrUri = "content://media/external/file/1001",
                whitelistEntries = whitelist,
                targetSecondaryPath = "Documents/KerjaLain/file.pdf",
            ),
        )
        assertFalse(
            WhitelistMatcher.isWhitelisted(
                targetPathOrUri = "/storage/emulated/0/Documents/KerjaBackup/file.pdf",
                whitelistEntries = whitelist,
            ),
        )
    }

    @Test
    fun exactMediaStoreUriAndDirectRelativePath_areMatched() {
        val whitelist = setOf(
            "content://media/external/file/42",
            "Download/Penting",
        )

        assertTrue(WhitelistMatcher.isWhitelisted("content://media/external/file/42", whitelist))
        assertFalse(WhitelistMatcher.isWhitelisted("content://media/external/file/420", whitelist))
        assertTrue(WhitelistMatcher.isWhitelisted("Download/Penting/invoice.pdf", whitelist))
        assertFalse(WhitelistMatcher.isWhitelisted("Download/PentingBanget/invoice.pdf", whitelist))
    }

    @Test
    fun segmentBoundary_documentsKerjaProtectsChildrenButNotDocumentsKerja2() {
        val whitelistDirect = setOf("Documents/Kerja")
        val whitelistTrailingSlash = setOf("Documents/Kerja/")
        val whitelistSaf = setOf(
            "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FKerja",
        )

        for (wl in listOf(whitelistDirect, whitelistTrailingSlash, whitelistSaf)) {
            assertTrue(WhitelistMatcher.isWhitelisted("Documents/Kerja/file.pdf", wl))
            assertTrue(WhitelistMatcher.isWhitelisted("Documents/Kerja/Sub/deep.pdf", wl))
            assertTrue(WhitelistMatcher.isWhitelisted("/storage/emulated/0/Documents/Kerja/file.pdf", wl))
            assertTrue(WhitelistMatcher.isWhitelisted("documents/kerja/FILE.PDF", wl))

            assertFalse(WhitelistMatcher.isWhitelisted("Documents/Kerja2/file.pdf", wl))
            assertFalse(WhitelistMatcher.isWhitelisted("/storage/emulated/0/Documents/Kerja2/file.pdf", wl))
            assertFalse(WhitelistMatcher.isWhitelisted("Documents/Kerja_Backup/file.pdf", wl))
            assertFalse(WhitelistMatcher.isWhitelisted("Documents/Kerja.pdf", wl))
        }
    }
}
