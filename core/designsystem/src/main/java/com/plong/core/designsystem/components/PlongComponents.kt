package com.plong.core.designsystem.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Single solid primary pill CTA per screen with tactile press physics (`scale 0.96f`).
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

enum class MorphCtaVisualState {
    IDLE,
    BUSY,
    CONFIRM,
    COMPLETED,
}

/**
 * High-craft morphing Primary Pill CTA for Quick Clean (PRD Section 8, FR-22):
 * "Gas Sikat!" -> progress pill "Lagi nyapu..." -> checkmark draw + 360ms particle burst -> "Mantap, Kelar!".
 * Respects [LocalReducedMotion].
 */
@Composable
fun MorphQuickCleanButton(
    visualState: MorphCtaVisualState,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }

    val targetContainer = when (visualState) {
        MorphCtaVisualState.IDLE -> MaterialTheme.colorScheme.primary
        MorphCtaVisualState.BUSY -> MaterialTheme.colorScheme.primaryContainer
        MorphCtaVisualState.CONFIRM -> MaterialTheme.colorScheme.primary
        MorphCtaVisualState.COMPLETED -> MaterialTheme.colorScheme.primary
    }
    val targetContent = when (visualState) {
        MorphCtaVisualState.BUSY -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onPrimary
    }

    val containerColor by animateColorAsState(
        targetValue = targetContainer,
        animationSpec = PlongMotionTokens.springOrReducedFade(
            reducedMotion = reducedMotion,
            springSpec = PlongMotionTokens.expressiveSpring(),
        ),
        label = "MorphCtaContainer",
    )
    val contentColor by animateColorAsState(
        targetValue = targetContent,
        animationSpec = PlongMotionTokens.springOrReducedFade(reducedMotion),
        label = "MorphCtaContent",
    )

    val celebrationProgress = remember { Animatable(0f) }
    LaunchedEffect(visualState, reducedMotion) {
        if (visualState == MorphCtaVisualState.COMPLETED) {
            if (reducedMotion) {
                celebrationProgress.snapTo(1f)
            } else {
                celebrationProgress.snapTo(0f)
                celebrationProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = PlongMotionTokens.CELEBRATION_DURATION_MS,
                        easing = FastOutSlowInEasing,
                    ),
                )
            }
        } else {
            celebrationProgress.snapTo(0f)
        }
    }

    val particleColor = MaterialTheme.colorScheme.primaryContainer

    Box(
        modifier = modifier
            .height(54.dp)
            .tactilePress(interactionSource = interactionSource, enabled = enabled)
            .clip(LiquidGlassPillShape)
            .background(if (enabled || visualState == MorphCtaVisualState.BUSY) containerColor else MaterialTheme.colorScheme.surfaceVariant)
            .semantics {
                role = Role.Button
                contentDescription = label
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // Subtle 360ms particle burst when clean completes (skipped when reduced motion is active).
        if (visualState == MorphCtaVisualState.COMPLETED && !reducedMotion && celebrationProgress.value in 0.01f..0.99f) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val p = celebrationProgress.value
                val alpha = (1f - p).coerceIn(0f, 1f)
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxRadius = size.height * 0.85f
                val count = 8
                for (i in 0 until count) {
                    val angle = (2.0 * PI * i) / count
                    val distance = maxRadius * p
                    val cx = center.x + (cos(angle) * distance * 1.45f).toFloat()
                    val cy = center.y + (sin(angle) * distance * 0.75f).toFloat()
                    drawCircle(
                        color = particleColor.copy(alpha = alpha * 0.85f),
                        radius = (4.dp.toPx() * (1f - p * 0.5f)).coerceAtLeast(1.5f),
                        center = Offset(cx, cy),
                    )
                }
            }
        }

        AnimatedContent(
            targetState = visualState to label,
            transitionSpec = {
                fadeIn(PlongMotionTokens.enterSpec(reducedMotion)) togetherWith
                    fadeOut(PlongMotionTokens.exitSpec(reducedMotion))
            },
            label = "MorphCtaInner",
        ) { (state, text) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 20.dp),
            ) {
                when (state) {
                    MorphCtaVisualState.BUSY -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.2.dp,
                            color = contentColor,
                        )
                    }

                    MorphCtaVisualState.COMPLETED -> {
                        CheckmarkDrawIcon(
                            progress = celebrationProgress.value.coerceIn(0f, 1f),
                            color = contentColor,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    else -> Unit
                }

                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (enabled || state == MorphCtaVisualState.BUSY) {
                        contentColor
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

/**
 * Animated vector-like checkmark draw canvas used in micro-celebrations (`360ms`, FR-22).
 */
@Composable
fun CheckmarkDrawIcon(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val fullPath = Path().apply {
            moveTo(size.width * 0.18f, size.height * 0.54f)
            lineTo(size.width * 0.42f, size.height * 0.78f)
            lineTo(size.width * 0.84f, size.height * 0.28f)
        }
        val segment = Path()
        val measure = PathMeasure()
        measure.setPath(fullPath, false)
        measure.getSegment(0f, measure.length * progress.coerceIn(0f, 1f), segment, true)
        drawPath(
            path = segment,
            color = color,
            style = Stroke(
                width = 2.6.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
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
 * Per-digit rolling odometer numeric text enforcing `tabular-nums` (`fontFeatureSettings = "tnum"`).
 * Unchanged digits stay locked while changing digits roll smoothly vertically; falls back to gentle
 * cross-fade when reduced motion is active.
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

    if (reducedMotion) {
        AnimatedContent(
            targetState = text,
            transitionSpec = {
                fadeIn(tween(PlongMotionTokens.REDUCED_MOTION_FADE_DURATION_MS)) togetherWith
                    fadeOut(tween(PlongMotionTokens.REDUCED_MOTION_FADE_DURATION_MS))
            },
            modifier = modifier,
            label = "PlongRollingNumericReduced",
        ) { value ->
            Text(text = value, style = tabularStyle, color = color)
        }
        return
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        text.forEachIndexed { index, char ->
            AnimatedContent(
                targetState = char,
                transitionSpec = {
                    (slideInVertically(
                        animationSpec = PlongMotionTokens.standardSpring(),
                        initialOffsetY = { it / 2 },
                    ) + fadeIn(tween(140))) togetherWith
                        (slideOutVertically(
                            animationSpec = PlongMotionTokens.standardSpring(),
                            targetOffsetY = { -it / 2 },
                        ) + fadeOut(tween(100)))
                },
                label = "PlongDigit_$index",
            ) { digit ->
                Text(
                    text = digit.toString(),
                    style = tabularStyle,
                    color = color,
                )
            }
        }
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

    val pressScale by animateFloatAsState(
        targetValue = if (isHolding && !reducedMotion) PlongMotionTokens.TACTILE_PRESS_SCALE else 1f,
        animationSpec = PlongMotionTokens.springOrReducedFade(
            reducedMotion = reducedMotion,
            springSpec = PlongMotionTokens.tactilePressSpring(),
        ),
        label = "HoldButtonScale",
    )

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
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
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
 * Friendly empty state card with calm Indonesian copywriting and 220ms animated rise-in entrance (FR-19).
 */
@Composable
fun PlongEmptyStateCard(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val reducedMotion = LocalReducedMotion.current
    val entranceProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            entranceProgress.snapTo(1f)
        } else {
            entranceProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = PlongMotionTokens.EMPTY_STATE_ENTER_DURATION_MS,
                    easing = FastOutSlowInEasing,
                ),
            )
        }
    }

    LiquidGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = entranceProgress.value
                translationY = if (reducedMotion) 0f else (1f - entranceProgress.value) * 20f
            },
    ) {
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
    LiquidGlassSurface(
        tier = LiquidGlassTier.ROW,
        modifier = modifier.fillMaxWidth(),
    ) {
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

/**
 * Shared elastic sliding segmented tab bar used across Deep Clean and Sosmed.
 * Respects [LocalReducedMotion] by switching to a fast fade/snap instead of spring sliding.
 */
@Composable
fun PlongSlidingSegmentedBar(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (labels.isEmpty()) return
    val reducedMotion = LocalReducedMotion.current
    val safeIndex = selectedIndex.coerceIn(0, labels.lastIndex)

    LiquidGlassSurface(
        tier = LiquidGlassTier.CARD,
        shape = LiquidGlassPillShape,
        modifier = modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
        ) {
            val segmentWidth = maxWidth / labels.size
            val pillOffset by animateDpAsState(
                targetValue = segmentWidth * safeIndex,
                animationSpec = PlongMotionTokens.springOrReducedFade(
                    reducedMotion = reducedMotion,
                    springSpec = PlongMotionTokens.expressiveSpring(),
                ),
                label = "PlongSegmentedPillOffset",
            )

            Box(
                modifier = Modifier
                    .offset(x = pillOffset)
                    .width(segmentWidth)
                    .height(40.dp)
                    .clip(LiquidGlassPillShape)
                    .background(MaterialTheme.colorScheme.primary),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                labels.forEachIndexed { index, label ->
                    val selected = index == safeIndex
                    val textColor by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 140),
                        label = "PlongSegmentedText_$index",
                    )
                    val interactionSource = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(LiquidGlassPillShape)
                            .semantics {
                                role = Role.Tab
                                contentDescription = label
                            }
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = { onSelect(index) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Conditional live-state indicator dot with expanding radar ring ping.
 * ONLY pass `active = true` for real active states (e.g. `SCANNING` or thermal `HOT`).
 * Never used as a decorative idle pulse (antislop-ui R-19).
 */
@Composable
fun LiveStatusRadarDot(
    color: Color,
    active: Boolean,
    modifier: Modifier = Modifier,
    dotSize: Dp = 8.dp,
) {
    val reducedMotion = LocalReducedMotion.current
    val shouldAnimate = active && !reducedMotion

    val ringProgress = if (shouldAnimate) {
        val transition = rememberInfiniteTransition(label = "PlongRadarPing")
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "PlongRadarProgress",
        )
        anim
    } else {
        0f
    }

    Canvas(modifier = modifier.size(dotSize * 2.2f)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val coreRadius = dotSize.toPx() / 2f
        if (shouldAnimate) {
            val ringRadius = coreRadius + ((size.minDimension / 2f - coreRadius) * ringProgress)
            drawCircle(
                color = color.copy(alpha = (1f - ringProgress) * 0.55f),
                radius = ringRadius,
                center = center,
                style = Stroke(width = 1.6.dp.toPx()),
            )
        }
        drawCircle(
            color = color,
            radius = coreRadius,
            center = center,
        )
    }
}
