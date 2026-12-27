package com.plong.engine.privilege

import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.flow.Flow

enum class PrivilegeMode(val label: String) {
    STANDARD("Mode Standar"),
    SHIZUKU("Mode Shizuku"),
}

sealed interface DeletionTarget {
    val expectedBytes: Long
    val expectedName: String?
    val expectedLastModifiedMs: Long?
    val displayPath: String?

    data class UriTarget(
        val uri: Uri,
        override val expectedBytes: Long,
        val isSafDocument: Boolean = false,
        override val expectedName: String? = null,
        override val expectedLastModifiedMs: Long? = null,
        override val displayPath: String? = null,
        val mimeType: String? = null,
    ) : DeletionTarget

    data class FileTarget(
        val absolutePath: String,
        override val expectedBytes: Long,
        override val expectedName: String? = null,
        override val expectedLastModifiedMs: Long? = null,
        override val displayPath: String? = null,
        val expectedParentPath: String? = null,
        val allowedRootPath: String? = null,
        val allowRecursiveDirectory: Boolean = false,
    ) : DeletionTarget
}

data class DeletionResult(
    val deletedCount: Int,
    val skippedCount: Int,
    val failedCount: Int,
    val reportedBytesDeleted: Long,
    val requiresUserConfirmationUris: List<Uri> = emptyList(),
    val blockedBySafetyCount: Int = 0,
    val failedTargetNames: List<String> = emptyList(),
    val unsupportedNonMediaCount: Int = 0,
)

enum class CacheTrimFailureReason {
    NONE,
    SHIZUKU_UNAVAILABLE_OR_DENIED,
    SHIZUKU_BIND_FAILED,
    SHIZUKU_BIND_TIMEOUT,
    SHIZUKU_COMMAND_FAILED,
}

data class CacheTrimResult(
    val engineMode: PrivilegeMode,
    val bytesFreed: Long,
    val requiresManualAppInfo: Boolean,
    val manualSettingsIntent: Intent? = null,
    val summaryNote: String,
    val failureReason: CacheTrimFailureReason = CacheTrimFailureReason.NONE,
    val commandExitCode: Int? = null,
)

data class ForceStopResult(
    val packageName: String,
    val engineMode: PrivilegeMode,
    val executedAutomatically: Boolean,
    val fallbackAppInfoIntent: Intent? = null,
    val blockedByProtection: Boolean = false,
    val blockedReason: String? = null,
)

/**
 * Strategy Pattern abstraction for all privileged or system-level cleanup and force-stop operations.
 * Feature modules and ViewModels depend only on this interface, never on Shizuku/ADB/Root directly.
 */
interface PrivilegeEngine {

    val mode: PrivilegeMode

    val activeModeFlow: Flow<PrivilegeMode>

    suspend fun isAvailable(): Boolean

    fun refreshAvailability() {}

    suspend fun deleteTargets(targets: List<DeletionTarget>): DeletionResult

    suspend fun trimAppCaches(targetBytes: Long = Long.MAX_VALUE): CacheTrimResult

    suspend fun forceStopPackage(packageName: String): ForceStopResult

    fun createAppInfoIntent(packageName: String): Intent

    fun createSafTreeIntent(initialRelativePath: String? = null): Intent
}
