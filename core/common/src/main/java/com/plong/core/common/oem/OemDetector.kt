package com.plong.core.common.oem

import android.os.Build

/**
 * Supported OEM families with strict background management relevant to Indonesian devices (FR-17).
 */
enum class OemType(
    val displayName: String,
    val romName: String,
    val hasStrictBackgroundRestriction: Boolean,
) {
    XIAOMI(
        displayName = "Xiaomi / Redmi / POCO",
        romName = "HyperOS / MIUI",
        hasStrictBackgroundRestriction = true,
    ),
    INFINIX_TRANSSION(
        displayName = "Infinix / Tecno / itel",
        romName = "XOS / HiOS",
        hasStrictBackgroundRestriction = true,
    ),
    OPPO_COLOROS(
        displayName = "Oppo / Realme / OnePlus",
        romName = "ColorOS / Realme UI",
        hasStrictBackgroundRestriction = true,
    ),
    OTHER(
        displayName = "Android Standar",
        romName = "Android",
        hasStrictBackgroundRestriction = false,
    ),
}

/**
 * Detects device OEM family from system build metadata to tailor usage-access and background tips.
 */
object OemDetector {

    private val XIAOMI_TOKENS = setOf("xiaomi", "redmi", "poco", "blackshark")
    private val TRANSSION_TOKENS = setOf("infinix", "tecno", "itel", "transsion")
    private val OPPO_TOKENS = setOf("oppo", "realme", "oneplus")

    fun detectCurrent(): OemType = detect(
        manufacturer = Build.MANUFACTURER,
        brand = Build.BRAND,
    )

    fun detect(
        manufacturer: String?,
        brand: String? = null,
    ): OemType {
        val combined = listOfNotNull(manufacturer, brand)
            .joinToString(separator = " ")
            .trim()
            .lowercase()

        if (combined.isEmpty()) return OemType.OTHER

        return when {
            XIAOMI_TOKENS.any { token -> combined.contains(token) } -> OemType.XIAOMI
            TRANSSION_TOKENS.any { token -> combined.contains(token) } -> OemType.INFINIX_TRANSSION
            OPPO_TOKENS.any { token -> combined.contains(token) } -> OemType.OPPO_COLOROS
            else -> OemType.OTHER
        }
    }
}
