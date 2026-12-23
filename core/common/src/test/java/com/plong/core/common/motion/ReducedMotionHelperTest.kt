package com.plong.core.common.motion

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReducedMotionHelperTest {

    @Test
    fun isReducedMotion_returnsTrueOnlyWhenScaleIsZero() {
        assertTrue(ReducedMotionHelper.isReducedMotion(0f))
        assertFalse(ReducedMotionHelper.isReducedMotion(0.5f))
        assertFalse(ReducedMotionHelper.isReducedMotion(1f))
    }
}
