package com.plong.core.common.safety

/**
 * Explicit, honest lifecycle states for file deletion operations across Dashboard,
 * Deep Clean, and Social Media Cleaner (Phase 2C).
 */
enum class DeleteOperationState {
    IDLE,
    AWAITING_CONFIRMATION,
    PROCESSING,
    SUCCESS,
    PARTIAL,
    FAILED,
    CANCELLED,
}

/**
 * Pure state resolver so ViewModels compute consistent [DeleteOperationState] transitions
 * without ever reporting SUCCESS before system confirmation completes or when failures occur.
 */
object DeleteOperationStateResolver {

    fun resolveAfterEngineExecution(
        deletedCount: Int,
        skippedCount: Int,
        failedCount: Int,
        pendingConfirmationCount: Int,
    ): DeleteOperationState {
        return when {
            pendingConfirmationCount > 0 -> DeleteOperationState.AWAITING_CONFIRMATION
            failedCount > 0 && deletedCount == 0 -> DeleteOperationState.FAILED
            failedCount > 0 || (skippedCount > 0 && deletedCount > 0) -> DeleteOperationState.PARTIAL
            deletedCount > 0 -> DeleteOperationState.SUCCESS
            skippedCount > 0 -> DeleteOperationState.PARTIAL
            else -> DeleteOperationState.IDLE
        }
    }

    fun resolveAfterConfirmationResult(
        confirmedByUser: Boolean,
        priorDeletedCount: Int,
        priorFailedCount: Int,
        priorSkippedCount: Int,
    ): DeleteOperationState {
        return if (confirmedByUser) {
            if (priorFailedCount > 0 || priorSkippedCount > 0) {
                DeleteOperationState.PARTIAL
            } else {
                DeleteOperationState.SUCCESS
            }
        } else {
            if (priorDeletedCount > 0) {
                DeleteOperationState.PARTIAL
            } else {
                DeleteOperationState.CANCELLED
            }
        }
    }

    fun resolveAfterConfirmationLaunchError(
        priorDeletedCount: Int,
    ): DeleteOperationState {
        return if (priorDeletedCount > 0) {
            DeleteOperationState.PARTIAL
        } else {
            DeleteOperationState.FAILED
        }
    }
}
