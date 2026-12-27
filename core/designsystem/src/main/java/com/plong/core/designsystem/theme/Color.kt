package com.plong.core.designsystem.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Light Palette — Frosted Pearl & Pastel Mint (≥ 4.5:1 text contrast on glass)
val MintPrimaryLight = Color(0xFF0E7C5F)
val MintOnPrimaryLight = Color(0xFFFFFFFF)
val MintPrimaryContainerLight = Color(0xFFD5F5E8)
val MintOnPrimaryContainerLight = Color(0xFF063327)

val MintSecondaryLight = Color(0xFF2B6B5A)
val MintOnSecondaryLight = Color(0xFFFFFFFF)
val MintSecondaryContainerLight = Color(0xFFE3F4EE)
val MintOnSecondaryContainerLight = Color(0xFF103128)

val MintTertiaryLight = Color(0xFF2E6B8A)
val MintOnTertiaryLight = Color(0xFFFFFFFF)
val MintTertiaryContainerLight = Color(0xFFD8EFFA)
val MintOnTertiaryContainerLight = Color(0xFF0C2E40)

val PearlBackgroundLight = Color(0xFFF4FBF8)
val PearlOnBackgroundLight = Color(0xFF0E211C)
val PearlSurfaceLight = Color(0xFFFAFEFC)
val PearlOnSurfaceLight = Color(0xFF0E211C)
val PearlSurfaceVariantLight = Color(0xFFE3F1EC)
val PearlOnSurfaceVariantLight = Color(0xFF39524B)
val PearlOutlineLight = Color(0xFFB7D2C9)

val CoralErrorLight = Color(0xFFC43D3D)
val CoralOnErrorLight = Color(0xFFFFFFFF)
val CoralErrorContainerLight = Color(0xFFFFE5E5)
val CoralOnErrorContainerLight = Color(0xFF4A0E0E)

// Dark Palette — Deep Emerald Slate Liquid Glass (auto system Dark Mode)
val MintPrimaryDark = Color(0xFF5FE3BA)
val MintOnPrimaryDark = Color(0xFF033224)
val MintPrimaryContainerDark = Color(0xFF0E4D3B)
val MintOnPrimaryContainerDark = Color(0xFFCFF8E9)

val MintSecondaryDark = Color(0xFF9FD4C3)
val MintOnSecondaryDark = Color(0xFF0F3329)
val MintSecondaryContainerDark = Color(0xFF1E4439)
val MintOnSecondaryContainerDark = Color(0xFFD7F2E9)

val MintTertiaryDark = Color(0xFF9BD4F0)
val MintOnTertiaryDark = Color(0xFF0A3042)
val MintTertiaryContainerDark = Color(0xFF1D485E)
val MintOnTertiaryContainerDark = Color(0xFFD9F1FC)

val SlateBackgroundDark = Color(0xFF091311)
val SlateOnBackgroundDark = Color(0xFFE9F6F2)
val SlateSurfaceDark = Color(0xFF0F1D1A)
val SlateOnSurfaceDark = Color(0xFFE9F6F2)
val SlateSurfaceVariantDark = Color(0xFF1A2D28)
val SlateOnSurfaceVariantDark = Color(0xFFA7C2B9)
val SlateOutlineDark = Color(0xFF334E46)

val CoralErrorDark = Color(0xFFFF8A8A)
val CoralOnErrorDark = Color(0xFF4D0B0B)
val CoralErrorContainerDark = Color(0xFF6B1A1A)
val CoralOnErrorContainerDark = Color(0xFFFFDADA)

val PlongLightColorScheme = lightColorScheme(
    primary = MintPrimaryLight,
    onPrimary = MintOnPrimaryLight,
    primaryContainer = MintPrimaryContainerLight,
    onPrimaryContainer = MintOnPrimaryContainerLight,
    secondary = MintSecondaryLight,
    onSecondary = MintOnSecondaryLight,
    secondaryContainer = MintSecondaryContainerLight,
    onSecondaryContainer = MintOnSecondaryContainerLight,
    tertiary = MintTertiaryLight,
    onTertiary = MintOnTertiaryLight,
    tertiaryContainer = MintTertiaryContainerLight,
    onTertiaryContainer = MintOnTertiaryContainerLight,
    background = PearlBackgroundLight,
    onBackground = PearlOnBackgroundLight,
    surface = PearlSurfaceLight,
    onSurface = PearlOnSurfaceLight,
    surfaceVariant = PearlSurfaceVariantLight,
    onSurfaceVariant = PearlOnSurfaceVariantLight,
    outline = PearlOutlineLight,
    error = CoralErrorLight,
    onError = CoralOnErrorLight,
    errorContainer = CoralErrorContainerLight,
    onErrorContainer = CoralOnErrorContainerLight,
)

val PlongDarkColorScheme = darkColorScheme(
    primary = MintPrimaryDark,
    onPrimary = MintOnPrimaryDark,
    primaryContainer = MintPrimaryContainerDark,
    onPrimaryContainer = MintOnPrimaryContainerDark,
    secondary = MintSecondaryDark,
    onSecondary = MintOnSecondaryDark,
    secondaryContainer = MintSecondaryContainerDark,
    onSecondaryContainer = MintOnSecondaryContainerDark,
    tertiary = MintTertiaryDark,
    onTertiary = MintOnTertiaryDark,
    tertiaryContainer = MintTertiaryContainerDark,
    onTertiaryContainer = MintOnTertiaryContainerDark,
    background = SlateBackgroundDark,
    onBackground = SlateOnBackgroundDark,
    surface = SlateSurfaceDark,
    onSurface = SlateOnSurfaceDark,
    surfaceVariant = SlateSurfaceVariantDark,
    onSurfaceVariant = SlateOnSurfaceVariantDark,
    outline = SlateOutlineDark,
    error = CoralErrorDark,
    onError = CoralOnErrorDark,
    errorContainer = CoralErrorContainerDark,
    onErrorContainer = CoralOnErrorContainerDark,
)

/**
 * Extended semantic and Liquid Glass colors beyond Material 3 defaults.
 */
@Immutable
data class PlongExtendedColors(
    val auroraStart: Color,
    val auroraMiddle: Color,
    val auroraEnd: Color,
    val auroraAccentMint: Color,
    val glassSurface: Color,
    val glassSurfaceFallback: Color,
    val glassNavBarSurface: Color,
    val glassSpecularStart: Color,
    val glassSpecularEnd: Color,
    val thermalNormal: Color,
    val thermalWarm: Color,
    val thermalHot: Color,
    val safeBadgeContainer: Color,
    val safeBadgeContent: Color,
)

val PlongLightExtendedColors = PlongExtendedColors(
    auroraStart = Color(0xFFE7FAF2),
    auroraMiddle = Color(0xFFF7FCFA),
    auroraEnd = Color(0xFFEDF7F5),
    auroraAccentMint = Color(0x559DE8CC),
    glassSurface = Color(0xB8FFFFFF),
    glassSurfaceFallback = Color(0xEBFAFEFC),
    glassNavBarSurface = Color(0xF2F5FCF9),
    glassSpecularStart = Color(0xE6FFFFFF),
    glassSpecularEnd = Color(0x45B7DED0),
    thermalNormal = Color(0xFF0E7C5F),
    thermalWarm = Color(0xFF9E5500),
    thermalHot = Color(0xFFC43D3D),
    safeBadgeContainer = Color(0xFFDDF6EC),
    safeBadgeContent = Color(0xFF094E3B),
)

val PlongDarkExtendedColors = PlongExtendedColors(
    auroraStart = Color(0xFF091A16),
    auroraMiddle = Color(0xFF0B1412),
    auroraEnd = Color(0xFF0E1C1A),
    auroraAccentMint = Color(0x3332A883),
    glassSurface = Color(0x99162823),
    glassSurfaceFallback = Color(0xE0142420),
    glassNavBarSurface = Color(0xF20E1E1A),
    glassSpecularStart = Color(0x558FF2D3),
    glassSpecularEnd = Color(0x1F35574E),
    thermalNormal = Color(0xFF5FE3BA),
    thermalWarm = Color(0xFFFFC168),
    thermalHot = Color(0xFFFF8A8A),
    safeBadgeContainer = Color(0xFF143C30),
    safeBadgeContent = Color(0xFFC2F5E4),
)
