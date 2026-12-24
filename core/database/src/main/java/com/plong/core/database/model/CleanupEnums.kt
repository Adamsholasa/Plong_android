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
    UNKNOWN,
    ACTION_OPENED,
    STOP_CONFIRMED,
    STOP_FAILED,
    STOP_UNKNOWN,
}

/**
 * Pure status resolver for file/cache cleanup operations ensuring accurate
 * SUCCESS / PARTIAL / FAILED / UNKNOWN classification without ever disguising
 * ambiguous or failed executions as SUCCESS (Phase 3C).
 */
object CleanupStatusResolver {
    fun resolve(
        requestedCount: Int,
        deletedCount: Int,
        skippedCount: Int,
        failedCount: Int,
        pendingConfirmationCount: Int,
    ): CleanupStatus = when {
        pendingConfirmationCount > 0 -> CleanupStatus.PARTIAL
        failedCount > 0 && deletedCount == 0 -> CleanupStatus.FAILED
        failedCount > 0 || (skippedCount > 0 && deletedCount > 0) -> CleanupStatus.PARTIAL
        deletedCount > 0 -> CleanupStatus.SUCCESS
        skippedCount > 0 -> CleanupStatus.PARTIAL
        requestedCount > 0 -> CleanupStatus.UNKNOWN
        else -> CleanupStatus.SUCCESS
    }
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
