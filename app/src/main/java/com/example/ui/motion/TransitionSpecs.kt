package com.example.ui.motion

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Immutable
import com.example.ui.theme.ResolvedMotionLevel

/**
 * Spatial axis for Shared Axis transitions across sibling tabs, segments, and sub-steps.
 */
enum class SharedAxis {
    X,
    Y,
    Z
}

/**
 * Pure GPU layer transform values for iOS-style push/pop and predictive back transitions.
 */
@Immutable
data class PushPopLayerMetrics(
    val translationX: Float,
    val alpha: Float,
    val dimAlpha: Float,
    val zIndex: Float
)

/**
 * Reusable Phase 3 transition specs and pure testable transform calculators.
 * Strictly obeys PENUH / HEMAT (120 ms fades only) / MATI (instant).
 */
object TransitionSpecs {
    const val SharedAxisOffsetFraction = 0.18f
    const val SharedAxisZScaleIn = 0.92f
    const val SharedAxisZScaleOut = 1.08f
    const val SharedAxisDurationMs = 260

    /**
     * Computes GPU transform metrics for a layer during an iOS-style push or pop transition.
     * - Incoming (push): slides in from right (width -> 0) on z=1.
     * - Outgoing (push): shifts left by 30% of width and dims by 10% black on z=0.
     * - Outgoing (pop): slides out to right (0 -> width) on z=1.
     * - Incoming (pop): shifts back from -30% width to 0 and brightens from 10% dim to 0 on z=0.
     */
    fun computeIosPushPopMetrics(
        isPush: Boolean,
        isIncoming: Boolean,
        progress: Float,
        widthPx: Float,
        level: ResolvedMotionLevel
    ): PushPopLayerMetrics {
        val p = progress.coerceIn(0f, 1f)
        val z = when {
            isPush && isIncoming -> 1f
            isPush && !isIncoming -> 0f
            !isPush && !isIncoming -> 1f
            else -> 0f
        }
        return when (level) {
            ResolvedMotionLevel.MATI -> PushPopLayerMetrics(
                translationX = 0f,
                alpha = if (isIncoming) 1f else 0f,
                dimAlpha = 0f,
                zIndex = z
            )
            ResolvedMotionLevel.HEMAT -> PushPopLayerMetrics(
                translationX = 0f,
                alpha = if (isIncoming) p else 1f - p,
                dimAlpha = 0f,
                zIndex = z
            )
            ResolvedMotionLevel.PENUH -> {
                val shiftPx = widthPx * MotionTokens.PushParallaxFraction
                if (isPush) {
                    if (isIncoming) {
                        PushPopLayerMetrics(
                            translationX = widthPx * (1f - p),
                            alpha = 1f,
                            dimAlpha = 0f,
                            zIndex = 1f
                        )
                    } else {
                        PushPopLayerMetrics(
                            translationX = -shiftPx * p,
                            alpha = 1f,
                            dimAlpha = MotionTokens.PushDimAlpha * p,
                            zIndex = 0f
                        )
                    }
                } else {
                    if (!isIncoming) {
                        PushPopLayerMetrics(
                            translationX = widthPx * p,
                            alpha = 1f,
                            dimAlpha = 0f,
                            zIndex = 1f
                        )
                    } else {
                        PushPopLayerMetrics(
                            translationX = -shiftPx * (1f - p),
                            alpha = 1f,
                            dimAlpha = MotionTokens.PushDimAlpha * (1f - p),
                            zIndex = 0f
                        )
                    }
                }
            }
        }
    }

    /**
     * Computes live GPU metrics during a predictive back gesture (0f -> 1f).
     */
    fun computePredictiveBackMetrics(
        isOutgoing: Boolean,
        backProgress: Float,
        widthPx: Float,
        level: ResolvedMotionLevel
    ): PushPopLayerMetrics = computeIosPushPopMetrics(
        isPush = false,
        isIncoming = !isOutgoing,
        progress = backProgress,
        widthPx = widthPx,
        level = level
    )

    fun sharedAxisEnterTransition(
        axis: SharedAxis,
        forward: Boolean,
        level: ResolvedMotionLevel
    ): EnterTransition = when (level) {
        ResolvedMotionLevel.MATI -> EnterTransition.None
        ResolvedMotionLevel.HEMAT -> fadeIn(tween(MotionTokens.HematFadeMs))
        ResolvedMotionLevel.PENUH -> {
            val dir = if (forward) 1 else -1
            when (axis) {
                SharedAxis.X -> slideInHorizontally(
                    animationSpec = tween(SharedAxisDurationMs, easing = MotionTokens.AlternativeEasing)
                ) { width -> (width * SharedAxisOffsetFraction * dir).toInt() } +
                    fadeIn(tween(MotionTokens.FadeThroughInMs, delayMillis = 40))

                SharedAxis.Y -> slideInVertically(
                    animationSpec = tween(SharedAxisDurationMs, easing = MotionTokens.AlternativeEasing)
                ) { height -> (height * SharedAxisOffsetFraction * dir).toInt() } +
                    fadeIn(tween(MotionTokens.FadeThroughInMs, delayMillis = 40))

                SharedAxis.Z -> scaleIn(
                    initialScale = if (forward) SharedAxisZScaleIn else SharedAxisZScaleOut,
                    animationSpec = tween(SharedAxisDurationMs, easing = MotionTokens.AlternativeEasing)
                ) + fadeIn(tween(MotionTokens.FadeThroughInMs, delayMillis = 40))
            }
        }
    }

    fun sharedAxisExitTransition(
        axis: SharedAxis,
        forward: Boolean,
        level: ResolvedMotionLevel
    ): ExitTransition = when (level) {
        ResolvedMotionLevel.MATI -> ExitTransition.None
        ResolvedMotionLevel.HEMAT -> fadeOut(tween(MotionTokens.HematFadeMs))
        ResolvedMotionLevel.PENUH -> {
            val dir = if (forward) -1 else 1
            when (axis) {
                SharedAxis.X -> slideOutHorizontally(
                    animationSpec = tween(SharedAxisDurationMs, easing = MotionTokens.AlternativeEasing)
                ) { width -> (width * SharedAxisOffsetFraction * dir).toInt() } +
                    fadeOut(tween(MotionTokens.FadeThroughOutMs))

                SharedAxis.Y -> slideOutVertically(
                    animationSpec = tween(SharedAxisDurationMs, easing = MotionTokens.AlternativeEasing)
                ) { height -> (height * SharedAxisOffsetFraction * dir).toInt() } +
                    fadeOut(tween(MotionTokens.FadeThroughOutMs))

                SharedAxis.Z -> scaleOut(
                    targetScale = if (forward) SharedAxisZScaleOut else SharedAxisZScaleIn,
                    animationSpec = tween(SharedAxisDurationMs, easing = MotionTokens.AlternativeEasing)
                ) + fadeOut(tween(MotionTokens.FadeThroughOutMs))
            }
        }
    }

    fun sharedAxisContentTransform(
        axis: SharedAxis,
        forward: Boolean,
        level: ResolvedMotionLevel
    ): ContentTransform =
        sharedAxisEnterTransition(axis, forward, level) togetherWith
            sharedAxisExitTransition(axis, forward, level)

    /**
     * Fade-through transition matching MotionTokens:
     * - PENUH: 90 ms fadeOut, 210 ms fadeIn delayed 90 ms with scaleIn(0.94).
     * - HEMAT: 120 ms fade only.
     * - MATI: instant.
     */
    fun fadeThroughContentTransform(level: ResolvedMotionLevel): ContentTransform {
        val spec = MotionTokens.fadeThroughSpec(level)
        if (level == ResolvedMotionLevel.MATI) {
            return EnterTransition.None togetherWith ExitTransition.None
        }
        val enter = if (spec.incomingInitialScale < 1f) {
            fadeIn(tween(spec.inDurationMs, delayMillis = spec.inDelayMs)) +
                scaleIn(
                    initialScale = spec.incomingInitialScale,
                    animationSpec = tween(
                        spec.inDurationMs,
                        delayMillis = spec.inDelayMs,
                        easing = MotionTokens.AlternativeEasing
                    )
                )
        } else {
            fadeIn(tween(spec.inDurationMs, delayMillis = spec.inDelayMs))
        }
        val exit = fadeOut(tween(spec.outDurationMs))
        return enter togetherWith exit
    }
}
