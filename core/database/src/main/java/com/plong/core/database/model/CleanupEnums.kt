package com.plong.core.database.model

enum class CleanupCategory {
    QUICK_CLEAN,
    DEEP_CLEAN,
    WHATSAPP,
    TELEGRAM,
    THERMAL_STOP,
}

enum class EngineType {
    STANDARD,
    SHIZUKU,
}

enum class CleanupStatus {
    SUCCESS,
    PARTIAL,
    CANCELLED,
    FAILED,
    ACTION_OPENED,
    STOP_CONFIRMED,
    STOP_FAILED,
    STOP_UNKNOWN,
}

/**
 * Pure mapper ensuring Force Stop operations in Standard mode (opening App Info)
 * are NEVER recorded as [CleanupStatus.SUCCESS].
 */
object ForceStopHistoryStatusMapper {
    fun resolveStatus(
        executedAutomatically: Boolean,
        hasFallbackAppInfoIntent: Boolean,
        blockedByProtection: Boolean,
        executionFailed: Boolean = false,
    ): CleanupStatus = when {
        blockedByProtection || executionFailed -> CleanupStatus.STOP_FAILED
        executedAutomatically -> CleanupStatus.STOP_CONFIRMED
        hasFallbackAppInfoIntent -> CleanupStatus.ACTION_OPENED
        else -> CleanupStatus.STOP_UNKNOWN
    }
}
