package com.plong.core.common.format

import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

/**
 * Formatted byte size split into numeric text and unit label so UI components
 * such as rolling numbers can animate the digits independently from the unit.
 */
data class SplitByteSize(
    val value: String,
    val unit: String,
) {
    val formatted: String
        get() = "$value $unit"
}

/**
 * Deterministic byte-size formatter aligned with Android 8+ storage reporting (SI base 1000).
 */
object ByteSizeFormatter {

    private const val SI_UNIT_BASE = 1000.0
    private val UNITS = arrayOf("B", "KB", "MB", "GB", "TB", "PB")

    fun format(
        bytes: Long,
        locale: Locale = Locale.US,
    ): String = formatSplit(bytes = bytes, locale = locale).formatted

    fun formatSplit(
        bytes: Long,
        locale: Locale = Locale.US,
    ): SplitByteSize {
        val safeBytes = bytes.coerceAtLeast(0L)
        if (safeBytes < SI_UNIT_BASE) {
            return SplitByteSize(value = safeBytes.toString(), unit = UNITS[0])
        }

        val digitGroup = (log10(safeBytes.toDouble()) / log10(SI_UNIT_BASE))
            .toInt()
            .coerceIn(0, UNITS.lastIndex)
        val scaledValue = safeBytes / SI_UNIT_BASE.pow(digitGroup.toDouble())

        val pattern = when {
            digitGroup >= 3 -> "%.2f"
            scaledValue >= 100.0 -> "%.0f"
            else -> "%.1f"
        }

        return SplitByteSize(
            value = String.format(locale, pattern, scaledValue),
            unit = UNITS[digitGroup],
        )
    }

    fun calculateUsedFraction(usedBytes: Long, totalBytes: Long): Float {
        if (totalBytes <= 0L) return 0f
        val safeUsed = usedBytes.coerceIn(0L, totalBytes)
        return (safeUsed.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
    }
}
