package com.plong.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private const val TABULAR_NUMS_FEATURE = "tnum"

fun TextStyle.withTabularNums(): TextStyle = copy(fontFeatureSettings = TABULAR_NUMS_FEATURE)

val PlongTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 44.sp,
        lineHeight = 50.sp,
        letterSpacing = (-0.5).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.25).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)

/**
 * Dedicated tabular-nums (`tnum`) text styles for rolling GB counters, byte sizes,
 * and live temperature readouts so numeric digits stay horizontally stable.
 */
@Immutable
data class PlongNumericTypography(
    val displayLarge: TextStyle = PlongTypography.displayLarge.withTabularNums(),
    val displaySmall: TextStyle = PlongTypography.displaySmall.withTabularNums(),
    val headlineMedium: TextStyle = PlongTypography.headlineMedium.withTabularNums(),
    val titleLarge: TextStyle = PlongTypography.titleLarge.withTabularNums(),
    val titleMedium: TextStyle = PlongTypography.titleMedium.withTabularNums(),
    val bodyMedium: TextStyle = PlongTypography.bodyMedium.withTabularNums(),
    val bodySmall: TextStyle = PlongTypography.bodySmall.withTabularNums(),
    val labelLarge: TextStyle = PlongTypography.labelLarge.withTabularNums(),
    val labelMedium: TextStyle = PlongTypography.labelMedium.withTabularNums(),
)

val DefaultPlongNumericTypography = PlongNumericTypography()
