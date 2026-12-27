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
    val hasCompletedOnboarding: Boolean = DEFAULT_HAS_COMPLETED_ONBOARDING,
    val themeMode: String = DEFAULT_THEME_MODE,
    val trashRetentionDays: Int = DEFAULT_TRASH_RETENTION_DAYS,
    val updatedAt: Long = 0L,
) {
    companion object {
        const val DEFAULT_SHIZUKU_ENABLED = false
        const val DEFAULT_LARGE_FILE_THRESHOLD_MB = 50
        const val DEFAULT_HAS_SEEN_OEM_TIPS = false
        const val DEFAULT_HAS_COMPLETED_ONBOARDING = false
        const val DEFAULT_TRASH_RETENTION_DAYS = 7

        const val THEME_SYSTEM = "SYSTEM"
        const val THEME_LIGHT = "LIGHT"
        const val THEME_DARK = "DARK"
        const val DEFAULT_THEME_MODE = THEME_SYSTEM

        val ALLOWED_LARGE_FILE_THRESHOLDS_MB: Set<Int> = setOf(50, 100, 250, 500)
        val ALLOWED_THEME_MODES: Set<String> = setOf(THEME_SYSTEM, THEME_LIGHT, THEME_DARK)
        val ALLOWED_TRASH_RETENTION_DAYS: Set<Int> = setOf(7, 14, 30)
    }
}
