package com.plong.engine.scanner.quarantine

import com.plong.core.database.entity.QuarantineItemEntity

sealed interface QuarantineMoveResult {
    data class Success(val item: QuarantineItemEntity) : QuarantineMoveResult
    data class BlockedBySafety(val reason: String) : QuarantineMoveResult
    data class InsufficientSpace(
        val requiredBytes: Long,
        val availableBytes: Long,
    ) : QuarantineMoveResult
    data class CopyVerificationFailed(val reason: String) : QuarantineMoveResult
    data class SourceDeleteFailedRolledBack(val reason: String) : QuarantineMoveResult
    data class Failed(val reason: String) : QuarantineMoveResult
}

sealed interface QuarantineRestoreResult {
    data class Success(
        val restoredDisplayName: String,
        val renamedDueToCollision: Boolean,
    ) : QuarantineRestoreResult
    data class MissingQuarantineFile(val reason: String) : QuarantineRestoreResult
    data class PermissionRevoked(val reason: String) : QuarantineRestoreResult
    data class ParentMissing(val reason: String) : QuarantineRestoreResult
    data class Failed(val reason: String) : QuarantineRestoreResult
}

data class QuarantinePurgeResult(
    val purgedCount: Int,
    val freedBytes: Long,
    val skippedSafetyCount: Int,
    val failedCount: Int,
)
