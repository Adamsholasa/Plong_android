package com.plong.core.datastore

/**
 * Local user preferences schema matching PRD DataStore (`plong_prefs`).
 */
data class PlongPreferences(
    val isShizukuEnabled: Boolean = DEFAULT_SHIZUKU_ENABLED,
    val largeFileThresholdMb: Int = DEFAULT_LARGE_FILE_THRESHOLD_MB,
    val whitelistUris: Set<String> = emptySet(),
    val whitelistPackages: Set<String> = emptySet(),
    val waSafTreeUri: String? = null,
    val tgSafTreeUri: String? = null,
    val hasSeenOemTips: Boolean = DEFAULT_HAS_SEEN_OEM_TIPS,
    val updatedAt: Long = 0L,
) {
    companion object {
        const val DEFAULT_SHIZUKU_ENABLED = false
        const val DEFAULT_LARGE_FILE_THRESHOLD_MB = 50
        const val DEFAULT_HAS_SEEN_OEM_TIPS = false
        val ALLOWED_LARGE_FILE_THRESHOLDS_MB: Set<Int> = setOf(50, 100, 250, 500)
    }
}
