package com.plong.engine.privilege.safety

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaStoreUriClassifierTest {

    @Test
    fun classifiesImagesVideoAudioAndConvertsGenericFilesUrisToCanonicalMediaUris() {
        val imgKind = MediaStoreUriClassifier.classify(
            uriString = "content://media/external/file/101",
            isSafDocument = false,
            mimeType = "image/jpeg",
            fileName = "IMG_001.jpg",
        )
        assertEquals(MediaStoreUriClassifier.UriKind.MEDIA_IMAGE, imgKind)
        assertTrue(MediaStoreUriClassifier.supportsCreateDeleteRequest(imgKind))
        assertEquals(
            "content://media/external/images/media/101",
            MediaStoreUriClassifier.toCanonicalMediaDeleteUriString("content://media/external/file/101", imgKind),
        )

        val vidKind = MediaStoreUriClassifier.classify(
            uriString = "content://media/external/file/202",
            isSafDocument = false,
            mimeType = null,
            fileName = "VID_2026.mp4",
        )
        assertEquals(MediaStoreUriClassifier.UriKind.MEDIA_VIDEO, vidKind)
        assertTrue(MediaStoreUriClassifier.supportsCreateDeleteRequest(vidKind))
        assertEquals(
            "content://media/external/video/media/202",
            MediaStoreUriClassifier.toCanonicalMediaDeleteUriString("content://media/external/file/202", vidKind),
        )

        val audKind = MediaStoreUriClassifier.classify(
            uriString = "content://media/external/file/303",
            isSafDocument = false,
            mimeType = "audio/ogg",
            fileName = "PTT-01.opus",
        )
        assertEquals(MediaStoreUriClassifier.UriKind.MEDIA_AUDIO, audKind)
        assertTrue(MediaStoreUriClassifier.supportsCreateDeleteRequest(audKind))
        assertEquals(
            "content://media/external/audio/media/303",
            MediaStoreUriClassifier.toCanonicalMediaDeleteUriString("content://media/external/file/303", audKind),
        )
    }

    @Test
    fun nonMediaFilesAreNeverSentToCreateDeleteRequest() {
        val nonMediaCases = listOf(
            Triple("content://media/external/file/401", "application/vnd.android.package-archive", "installer.apk"),
            Triple("content://media/external/file/402", "application/pdf", "laporan.pdf"),
            Triple("content://media/external/file/403", null, "debug.log"),
            Triple("content://media/external/file/404", null, "scratch.tmp"),
            Triple("content://media/external/file/405", null, ".thumbdata4-12345"),
        )

        for ((uri, mime, name) in nonMediaCases) {
            val kind = MediaStoreUriClassifier.classify(
                uriString = uri,
                isSafDocument = false,
                mimeType = mime,
                fileName = name,
            )
            assertEquals("Expected NON_MEDIA_FILE for $name", MediaStoreUriClassifier.UriKind.NON_MEDIA_FILE, kind)
            assertFalse(MediaStoreUriClassifier.supportsCreateDeleteRequest(kind))
            assertNull(MediaStoreUriClassifier.toCanonicalMediaDeleteUriString(uri, kind))
        }
    }

    @Test
    fun safDocumentUrisAreClassifiedSeparatelyFromMediaStore() {
        val safUri =
            "content://com.android.externalstorage.documents/tree/primary%3AWhatsApp/document/primary%3AWhatsApp%2FMedia%2Fclip.mp4"
        val kind = MediaStoreUriClassifier.classify(
            uriString = safUri,
            isSafDocument = true,
            mimeType = "video/mp4",
            fileName = "clip.mp4",
        )
        assertEquals(MediaStoreUriClassifier.UriKind.SAF_DOCUMENT, kind)
        assertFalse(MediaStoreUriClassifier.supportsCreateDeleteRequest(kind))
    }
}
