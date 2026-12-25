package com.example.ui.motion

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AppTheme
import com.example.ui.theme.ResolvedMotionLevel
import kotlinx.coroutines.launch

private val DefaultSheetShape = RoundedCornerShape(
    topStart = MotionTokens.SheetTopCornerRadiusDp.dp,
    topEnd = MotionTokens.SheetTopCornerRadiusDp.dp
)

/**
 * Pure calculator for the two-detent sheet's large-detent progress (0f..1f).
 * - At medium detent (55%) or below: returns 0f (no presenter shrink yet).
 * - Moving from medium (55%) to large (94%): linearly rises 0f -> 1f.
 * - Single-detent sheets map visible height ratio directly to 0f..1f.
 */
fun computeSheetLargeDetentProgress(
    currentOffsetY: Float,
    minOffsetPx: Float,
    mediumOffsetPx: Float,
    totalHeightPx: Float,
    twoDetents: Boolean
): Float {
    val safeTotal = totalHeightPx.coerceAtLeast(1f)
    if (!twoDetents) {
        return ((safeTotal - currentOffsetY) / safeTotal).coerceIn(0f, 1f)
    }
    val span = (mediumOffsetPx - minOffsetPx).coerceAtLeast(1f)
    return ((mediumOffsetPx - currentOffsetY) / span).coerceIn(0f, 1f)
}

/**
 * Reusable two-detent iOS-style bottom sheet (medium ~55%, large ~94%).
 * - Always uses rounded top corners (28 dp) and a drag handle.
 * - Slides with PrimarySpring; Hemat fades 120 ms; Mati snaps instantly.
 * - Interruptible via Animatable.stop() on drag start; hands release velocity to spring.
 * - Reports large-detent presenter progress (0f..1f) via [onLargeDetentProgress].
 * - Never blocks pointer input on inner content while animating.
 */
@Composable
fun AppSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    twoDetents: Boolean = true,
    initialDetent: SheetDetent = SheetDetent.MEDIUM,
    forceLargeOnly: Boolean = false,
    allowMediumDetent: Boolean = true,
    autoExpandOnIme: Boolean = true,
    largeDetentFraction: Float = MotionTokens.SheetLargeDetentFraction,
    onLargeDetentProgress: (Float) -> Unit = {},
    content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit
) {
    if (!visible) {
        LaunchedEffect(Unit) { onLargeDetentProgress(0f) }
        return
    }

    val colors = AppTheme.colors
    val motion = AppTheme.motion
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val effectiveForceLarge = forceLargeOnly || !allowMediumDetent
    val effectiveTwoDetents = twoDetents && !effectiveForceLarge
    val useStaticHeight = effectiveForceLarge || effectiveTwoDetents
    val clampedLargeFraction = largeDetentFraction.coerceIn(0.6f, 0.98f)
    val imeBottomPx = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(density)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
    ) {
        val totalHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val mediumHeightPx = totalHeightPx * MotionTokens.SheetMediumDetentFraction
        val largeHeightPx = totalHeightPx * clampedLargeFraction
        val maxSheetHeightDp = maxHeight * clampedLargeFraction
        val minOffsetPx = 0f
        val mediumOffsetPx = if (effectiveTwoDetents) (largeHeightPx - mediumHeightPx).coerceAtLeast(0f) else 0f
        val dismissOffsetPx = if (useStaticHeight) largeHeightPx else totalHeightPx
        val startTargetOffsetPx = when {
            effectiveForceLarge -> 0f
            effectiveTwoDetents && initialDetent == SheetDetent.LARGE -> minOffsetPx
            else -> mediumOffsetPx
        }
        val hematSlidePx = with(density) { 36.dp.toPx() }

        val offsetY = remember {
            Animatable(
                when (motion.level) {
                    ResolvedMotionLevel.MATI -> startTargetOffsetPx
                    ResolvedMotionLevel.HEMAT -> (startTargetOffsetPx + hematSlidePx).coerceAtMost(dismissOffsetPx)
                    ResolvedMotionLevel.PENUH -> dismissOffsetPx
                }
            )
        }
        val scrimAlpha = remember { Animatable(0f) }

        fun notifyLargeProgress(currentY: Float) {
            if (motion.level != ResolvedMotionLevel.PENUH) return
            onLargeDetentProgress(
                computeSheetLargeDetentProgress(
                    currentOffsetY = currentY,
                    minOffsetPx = minOffsetPx,
                    mediumOffsetPx = mediumOffsetPx,
                    totalHeightPx = dismissOffsetPx,
                    twoDetents = effectiveTwoDetents
                )
            )
        }

        LaunchedEffect(startTargetOffsetPx, motion.level) {
            offsetY.stop()
            scrimAlpha.stop()
            when (motion.level) {
                ResolvedMotionLevel.MATI -> {
                    offsetY.snapTo(startTargetOffsetPx)
                    scrimAlpha.snapTo(1f)
                }
                ResolvedMotionLevel.HEMAT -> {
                    launch { scrimAlpha.animateTo(1f, tween(MotionTokens.HematFadeMs, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
                    offsetY.animateTo(startTargetOffsetPx, tween(MotionTokens.HematFadeMs, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                }
                ResolvedMotionLevel.PENUH -> {
                    launch { scrimAlpha.animateTo(1f, tween(MotionTokens.FadeThroughInMs)) }
                    offsetY.animateTo(startTargetOffsetPx, MotionTokens.PrimarySpring)
                }
            }
            notifyLargeProgress(offsetY.value)
        }

        // Auto-expand MEDIUM sheet to LARGE when soft keyboard appears so form inputs stay visible
        LaunchedEffect(imeBottomPx, autoExpandOnIme, effectiveTwoDetents) {
            if (autoExpandOnIme && effectiveTwoDetents && imeBottomPx > 0 && offsetY.value > minOffsetPx + 2f) {
                offsetY.stop()
                if (motion.level == ResolvedMotionLevel.PENUH) {
                    offsetY.animateTo(minOffsetPx, MotionTokens.PrimarySpring)
                } else {
                    offsetY.snapTo(minOffsetPx)
                }
                notifyLargeProgress(offsetY.value)
            }
        }

        fun dismissAnimated(velocity: Float = 0f) {
            scope.launch {
                try {
                    offsetY.stop()
                    scrimAlpha.stop()
                    onLargeDetentProgress(0f)
                    when (motion.level) {
                        ResolvedMotionLevel.MATI -> Unit
                        ResolvedMotionLevel.HEMAT -> {
                            launch { scrimAlpha.animateTo(0f, tween(MotionTokens.HematFadeMs, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
                            offsetY.animateTo(
                                targetValue = (offsetY.value + hematSlidePx).coerceAtMost(dismissOffsetPx),
                                animationSpec = tween(MotionTokens.HematFadeMs, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                            )
                        }
                        ResolvedMotionLevel.PENUH -> {
                            launch { scrimAlpha.animateTo(0f, tween(MotionTokens.FadeThroughOutMs)) }
                            offsetY.animateTo(
                                targetValue = dismissOffsetPx,
                                animationSpec = MotionTokens.PrimarySpring,
                                initialVelocity = velocity
                            )
                        }
                    }
                } finally {
                    onLargeDetentProgress(0f)
                    onDismiss()
                }
            }
        }

        BackHandler(enabled = visible) {
            dismissAnimated()
        }

        val draggableState = rememberDraggableState { delta ->
            val next = offsetY.value + delta
            val clamped = if (next < minOffsetPx) {
                minOffsetPx + (next - minOffsetPx) * 0.25f
            } else {
                next.coerceAtMost(dismissOffsetPx)
            }
            scope.launch {
                offsetY.snapTo(clamped)
                notifyLargeProgress(clamped)
            }
        }

        // Scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = scrimAlpha.value }
                .background(colors.scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { dismissAnimated() }
                )
        )

        val surfaceSizeMod = if (useStaticHeight) {
            Modifier.height(maxSheetHeightDp)
        } else {
            Modifier.heightIn(max = maxSheetHeightDp)
        }

        Surface(
            shape = DefaultSheetShape,
            color = colors.surface,
            shadowElevation = if (motion.level == ResolvedMotionLevel.PENUH) 10.dp else 0.dp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .then(surfaceSizeMod)
                .graphicsLayer {
                    translationY = offsetY.value.coerceAtLeast(minOffsetPx - 36f)
                }
                .draggable(
                    state = draggableState,
                    orientation = Orientation.Vertical,
                    onDragStarted = {
                        scope.launch { offsetY.stop() }
                    },
                    onDragStopped = { velocity ->
                        val curr = offsetY.value
                        val dismissLine = if (effectiveForceLarge) {
                            largeHeightPx * 0.35f
                        } else {
                            mediumOffsetPx + mediumHeightPx * 0.45f
                        }
                        if (velocity > 1400f || curr > dismissLine) {
                            dismissAnimated(velocity)
                        } else if (effectiveTwoDetents) {
                            val mid = (minOffsetPx + mediumOffsetPx) / 2f
                            val target = when {
                                velocity < -700f -> minOffsetPx
                                velocity > 700f -> mediumOffsetPx
                                curr < mid -> minOffsetPx
                                else -> mediumOffsetPx
                            }
                            scope.launch {
                                offsetY.animateTo(
                                    targetValue = target,
                                    animationSpec = MotionTokens.PrimarySpring,
                                    initialVelocity = velocity
                                )
                                notifyLargeProgress(offsetY.value)
                            }
                        } else {
                            scope.launch {
                                offsetY.animateTo(0f, MotionTokens.PrimarySpring, initialVelocity = velocity)
                                notifyLargeProgress(offsetY.value)
                            }
                        }
                    }
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = if (effectiveForceLarge) 0.dp else 12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 5.dp)
                            .clip(CircleShape)
                            .background(colors.onSurfaceVariant.copy(alpha = 0.45f))
                    )
                }
                content { dismissAnimated() }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AppSheetPreview() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(320.dp)
            .background(Color(0xFFEAECEF))
    ) {
        AppSheet(visible = true, onDismiss = {}, twoDetents = false) {
            Text(
                text = "Contoh konten AppSheet",
                modifier = Modifier.padding(20.dp)
            )
        }
    }
}
