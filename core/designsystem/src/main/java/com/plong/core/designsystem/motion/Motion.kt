package com.plong.core.designsystem.motion

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * CompositionLocal indicating whether system reduced motion (`ANIMATOR_DURATION_SCALE == 0f`)
 * is active (NFR-07).
 */
val LocalReducedMotion = staticCompositionLocalOf { false }

/**
 * Spring physics and timing tokens aligned with PRD Section 8 motion specification.
 * All springs are naturally interruptible in Compose and respect reduced motion.
 */
object PlongMotionTokens {

    const val ENTER_DURATION_MS: Int = 250
    const val EXIT_DURATION_MS: Int = 150
    const val STAGGER_DELAY_MS: Int = 40
    const val HOLD_TO_CONFIRM_DURATION_MS: Int = 1200
    const val CELEBRATION_DURATION_MS: Int = 360
    const val ERROR_SHAKE_DURATION_MS: Int = 300
    const val ITEM_COLLAPSE_DURATION_MS: Int = 200
    const val EMPTY_STATE_ENTER_DURATION_MS: Int = 220
    const val REDUCED_MOTION_FADE_DURATION_MS: Int = 150

    const val TACTILE_PRESS_SCALE: Float = 0.96f
    val ErrorShakeOffset: Dp = 6.dp

    fun <T> tactilePressSpring(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMedium,
    )

    fun <T> standardSpring(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

    fun <T> expressiveSpring(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

    fun <T> layoutShiftSpring(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium,
    )

    fun <T> enterSpec(reducedMotion: Boolean): FiniteAnimationSpec<T> =
        if (reducedMotion) {
            tween(durationMillis = REDUCED_MOTION_FADE_DURATION_MS)
        } else {
            tween(durationMillis = ENTER_DURATION_MS, easing = FastOutSlowInEasing)
        }

    fun <T> exitSpec(reducedMotion: Boolean): FiniteAnimationSpec<T> =
        if (reducedMotion) {
            tween(durationMillis = REDUCED_MOTION_FADE_DURATION_MS)
        } else {
            tween(durationMillis = EXIT_DURATION_MS, easing = FastOutLinearInEasing)
        }

    fun <T> springOrReducedFade(
        reducedMotion: Boolean,
        springSpec: SpringSpec<T> = standardSpring(),
    ): FiniteAnimationSpec<T> = if (reducedMotion) {
        tween(durationMillis = REDUCED_MOTION_FADE_DURATION_MS)
    } else {
        springSpec
    }
}

/**
 * Applies PRD tactile press physics (`scale 0.96f` while pressed, spring back to `1.0f`)
 * while respecting reduced motion.
 */
fun Modifier.tactilePress(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
): Modifier = composed {
    val reducedMotion = LocalReducedMotion.current
    val isPressed by interactionSource.collectIsPressedAsState()
    val targetScale = if (enabled && isPressed && !reducedMotion) {
        PlongMotionTokens.TACTILE_PRESS_SCALE
    } else {
        1f
    }

    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = PlongMotionTokens.springOrReducedFade(
            reducedMotion = reducedMotion,
            springSpec = PlongMotionTokens.tactilePressSpring(),
        ),
        label = "PlongTactilePressScale",
    )

    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
