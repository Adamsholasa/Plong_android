package com.plong.core.designsystem.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plong.core.common.motion.ReducedMotionHelper
import com.plong.core.designsystem.components.LiquidGlassCapabilities
import com.plong.core.designsystem.components.LocalSupportsLiquidGlassBlur
import com.plong.core.designsystem.motion.LocalReducedMotion

enum class PlongThemeMode(
    val preferenceValue: String,
    val label: String,
) {
    SYSTEM("SYSTEM", "Sistem"),
    LIGHT("LIGHT", "Terang"),
    DARK("DARK", "Gelap"),
    ;

    fun resolveIsDarkTheme(systemInDarkTheme: Boolean): Boolean = when (this) {
        SYSTEM -> systemInDarkTheme
        LIGHT -> false
        DARK -> true
    }

    companion object {
        fun fromPreferenceValue(raw: String?): PlongThemeMode {
            val normalized = raw?.trim()?.uppercase()
            return entries.firstOrNull { it.preferenceValue == normalized } ?: SYSTEM
        }
    }
}

val LocalPlongColors = staticCompositionLocalOf { PlongLightExtendedColors }
val LocalPlongNumericTypography = staticCompositionLocalOf { DefaultPlongNumericTypography }

private const val THEME_TRANSITION_DURATION_MS = 260

/**
 * Root theme for Plong (FR-24).
 *
 * Uses frosted pastel mint-white Liquid Glass in Light Mode and deep emerald-slate
 * Liquid Glass in Dark Mode. Supports manual selection (`SYSTEM | LIGHT | DARK`)
 * with a gentle color cross-fade on API 31+ when reduced motion is off.
 */
@Composable
fun PlongTheme(
    themeMode: PlongThemeMode = PlongThemeMode.SYSTEM,
    darkTheme: Boolean = themeMode.resolveIsDarkTheme(isSystemInDarkTheme()),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val targetColorScheme = if (darkTheme) PlongDarkColorScheme else PlongLightColorScheme
    val targetExtendedColors = if (darkTheme) PlongDarkExtendedColors else PlongLightExtendedColors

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

    val shouldAnimateTheme = !isReducedMotion && supportsGlassBlur
    val colorScheme = if (shouldAnimateTheme) {
        animateColorScheme(targetColorScheme)
    } else {
        targetColorScheme
    }
    val extendedColors = if (shouldAnimateTheme) {
        animateExtendedColors(targetExtendedColors)
    } else {
        targetExtendedColors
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

@Composable
private fun animateThemeColor(target: Color, label: String): Color {
    val color by animateColorAsState(
        targetValue = target,
        animationSpec = tween(
            durationMillis = THEME_TRANSITION_DURATION_MS,
            easing = FastOutSlowInEasing,
        ),
        label = label,
    )
    return color
}

@Composable
private fun animateColorScheme(target: ColorScheme): ColorScheme = target.copy(
    primary = animateThemeColor(target.primary, "theme_primary"),
    onPrimary = animateThemeColor(target.onPrimary, "theme_onPrimary"),
    primaryContainer = animateThemeColor(target.primaryContainer, "theme_primaryContainer"),
    onPrimaryContainer = animateThemeColor(target.onPrimaryContainer, "theme_onPrimaryContainer"),
    secondary = animateThemeColor(target.secondary, "theme_secondary"),
    onSecondary = animateThemeColor(target.onSecondary, "theme_onSecondary"),
    secondaryContainer = animateThemeColor(target.secondaryContainer, "theme_secondaryContainer"),
    onSecondaryContainer = animateThemeColor(target.onSecondaryContainer, "theme_onSecondaryContainer"),
    tertiary = animateThemeColor(target.tertiary, "theme_tertiary"),
    onTertiary = animateThemeColor(target.onTertiary, "theme_onTertiary"),
    tertiaryContainer = animateThemeColor(target.tertiaryContainer, "theme_tertiaryContainer"),
    onTertiaryContainer = animateThemeColor(target.onTertiaryContainer, "theme_onTertiaryContainer"),
    background = animateThemeColor(target.background, "theme_background"),
    onBackground = animateThemeColor(target.onBackground, "theme_onBackground"),
    surface = animateThemeColor(target.surface, "theme_surface"),
    onSurface = animateThemeColor(target.onSurface, "theme_onSurface"),
    surfaceVariant = animateThemeColor(target.surfaceVariant, "theme_surfaceVariant"),
    onSurfaceVariant = animateThemeColor(target.onSurfaceVariant, "theme_onSurfaceVariant"),
    outline = animateThemeColor(target.outline, "theme_outline"),
)

@Composable
private fun animateExtendedColors(target: PlongExtendedColors): PlongExtendedColors =
    PlongExtendedColors(
        auroraStart = animateThemeColor(target.auroraStart, "theme_auroraStart"),
        auroraMiddle = animateThemeColor(target.auroraMiddle, "theme_auroraMiddle"),
        auroraEnd = animateThemeColor(target.auroraEnd, "theme_auroraEnd"),
        auroraAccentMint = animateThemeColor(target.auroraAccentMint, "theme_auroraAccentMint"),
        glassSurface = animateThemeColor(target.glassSurface, "theme_glassSurface"),
        glassSurfaceFallback = animateThemeColor(target.glassSurfaceFallback, "theme_glassSurfaceFallback"),
        glassNavBarSurface = animateThemeColor(target.glassNavBarSurface, "theme_glassNavBarSurface"),
        glassSpecularStart = animateThemeColor(target.glassSpecularStart, "theme_glassSpecularStart"),
        glassSpecularEnd = animateThemeColor(target.glassSpecularEnd, "theme_glassSpecularEnd"),
        thermalNormal = animateThemeColor(target.thermalNormal, "theme_thermalNormal"),
        thermalWarm = animateThemeColor(target.thermalWarm, "theme_thermalWarm"),
        thermalHot = animateThemeColor(target.thermalHot, "theme_thermalHot"),
        safeBadgeContainer = animateThemeColor(target.safeBadgeContainer, "theme_safeBadgeContainer"),
        safeBadgeContent = animateThemeColor(target.safeBadgeContent, "theme_safeBadgeContent"),
    )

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
