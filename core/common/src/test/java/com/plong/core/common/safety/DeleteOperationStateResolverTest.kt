package com.plong.core.common.safety

import org.junit.Assert.assertEquals
import org.junit.Test

class DeleteOperationStateResolverTest {

    @Test
    fun pendingConfirmation_alwaysReturnsAwaitingConfirmationNeverSuccess() {
        assertEquals(
            DeleteOperationState.AWAITING_CONFIRMATION,
            DeleteOperationStateResolver.resolveAfterEngineExecution(
                deletedCount = 2,
                skippedCount = 0,
                failedCount = 0,
                pendingConfirmationCount = 3,
            ),
        )
        assertEquals(
            DeleteOperationState.AWAITING_CONFIRMATION,
            DeleteOperationStateResolver.resolveAfterEngineExecution(
                deletedCount = 0,
                skippedCount = 0,
                failedCount = 0,
                pendingConfirmationCount = 1,
            ),
        )
    }

    @Test
    fun engineExecution_resolvesSuccessPartialAndFailedAccurately() {
        assertEquals(
            DeleteOperationState.SUCCESS,
            DeleteOperationStateResolver.resolveAfterEngineExecution(3, 0, 0, 0),
        )
        assertEquals(
            DeleteOperationState.PARTIAL,
            DeleteOperationStateResolver.resolveAfterEngineExecution(2, 0, 1, 0),
        )
        assertEquals(
            DeleteOperationState.PARTIAL,
            DeleteOperationStateResolver.resolveAfterEngineExecution(2, 1, 0, 0),
        )
        assertEquals(
            DeleteOperationState.FAILED,
            DeleteOperationStateResolver.resolveAfterEngineExecution(0, 0, 2, 0),
        )
    }

    @Test
    fun confirmationOutcome_handlesApprovedCancelledAndLaunchError() {
        assertEquals(
            DeleteOperationState.SUCCESS,
            DeleteOperationStateResolver.resolveAfterConfirmationResult(
                confirmedByUser = true,
                priorDeletedCount = 0,
                priorFailedCount = 0,
                priorSkippedCount = 0,
            ),
        )
        assertEquals(
            DeleteOperationState.PARTIAL,
            DeleteOperationStateResolver.resolveAfterConfirmationResult(
                confirmedByUser = true,
                priorDeletedCount = 1,
                priorFailedCount = 1,
                priorSkippedCount = 0,
            ),
        )
        assertEquals(
            DeleteOperationState.CANCELLED,
            DeleteOperationStateResolver.resolveAfterConfirmationResult(
                confirmedByUser = false,
                priorDeletedCount = 0,
                priorFailedCount = 0,
                priorSkippedCount = 0,
            ),
        )
        assertEquals(
            DeleteOperationState.PARTIAL,
            DeleteOperationStateResolver.resolveAfterConfirmationResult(
                confirmedByUser = false,
                priorDeletedCount = 2,
                priorFailedCount = 0,
                priorSkippedCount = 0,
            ),
        )
        assertEquals(
            DeleteOperationState.FAILED,
            DeleteOperationStateResolver.resolveAfterConfirmationLaunchError(priorDeletedCount = 0),
        )
        assertEquals(
            DeleteOperationState.PARTIAL,
            DeleteOperationStateResolver.resolveAfterConfirmationLaunchError(priorDeletedCount = 1),
        )
    }
}
