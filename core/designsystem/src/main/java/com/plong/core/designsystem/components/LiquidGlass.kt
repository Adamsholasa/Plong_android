package com.plong.core.designsystem.components

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.plong.core.designsystem.theme.PlongTheme

/**
 * Determines whether the device supports RenderEffect-backed glass blur smoothly.
 * Devices running Android < 12 (API < 31) or reporting low-RAM automatically fall back
 * to a lightweight translucent pearl tint without RenderEffect (NFR-02).
 */
object LiquidGlassCapabilities {

    fun supportsRenderEffect(
        sdkInt: Int = Build.VERSION.SDK_INT,
        isLowRamDevice: Boolean = false,
    ): Boolean = sdkInt >= Build.VERSION_CODES.S && !isLowRamDevice

    fun isLowRamDevice(context: Context): Boolean {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        return activityManager?.isLowRamDevice ?: false
    }
}

val LocalSupportsLiquidGlassBlur = staticCompositionLocalOf { false }

val LiquidGlassCardShape: Shape = RoundedCornerShape(24.dp)
val LiquidGlassPillShape: Shape = RoundedCornerShape(percent = 50)

/**
 * Pastel mint-white (Light) / deep emerald-slate (Dark) aurora backdrop canvas.
 */
@Composable
fun AuroraBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = PlongTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        colors.auroraStart,
                        colors.auroraMiddle,
                        colors.auroraEnd,
                    ),
                ),
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        colors.auroraAccentMint,
                        colors.auroraAccentMint.copy(alpha = 0f),
                    ),
                    center = Offset(x = size.width * 0.85f, y = size.height * 0.12f),
                    radius = size.minDimension * 0.75f,
                ),
                center = Offset(x = size.width * 0.85f, y = size.height * 0.12f),
                radius = size.minDimension * 0.75f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        colors.auroraAccentMint.copy(alpha = 0.25f),
                        colors.auroraAccentMint.copy(alpha = 0f),
                    ),
                    center = Offset(x = size.width * 0.15f, y = size.height * 0.82f),
                    radius = size.minDimension * 0.65f,
                ),
                center = Offset(x = size.width * 0.15f, y = size.height * 0.82f),
                radius = size.minDimension * 0.65f,
            )
        }
        content()
    }
}

/**
 * Liquid Glass container with a crisp 1px specular highlight border.
 *
 * - On API 31+ (non-low-RAM), applies a bounded blur to the frosted backdrop layer only so
 *   foreground text remains sharp with >= 4.5:1 contrast.
 * - On API 26–30 or low-RAM devices, skips RenderEffect entirely and renders a lightweight
 *   frosted semi-transparent pearl surface to maintain 60 fps.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = LiquidGlassCardShape,
    blurRadius: Dp = 14.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = PlongTheme.colors
    val supportsBlur = LocalSupportsLiquidGlassBlur.current
    val onePixelBorder = with(LocalDensity.current) { 1f.toDp() }
    val specularBrush = Brush.linearGradient(
        colors = listOf(
            colors.glassSpecularStart,
            colors.glassSpecularEnd,
        ),
    )

    Box(
        modifier = modifier
            .clip(shape)
            .border(
                width = onePixelBorder,
                brush = specularBrush,
                shape = shape,
            ),
    ) {
        val backdropModifier = if (supportsBlur && blurRadius > 0.dp) {
            Modifier
                .matchParentSize()
                .blur(radius = blurRadius, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                .background(colors.glassSurface)
        } else {
            Modifier
                .matchParentSize()
                .background(colors.glassSurfaceFallback)
        }

        Box(modifier = backdropModifier)
        content()
    }
}
