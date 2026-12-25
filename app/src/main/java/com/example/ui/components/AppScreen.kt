package com.example.ui.components

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import com.example.ui.motion.LocalAppSharedTransitionScope
import com.example.ui.motion.MotionTokens
import com.example.ui.motion.TransitionSpecs
import com.example.ui.navigation.AppNavigationController
import com.example.ui.navigation.LayerGuardRegistry
import com.example.ui.navigation.ScreenEntry
import com.example.ui.navigation.TransitionPhase
import com.example.ui.theme.AppTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Shared opaque destination root used by every tab and sub-screen.
 * - Always draws an opaque background matching the active style (KACA draws gradient + static blobs inside each screen).
 * - Exposes Modifier.testTag("screen:<routeId>") and registers with LayerGuardRegistry.
 * - When covered (!isInteractive), consumes all pointer events and removes itself from semantics.
 */
@Composable
fun AppScreen(
    routeId: String,
    layerKey: String = routeId,
    isInteractive: Boolean = true,
    isDrawn: Boolean = true,
    registerInLayerGuard: Boolean = true,
    backgroundParallaxOffsetPx: () -> Float = { 0f },
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    if (registerInLayerGuard) {
        DisposableEffect(layerKey) {
            LayerGuardRegistry.onLayerEntered(layerKey, isDrawn = isDrawn)
            onDispose {
                LayerGuardRegistry.onLayerExited(layerKey)
            }
        }
        LaunchedEffect(layerKey, isDrawn) {
            LayerGuardRegistry.onLayerDrawStateChanged(layerKey, isDrawn = isDrawn)
        }
    }

    val semanticsModifier = if (isInteractive) {
        Modifier
    } else {
        Modifier.semantics { invisibleToUser() }
    }

    AppBackgroundLayer(
        backgroundParallaxOffsetPx = backgroundParallaxOffsetPx,
        modifier = modifier
            .fillMaxSize()
            .testTag("screen:$routeId")
            .then(semanticsModifier)
    ) {
        content()
        if (!isInteractive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
            )
        }
    }
}

/**
 * Single transition renderer backed by [AppNavigationController].
 * - Renders ONLY the layers returned by [AppNavigationController.visibleLayers] (1 in IDLE, 2 during active transition).
 * - Enforces explicit z-order: push incoming > outgoing, pop leaving > revealed.
 * - Uses try/finally + an 800ms watchdog so interrupted or cancelled transitions always settle to IDLE.
 * - Predictive back updates live progress and restores clean IDLE state on cancel.
 */
@Composable
fun AppTransitionHost(
    navController: AppNavigationController,
    modifier: Modifier = Modifier,
    useSingleRootContainer: Boolean = false,
    expectedLayerKeyOverride: Pair<String, String>? = null,
    isRootOverlayActive: Boolean = false,
    content: @Composable (entry: ScreenEntry, isInteractive: Boolean) -> Unit
) {
    val motion = AppTheme.motion
    val colors = AppTheme.colors
    val progress = remember { Animatable(1f) }
    val activeId = navController.transitionId
    val phase = navController.phase
    val isTabSwitch = navController.isTabSwitch

    // Main transition driver with guaranteed try/finally settlement
    LaunchedEffect(activeId, phase) {
        if (phase == TransitionPhase.IDLE) {
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        try {
            if (motion.isOff) {
                progress.snapTo(1f)
            } else {
                progress.snapTo(0f)
                when {
                    isTabSwitch -> progress.animateTo(
                        1f,
                        tween(
                            durationMillis = if (motion.isReduced) MotionTokens.HematFadeMs else 140,
                            easing = FastOutSlowInEasing
                        )
                    )
                    motion.isReduced -> progress.animateTo(
                        1f,
                        tween(durationMillis = MotionTokens.HematFadeMs, easing = FastOutSlowInEasing)
                    )
                    else -> progress.animateTo(1f, MotionTokens.PrimarySpring)
                }
            }
        } finally {
            progress.snapTo(1f)
            navController.settleIfCurrent(activeId)
        }
    }

    // 800ms watchdog forces settle if a transition is ever stuck outside IDLE
    LaunchedEffect(activeId, phase) {
        if (phase != TransitionPhase.IDLE) {
            delay(AppNavigationController.WATCHDOG_TIMEOUT_MS)
            navController.settleIfCurrent(activeId)
        }
    }

    // LayerGuard audit 150ms after reaching IDLE (counts only composed AND drawn layers)
    val topEntry = navController.topEntry
    val expectedKey = expectedLayerKeyOverride?.first ?: if (useSingleRootContainer && navController.currentRoute == null) {
        "main_container"
    } else {
        topEntry.layerKey
    }
    val expectedRoute = expectedLayerKeyOverride?.second ?: if (useSingleRootContainer && navController.currentRoute == null) {
        "main_container"
    } else {
        topEntry.routeId
    }
    LaunchedEffect(phase, expectedKey, isRootOverlayActive, colors.style.key, colors.isDark, motion.level.name) {
        if (phase == TransitionPhase.IDLE && navController.backProgress <= 0.001f && !isRootOverlayActive) {
            delay(AppNavigationController.LAYER_GUARD_DELAY_MS)
            if (navController.phase == TransitionPhase.IDLE && navController.backProgress <= 0.001f && !isRootOverlayActive) {
                LayerGuardRegistry.auditSettled(
                    expectedLayerKey = expectedKey,
                    expectedRouteId = expectedRoute,
                    styleKey = colors.style.key,
                    colorModeKey = if (colors.isDark) "GELAP" else "TERANG",
                    motionLevelKey = motion.level.name
                )
            }
        }
    }

    // Predictive back gesture for root detail sub-screens
    if (navController.currentRoute != null && !isRootOverlayActive) {
        PredictiveBackHandler { events ->
            try {
                events.collect { event: BackEventCompat ->
                    navController.updateBackProgress(event.progress)
                }
                navController.commitPredictiveBack()
            } catch (_: CancellationException) {
                navController.cancelPredictiveBack()
            }
        }
    }

    val layers = navController.visibleLayers()
    val backProgress = navController.backProgress

    CompositionLocalProvider(LocalAppSharedTransitionScope provides null) {
        Box(modifier = modifier.fillMaxSize()) {
            layers.forEach { layer ->
                key(layer.entry.layerKey) {
                    val isInteractive = layer.isTop && phase == TransitionPhase.IDLE && backProgress <= 0.001f

                    val layerTransform = Modifier
                        .fillMaxSize()
                        .zIndex(layer.zIndex)
                        .graphicsLayer {
                            val p = if (phase == TransitionPhase.IDLE) 1f else progress.value.coerceIn(0f, 1f)
                            when {
                                phase == TransitionPhase.IDLE && backProgress > 0.001f -> {
                                    if (motion.isReduced) {
                                        translationX = 0f
                                        alpha = if (layer.isOutgoing) 1f - backProgress else 1f
                                    } else {
                                        val m = TransitionSpecs.computePredictiveBackMetrics(
                                            isOutgoing = layer.isOutgoing,
                                            backProgress = backProgress,
                                            widthPx = size.width,
                                            level = motion.level
                                        )
                                        translationX = m.translationX
                                        alpha = m.alpha
                                    }
                                }

                                phase == TransitionPhase.PUSHING && isTabSwitch -> {
                                    if (layer.isIncoming) {
                                        alpha = p
                                    } else {
                                        alpha = 1f
                                    }
                                    scaleX = 1f
                                    scaleY = 1f
                                    translationX = 0f
                                }

                                phase == TransitionPhase.PUSHING || phase == TransitionPhase.POPPING -> {
                                    if (motion.isReduced) {
                                        // 1-layer incoming GPU fade over static outgoing (no dual offscreen alpha)
                                        translationX = 0f
                                        alpha = if (layer.isIncoming) p else 1f
                                    } else {
                                        val m = TransitionSpecs.computeIosPushPopMetrics(
                                            isPush = phase == TransitionPhase.PUSHING,
                                            isIncoming = layer.isIncoming,
                                            progress = p,
                                            widthPx = size.width,
                                            level = motion.level
                                        )
                                        translationX = m.translationX
                                        alpha = m.alpha
                                    }
                                }

                                else -> {
                                    translationX = 0f
                                    alpha = 1f
                                    scaleX = 1f
                                    scaleY = 1f
                                }
                            }
                        }
                        .then(
                            if (motion.isReduced || motion.isOff) Modifier
                            else Modifier.drawWithContent {
                                drawContent()
                                val p = if (phase == TransitionPhase.IDLE) 1f else progress.value.coerceIn(0f, 1f)
                                val dimAlpha = when {
                                    phase == TransitionPhase.IDLE && backProgress > 0.001f ->
                                        TransitionSpecs.computePredictiveBackMetrics(
                                            isOutgoing = layer.isOutgoing,
                                            backProgress = backProgress,
                                            widthPx = size.width,
                                            level = motion.level
                                        ).dimAlpha
                                    (phase == TransitionPhase.PUSHING || phase == TransitionPhase.POPPING) && !isTabSwitch ->
                                        TransitionSpecs.computeIosPushPopMetrics(
                                            isPush = phase == TransitionPhase.PUSHING,
                                            isIncoming = layer.isIncoming,
                                            progress = p,
                                            widthPx = size.width,
                                            level = motion.level
                                        ).dimAlpha
                                    else -> 0f
                                }
                                if (dimAlpha > 0.001f) {
                                    drawRect(Color.Black.copy(alpha = dimAlpha))
                                }
                            }
                        )

                    Box(modifier = layerTransform) {
                        if (useSingleRootContainer && layer.entry is ScreenEntry.Tab) {
                            content(layer.entry, isInteractive)
                        } else {
                            AppScreen(
                                routeId = layer.entry.routeId,
                                layerKey = layer.entry.layerKey,
                                isInteractive = isInteractive
                            ) {
                                content(layer.entry, isInteractive)
                            }
                        }
                    }
                }
            }
        }
    }
}
