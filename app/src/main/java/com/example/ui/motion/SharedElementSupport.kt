package com.example.ui.motion

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import com.example.ui.theme.AppTheme
import com.example.ui.theme.ResolvedMotionLevel

/**
 * Ambient scopes enabling optional SharedTransitionLayout container transforms
 * without coupling every screen signature to experimental scope receivers.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalAppSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

val LocalAppAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * Attaches a shared-bounds container transform when inside a SharedTransitionLayout +
 * AnimatedVisibilityScope AND Animasi level is PENUH.
 * Automatically becomes a zero-cost no-op in HEMAT / MATI per motion rules.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.appSharedBounds(
    key: String,
    skipLookaheadResize: Boolean = true
): Modifier {
    val level = AppTheme.motion.level
    if (level != ResolvedMotionLevel.PENUH) return this
    val sharedScope = LocalAppSharedTransitionScope.current
    val animatedScope = LocalAppAnimatedVisibilityScope.current
    if (sharedScope == null || animatedScope == null) {
        return this
    }
    return with(sharedScope) {
        val base = this@appSharedBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = animatedScope,
            resizeMode = if (skipLookaheadResize) {
                SharedTransitionScope.ResizeMode.scaleToBounds()
            } else {
                SharedTransitionScope.ResizeMode.RemeasureToBounds
            }
        )
        if (skipLookaheadResize) base.skipToLookaheadSize() else base
    }
}

/**
 * Attaches a shared-element transform for titles/icons inside a transforming card.
 * Automatically becomes a zero-cost no-op in HEMAT / MATI.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.appSharedElement(key: String): Modifier {
    val level = AppTheme.motion.level
    if (level != ResolvedMotionLevel.PENUH) return this
    val sharedScope = LocalAppSharedTransitionScope.current
    val animatedScope = LocalAppAnimatedVisibilityScope.current
    if (sharedScope == null || animatedScope == null) {
        return this
    }
    return with(sharedScope) {
        this@appSharedElement.sharedElement(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = animatedScope
        )
    }
}

/**
 * Keeps top/bottom bars floating cleanly above shared-element transitions so they never flicker
 * or get occluded behind transforming cards.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedOverlayBar(zIndexInOverlay: Float = 1f): Modifier {
    val level = AppTheme.motion.level
    if (level != ResolvedMotionLevel.PENUH) return this
    val sharedScope = LocalAppSharedTransitionScope.current
    if (sharedScope == null) {
        return this
    }
    return with(sharedScope) {
        this@sharedOverlayBar.renderInSharedTransitionScopeOverlay(
            zIndexInOverlay = zIndexInOverlay
        )
    }
}
