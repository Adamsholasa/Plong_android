package com.plong.core.designsystem.motion

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlongMotionTokensTest {

    @Test
    fun motionDurations_enforcePrdInvariants() {
        assertTrue(
            "Exit duration must be faster than enter duration",
            PlongMotionTokens.EXIT_DURATION_MS < PlongMotionTokens.ENTER_DURATION_MS,
        )
        assertEquals(250, PlongMotionTokens.ENTER_DURATION_MS)
        assertEquals(150, PlongMotionTokens.EXIT_DURATION_MS)
        assertEquals(1200, PlongMotionTokens.HOLD_TO_CONFIRM_DURATION_MS)
        assertEquals(360, PlongMotionTokens.CELEBRATION_DURATION_MS)
        assertEquals(300, PlongMotionTokens.ERROR_SHAKE_DURATION_MS)
        assertEquals(0.96f, PlongMotionTokens.TACTILE_PRESS_SCALE, 0.0001f)
    }

    @Test
    fun reducedMotion_replacesSpringWithGentleFadeTween() {
        val normalSpec = PlongMotionTokens.springOrReducedFade<Float>(reducedMotion = false)
        val reducedSpec = PlongMotionTokens.springOrReducedFade<Float>(reducedMotion = true)

        assertTrue(normalSpec is SpringSpec<Float>)
        assertTrue(reducedSpec is TweenSpec<Float>)
    }
}
