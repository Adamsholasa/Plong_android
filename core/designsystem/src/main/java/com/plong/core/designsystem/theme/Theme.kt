package com.plong.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plong.core.common.motion.ReducedMotionHelper
import com.plong.core.designsystem.components.LiquidGlassCapabilities
import com.plong.core.designsystem.components.LocalSupportsLiquidGlassBlur
import com.plong.core.designsystem.motion.LocalReducedMotion

val LocalPlongColors = staticCompositionLocalOf { PlongLightExtendedColors }
val LocalPlongNumericTypography = staticCompositionLocalOf { DefaultPlongNumericTypography }

/**
 * Root theme for Plong.
 *
 * Uses frosted pastel mint-white Liquid Glass in Light Mode and automatically
 * switches to deep emerald-slate Liquid Glass when system Dark Mode is enabled.
 */
@Composable
fun PlongTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = if (darkTheme) PlongDarkColorScheme else PlongLightColorScheme
    val extendedColors = if (darkTheme) PlongDarkExtendedColors else PlongLightExtendedColors

    val reducedMotionFlow = remember(context) {
        ReducedMotionHelper.observeReducedMotion(context)
    }
    val initialReducedMotion = remember(context) {
        ReducedMotionHelper.isReducedMotionEnabled(context)
    }
    val isReducedMotion by reducedMotionFlow.collectAsStateWithLifecycle(
        initialValue = initialReducedMotion,
    )

    val supportsGlassBlur = remember(context) {
        LiquidGlassCapabilities.supportsRenderEffect(
            isLowRamDevice = LiquidGlassCapabilities.isLowRamDevice(context),
        )
    }

    CompositionLocalProvider(
        LocalPlongColors provides extendedColors,
        LocalPlongNumericTypography provides DefaultPlongNumericTypography,
        LocalReducedMotion provides isReducedMotion,
        LocalSupportsLiquidGlassBlur provides supportsGlassBlur,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PlongTypography,
            content = content,
        )
    }
}

object PlongTheme {
    val colors: PlongExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalPlongColors.current

    val numericTypography: PlongNumericTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalPlongNumericTypography.current

    val isReducedMotion: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalReducedMotion.current
}
