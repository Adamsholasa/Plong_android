package com.plong.core.common.format

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class ByteSizeFormatterTest {

    @Test
    fun format_zeroAndNegativeBytes_clampsToZero() {
        assertEquals("0 B", ByteSizeFormatter.format(0L, Locale.US))
        assertEquals("0 B", ByteSizeFormatter.format(-1024L, Locale.US))
    }

    @Test
    fun format_smallAndScaledValues_usesExpectedUnits() {
        assertEquals("512 B", ByteSizeFormatter.format(512L, Locale.US))
        assertEquals("1.5 KB", ByteSizeFormatter.format(1_500L, Locale.US))
        assertEquals("250 MB", ByteSizeFormatter.format(250_000_000L, Locale.US))
        assertEquals("2.50 GB", ByteSizeFormatter.format(2_500_000_000L, Locale.US))
        assertEquals("1.25 TB", ByteSizeFormatter.format(1_250_000_000_000L, Locale.US))
    }

    @Test
    fun formatSplit_separatesNumericAndUnit() {
        val split = ByteSizeFormatter.formatSplit(3_450_000_000L, Locale.US)
        assertEquals("3.45", split.value)
        assertEquals("GB", split.unit)
        assertEquals("3.45 GB", split.formatted)
    }

    @Test
    fun calculateUsedFraction_handlesBoundaries() {
        assertEquals(0f, ByteSizeFormatter.calculateUsedFraction(0L, 0L), 0.0001f)
        assertEquals(0.25f, ByteSizeFormatter.calculateUsedFraction(250L, 1000L), 0.0001f)
        assertEquals(1f, ByteSizeFormatter.calculateUsedFraction(2000L, 1000L), 0.0001f)
        assertEquals(0f, ByteSizeFormatter.calculateUsedFraction(-50L, 1000L), 0.0001f)
    }
}
