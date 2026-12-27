package com.plong.engine.scanner.quarantine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class QuarantinePolicyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun hasSufficientSpace_requiresStrictlyMoreThanSizePlus16Mb() {
        val size = 10L * 1024L * 1024L
        val exactBoundary = size + QuarantinePolicy.FREE_SPACE_SAFETY_MARGIN_BYTES
        assertFalse(QuarantinePolicy.hasSufficientSpace(availableBytes = exactBoundary, fileSizeBytes = size))
        assertFalse(QuarantinePolicy.hasSufficientSpace(availableBytes = exactBoundary - 1L, fileSizeBytes = size))
        assertTrue(QuarantinePolicy.hasSufficientSpace(availableBytes = exactBoundary + 1L, fileSizeBytes = size))
    }

    @Test
    fun resolveSafeQuarantineFile_blocksTraversalAndAllowsPlainUuidName() {
        val root = tempFolder.newFolder("plong_quarantine")
        assertNull(QuarantinePolicy.resolveSafeQuarantineFile(root, "../outside.txt"))
        assertNull(QuarantinePolicy.resolveSafeQuarantineFile(root, "..\\outside.txt"))
        assertNull(QuarantinePolicy.resolveSafeQuarantineFile(root, "sub/file.qfile"))
        assertNull(QuarantinePolicy.resolveSafeQuarantineFile(root, "sub\\file.qfile"))
        assertNull(QuarantinePolicy.resolveSafeQuarantineFile(root, ".."))
        assertNull(QuarantinePolicy.resolveSafeQuarantineFile(root, "."))
        assertNull(QuarantinePolicy.resolveSafeQuarantineFile(root, ""))

        val valid = QuarantinePolicy.resolveSafeQuarantineFile(root, "abc-123.qfile")
        assertNotNull(valid)
        assertTrue(valid!!.path.startsWith(root.canonicalPath))
    }

    @Test
    fun resolveNonCollidingFileName_appendsNumericSuffixBeforeExtension() {
        val existing = setOf("video.mp4", "video (1).mp4")
        assertEquals("video (2).mp4", QuarantinePolicy.resolveNonCollidingFileName("video.mp4", existing))
        assertEquals("other.mp4", QuarantinePolicy.resolveNonCollidingFileName("other.mp4", existing))
        assertEquals("noext (1)", QuarantinePolicy.resolveNonCollidingFileName("noext", setOf("noext")))
    }

    @Test
    fun computeRemainingDays_handlesExpiredAndPartialDays() {
        val now = 1_000_000_000L
        assertEquals(0, QuarantinePolicy.computeRemainingDays(now, now))
        assertEquals(0, QuarantinePolicy.computeRemainingDays(now - 5_000L, now))
        assertEquals(1, QuarantinePolicy.computeRemainingDays(now + 1_000L, now))
        assertEquals(7, QuarantinePolicy.computeRemainingDays(now + 7L * QuarantinePolicy.MILLIS_PER_DAY, now))
    }
}
