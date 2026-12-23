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

    data class UriTarget(
        val uri: Uri,
        override val expectedBytes: Long,
        val isSafDocument: Boolean = false,
    ) : DeletionTarget

    data class FileTarget(
        val absolutePath: String,
        override val expectedBytes: Long,
    ) : DeletionTarget
}

data class DeletionResult(
    val deletedCount: Int,
    val skippedCount: Int,
    val failedCount: Int,
    val reportedBytesDeleted: Long,
    val requiresUserConfirmationUris: List<Uri> = emptyList(),
)

data class CacheTrimResult(
    val engineMode: PrivilegeMode,
    val bytesFreed: Long,
    val requiresManualAppInfo: Boolean,
    val manualSettingsIntent: Intent? = null,
    val summaryNote: String,
)

data class ForceStopResult(
    val packageName: String,
    val engineMode: PrivilegeMode,
    val executedAutomatically: Boolean,
    val fallbackAppInfoIntent: Intent? = null,
)

/**
 * Strategy Pattern abstraction for all privileged or system-level cleanup and force-stop operations.
 * Feature modules and ViewModels depend only on this interface, never on Shizuku/ADB/Root directly.
 */
interface PrivilegeEngine {

    val mode: PrivilegeMode

    val activeModeFlow: Flow<PrivilegeMode>

    suspend fun isAvailable(): Boolean

    suspend fun deleteTargets(targets: List<DeletionTarget>): DeletionResult

    suspend fun trimAppCaches(targetBytes: Long = Long.MAX_VALUE): CacheTrimResult

    suspend fun forceStopPackage(packageName: String): ForceStopResult

    fun createAppInfoIntent(packageName: String): Intent

    fun createSafTreeIntent(initialRelativePath: String? = null): Intent
}
