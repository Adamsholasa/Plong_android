package com.plong.core.designsystem.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.plong.core.designsystem.motion.LocalReducedMotion
import com.plong.core.designsystem.motion.PlongMotionTokens
import com.plong.core.designsystem.motion.tactilePress
import com.plong.core.designsystem.theme.PlongTheme
import com.plong.core.designsystem.theme.withTabularNums
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Single solid primary pill CTA per screen with tactile press physics.
 */
@Composable
fun PlongPrimaryPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = LiquidGlassPillShape,
        interactionSource = interactionSource,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
        modifier = modifier
            .height(52.dp)
            .tactilePress(interactionSource = interactionSource, enabled = enabled),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

/**
 * Reassuring safety badge placed near destructive or scan actions ("Tenang, foto & chat aman kok").
 */
@Composable
fun SafetyReassuranceBadge(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = PlongTheme.colors
    Row(
        modifier = modifier
            .clip(LiquidGlassPillShape)
            .background(colors.safeBadgeContainer)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Shield,
            contentDescription = null,
            tint = colors.safeBadgeContent,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = colors.safeBadgeContent,
        )
    }
}

/**
 * Rolling odometer-style numeric text enforcing `tabular-nums`.
 * Falls back to gentle cross-fade when reduced motion is active.
 */
@Composable
fun RollingNumericText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = LocalReducedMotion.current
    val tabularStyle = remember(style) { style.withTabularNums() }

    AnimatedContent(
        targetState = text,
        transitionSpec = {
            if (reducedMotion) {
                fadeIn(tween(PlongMotionTokens.REDUCED_MOTION_FADE_DURATION_MS)) togetherWith
                    fadeOut(tween(PlongMotionTokens.REDUCED_MOTION_FADE_DURATION_MS))
            } else {
                (slideInVertically(
                    animationSpec = PlongMotionTokens.standardSpring(),
                    initialOffsetY = { it / 2 },
                ) + fadeIn(tween(140))) togetherWith
                    (slideOutVertically(
                        animationSpec = PlongMotionTokens.standardSpring(),
                        targetOffsetY = { -it / 2 },
                    ) + fadeOut(tween(110)))
            }
        },
        modifier = modifier,
        label = "PlongRollingNumericText",
    ) { value ->
        Text(
            text = value,
            style = tabularStyle,
            color = color,
        )
    }
}

/**
 * Mandatory Hold-to-Confirm (1.2s) button for permanent deletion in Deep Clean & Sosmed (FR-07).
 * Fills progressively while held and smoothly drains back if released before reaching 100%.
 */
@Composable
fun HoldToConfirmButton(
    label: String,
    holdingLabel: String,
    enabled: Boolean,
    onConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
    holdDurationMs: Int = PlongMotionTokens.HOLD_TO_CONFIRM_DURATION_MS,
) {
    val reducedMotion = LocalReducedMotion.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    var isHolding by remember { mutableStateOf(false) }

    val baseColor = if (enabled) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val fillColor = MaterialTheme.colorScheme.error
    val textColor = if (enabled) {
        if (progress.value > 0.45f) {
            MaterialTheme.colorScheme.onError
        } else {
            MaterialTheme.colorScheme.onErrorContainer
        }
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = modifier
            .height(54.dp)
            .clip(LiquidGlassPillShape)
            .background(baseColor)
            .semantics {
                role = Role.Button
                contentDescription = "$label. Tahan selama 1,2 detik untuk konfirmasi hapus permanen."
            }
            .pointerInput(enabled, holdDurationMs, onConfirmed) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        isHolding = true
                        val holdJob = scope.launch {
                            try {
                                progress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = holdDurationMs,
                                        easing = LinearEasing,
                                    ),
                                )
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onConfirmed()
                                progress.snapTo(0f)
                            } catch (_: CancellationException) {
                                // Released early — drain back below.
                            }
                        }

                        val released = tryAwaitRelease()
                        isHolding = false
                        if (holdJob.isActive) {
                            holdJob.cancel()
                        }
                        if (released && progress.value > 0f) {
                            scope.launch {
                                progress.animateTo(
                                    targetValue = 0f,
                                    animationSpec = if (reducedMotion) {
                                        tween(PlongMotionTokens.REDUCED_MOTION_FADE_DURATION_MS)
                                    } else {
                                        tween(durationMillis = 220)
                                    },
                                )
                            }
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .fillMaxWidth(progress.value.coerceIn(0f, 1f))
                .background(fillColor),
        )
        Text(
            text = if (isHolding) holdingLabel else label,
            style = MaterialTheme.typography.labelLarge,
            color = textColor,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
    }
}

/**
 * Shimmer skeleton block keeping exact dimensions for zero-layout-shift loading states (FR-19).
 */
@Composable
fun ShimmerBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
) {
    val reducedMotion = LocalReducedMotion.current
    val base = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    val highlight = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)

    if (reducedMotion) {
        Box(
            modifier = modifier
                .clip(shape)
                .background(base),
        )
        return
    }

    val transition = rememberInfiniteTransition(label = "PlongShimmer")
    val translate by transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "PlongShimmerOffset",
    )

    val brush = Brush.linearGradient(
        colors = listOf(base, highlight, base),
        start = Offset(translate, 0f),
        end = Offset(translate + 280f, 160f),
    )

    Box(
        modifier = modifier
            .clip(shape)
            .background(brush),
    )
}

/**
 * Horizontal micro-shake wrapper (±6dp, 300ms) triggered on permission denied or error states (FR-19).
 */
@Composable
fun ErrorShakeContainer(
    shakeTrigger: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val reducedMotion = LocalReducedMotion.current
    val offsetX = remember { Animatable(0f) }

    LaunchedEffect(shakeTrigger) {
        if (shakeTrigger > 0 && !reducedMotion) {
            val sequence = listOf(-6f, 6f, -5f, 5f, -3f, 0f)
            val stepMs = PlongMotionTokens.ERROR_SHAKE_DURATION_MS / sequence.size
            sequence.forEach { targetDp ->
                offsetX.animateTo(targetDp, tween(durationMillis = stepMs))
            }
        }
    }

    Box(
        modifier = modifier.offset {
            IntOffset(x = offsetX.value.dp.toPx().roundToInt(), y = 0)
        },
    ) {
        content()
    }
}

/**
 * Friendly empty state card with calm Indonesian copywriting (FR-19).
 */
@Composable
fun PlongEmptyStateCard(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    LiquidGlassSurface(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(4.dp))
                PlongPrimaryPillButton(
                    text = actionLabel,
                    onClick = onAction,
                )
            }
        }
    }
}

@Composable
fun LiquidGlassSkeletonRow(
    modifier: Modifier = Modifier,
    height: Dp = 72.dp,
) {
    LiquidGlassSurface(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShimmerBox(
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(12.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ShimmerBox(modifier = Modifier.fillMaxWidth(0.62f).height(14.dp))
                ShimmerBox(modifier = Modifier.fillMaxWidth(0.38f).height(12.dp))
            }
            ShimmerBox(modifier = Modifier.width(56.dp).height(14.dp))
        }
    }
}
