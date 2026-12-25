package com.example.ui.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Immutable
import com.example.ui.theme.ResolvedMotionLevel
import kotlin.math.abs

/**
 * Initial/target detent option for [AppSheet].
 */
enum class SheetDetent {
    MEDIUM,
    LARGE
}

typealias SheetInitialDetent = SheetDetent

/**
 * Pure detent policy contract for AppSheet callers.
 */
object SheetDetentPolicy {
    enum class SheetKind {
        PAYROLL_CALCULATION,
        PAYMENT,
        CART,
        FORM_EDITOR,
        LONG_LIST_OR_HISTORY,
        RECEIPT_PREVIEW,
        ORDER_DETAIL,
        QUICK_VARIANT_PICKER,
        COMPACT_CONFIRM
    }

    data class Spec(
        val initialDetent: SheetInitialDetent,
        val allowMediumDetent: Boolean,
        val autoExpandOnIme: Boolean
    )

    fun specFor(kind: SheetKind): Spec = when (kind) {
        SheetKind.PAYROLL_CALCULATION,
        SheetKind.PAYMENT,
        SheetKind.CART,
        SheetKind.FORM_EDITOR,
        SheetKind.LONG_LIST_OR_HISTORY,
        SheetKind.RECEIPT_PREVIEW,
        SheetKind.ORDER_DETAIL -> Spec(
            initialDetent = SheetInitialDetent.LARGE,
            allowMediumDetent = false,
            autoExpandOnIme = true
        )
        SheetKind.QUICK_VARIANT_PICKER,
        SheetKind.COMPACT_CONFIRM -> Spec(
            initialDetent = SheetInitialDetent.MEDIUM,
            allowMediumDetent = true,
            autoExpandOnIme = true
        )
    }
}

/**
 * Anchors for the slide-over Settings panel.
 */
enum class PanelAnchor {
    CLOSED,
    OPEN
}

/**
 * Computed presenter transform values for the layer sitting behind a panel or large sheet.
 */
@Immutable
data class PresenterMetrics(
    val scale: Float,
    val cornerRadiusDp: Float,
    val dimAlpha: Float
)

/**
 * Timing specification for fade-through transitions between unrelated destinations/tabs.
 */
@Immutable
data class FadeThroughSpec(
    val outDurationMs: Int,
    val inDurationMs: Int,
    val inDelayMs: Int,
    val incomingInitialScale: Float
)

/**
 * Single source of truth for the iOS-style fluid motion system.
 * All specs are hoisted constants to avoid per-frame allocations.
 */
object MotionTokens {
    // Hoisted spring & easing specs
    val PrimarySpring: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
        visibilityThreshold = 0.002f
    )

    val PopSpring: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessLow,
        visibilityThreshold = 0.002f
    )

    val AlternativeEasing: CubicBezierEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    // Durations (ms)
    const val HematFadeMs = 120
    const val FadeThroughOutMs = 90
    const val FadeThroughInMs = 210
    const val FadeThroughInDelayMs = 90
    const val SwipeThrowOutMs = 250
    const val FlipDurationMs = 500

    // Presenter ("stack over") values
    const val PresenterScale = 0.94f
    const val PresenterCornerRadiusDp = 24f
    const val PresenterDimAlpha = 0.12f

    // Bottom sheet geometry constants
    const val SheetMediumDetentFraction = 0.55f
    const val SheetLargeDetentFraction = 0.94f
    const val SheetPaymentDetentFraction = 0.95f
    const val SheetTopCornerRadiusDp = 28f

    // Push parallax values
    const val PushParallaxFraction = 0.30f
    const val PushDimAlpha = 0.10f

    // Shared parallax & gesture constants
    const val ParallaxFactor = 0.50f
    const val SwipeMaxRotationDeg = 15f
    const val SwipeThresholdFraction = 0.35f
    const val SwipeVelocityThresholdDpPerSec = 1000f

    // Peek tail & Settings panel geometry / anchor thresholds
    const val PeekTailWidthDp = 20f
    const val PeekTailHeightDp = 180f
    const val PeekTailVerticalBias = 0.55f
    const val PanelAnchorThreshold = 0.40f
    const val PanelEdgeDragStripDp = 24f

    // Pure testable helpers

    fun computeSwipeRotationDeg(offsetX: Float, widthPx: Float): Float {
        if (widthPx <= 0f) return 0f
        return ((offsetX / widthPx) * SwipeMaxRotationDeg)
            .coerceIn(-SwipeMaxRotationDeg, SwipeMaxRotationDeg)
    }

    /**
     * Returns +1 to commit right swipe, -1 to commit left swipe, or 0 to spring back.
     */
    fun resolveSwipeDecision(
        offsetX: Float,
        widthPx: Float,
        velocityX: Float,
        density: Float
    ): Int {
        val posThreshold = if (widthPx > 0f) widthPx * SwipeThresholdFraction else Float.MAX_VALUE
        val velThreshold = SwipeVelocityThresholdDpPerSec * density.coerceAtLeast(0.5f)
        return when {
            offsetX > posThreshold || velocityX > velThreshold -> 1
            offsetX < -posThreshold || velocityX < -velThreshold -> -1
            else -> 0
        }
    }

    /**
     * Resolves whether the slide-over Settings panel should settle OPEN or CLOSED.
     * [progress] is 0f (closed) to 1f (open).
     * Negative [velocityX] is dragging left (opening); positive is dragging right (closing).
     */
    fun resolvePanelAnchor(
        progress: Float,
        velocityX: Float,
        velocityThresholdPxPerSec: Float,
        positionalThreshold: Float = PanelAnchorThreshold
    ): PanelAnchor {
        val p = progress.coerceIn(0f, 1f)
        val velThreshold = abs(velocityThresholdPxPerSec).coerceAtLeast(1f)
        return when {
            velocityX <= -velThreshold -> PanelAnchor.OPEN
            velocityX >= velThreshold -> PanelAnchor.CLOSED
            p >= positionalThreshold -> PanelAnchor.OPEN
            else -> PanelAnchor.CLOSED
        }
    }

    fun computePresenterMetrics(progress: Float, level: ResolvedMotionLevel): PresenterMetrics {
        val p = progress.coerceIn(0f, 1f)
        if (level != ResolvedMotionLevel.PENUH || p <= 0f) {
            return PresenterMetrics(
                scale = 1f,
                cornerRadiusDp = 0f,
                dimAlpha = if (level == ResolvedMotionLevel.HEMAT) p * PresenterDimAlpha else 0f
            )
        }
        return PresenterMetrics(
            scale = 1f - (1f - PresenterScale) * p,
            cornerRadiusDp = PresenterCornerRadiusDp * p,
            dimAlpha = PresenterDimAlpha * p
        )
    }

    fun fadeThroughSpec(level: ResolvedMotionLevel): FadeThroughSpec = when (level) {
        ResolvedMotionLevel.PENUH -> FadeThroughSpec(
            outDurationMs = FadeThroughOutMs,
            inDurationMs = FadeThroughInMs,
            inDelayMs = FadeThroughInDelayMs,
            incomingInitialScale = PresenterScale
        )
        ResolvedMotionLevel.HEMAT -> FadeThroughSpec(
            outDurationMs = HematFadeMs,
            inDurationMs = HematFadeMs,
            inDelayMs = 0,
            incomingInitialScale = 1f
        )
        ResolvedMotionLevel.MATI -> FadeThroughSpec(
            outDurationMs = 0,
            inDurationMs = 0,
            inDelayMs = 0,
            incomingInitialScale = 1f
        )
    }
}
