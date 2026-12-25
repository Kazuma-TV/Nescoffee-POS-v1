package com.example.ui.motion

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AppTheme
import com.example.ui.theme.ResolvedMotionLevel

private val DrawerOffsetSpring = spring<IntOffset>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
    visibilityThreshold = IntOffset(1, 1)
)
private val DrawerEndShape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
private val DrawerStartShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp)

/**
 * Reusable slide-in side drawer using AnimatedVisibility with PrimarySpring slide,
 * scrim fade, BackHandler, and tap-outside dismissal. Used for filter and export panels.
 * Dismissal waits for the exit animation to complete before invoking [onDismissFinished].
 */
@Composable
fun AppSideDrawer(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    fromEnd: Boolean = true,
    onDismissFinished: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion
    val transitionState = remember { MutableTransitionState(false) }
    transitionState.targetState = visible

    LaunchedEffect(transitionState.currentState, transitionState.targetState, transitionState.isIdle) {
        if (!transitionState.currentState && !transitionState.targetState && transitionState.isIdle) {
            onDismissFinished()
        }
    }

    if (!transitionState.currentState && !transitionState.targetState) {
        return
    }

    BackHandler(enabled = visible) {
        onDismiss()
    }

    val scrimEnter = when (motion.level) {
        ResolvedMotionLevel.MATI -> fadeIn(tween(0))
        ResolvedMotionLevel.HEMAT -> fadeIn(tween(MotionTokens.HematFadeMs, easing = FastOutSlowInEasing))
        ResolvedMotionLevel.PENUH -> fadeIn(tween(MotionTokens.FadeThroughInMs))
    }
    val scrimExit = when (motion.level) {
        ResolvedMotionLevel.MATI -> fadeOut(tween(0))
        ResolvedMotionLevel.HEMAT -> fadeOut(tween(MotionTokens.HematFadeMs, easing = FastOutSlowInEasing))
        ResolvedMotionLevel.PENUH -> fadeOut(tween(MotionTokens.FadeThroughOutMs))
    }

    val panelEnter = when (motion.level) {
        ResolvedMotionLevel.MATI -> fadeIn(tween(0))
        ResolvedMotionLevel.HEMAT -> fadeIn(tween(MotionTokens.HematFadeMs, easing = FastOutSlowInEasing))
        ResolvedMotionLevel.PENUH -> slideInHorizontally(animationSpec = DrawerOffsetSpring) { fullW ->
            if (fromEnd) fullW else -fullW
        }
    }
    val panelExit = when (motion.level) {
        ResolvedMotionLevel.MATI -> fadeOut(tween(0))
        ResolvedMotionLevel.HEMAT -> fadeOut(tween(MotionTokens.HematFadeMs, easing = FastOutSlowInEasing))
        ResolvedMotionLevel.PENUH -> slideOutHorizontally(animationSpec = DrawerOffsetSpring) { fullW ->
            if (fromEnd) fullW else -fullW
        }
    }

    val panelShape = if (fromEnd) DrawerEndShape else DrawerStartShape

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visibleState = transitionState,
            enter = scrimEnter,
            exit = scrimExit
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.scrim)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }

        AnimatedVisibility(
            visibleState = transitionState,
            enter = panelEnter,
            exit = panelExit,
            modifier = Modifier.align(if (fromEnd) Alignment.CenterEnd else Alignment.CenterStart)
        ) {
            Surface(
                shape = panelShape,
                color = colors.surface,
                shadowElevation = if (motion.level == ResolvedMotionLevel.PENUH) 10.dp else 0.dp,
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.82f)
                    .widthIn(max = 340.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    content = content
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AppSideDrawerPreview() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(280.dp)
            .background(Color(0xFFEAECEF))
    ) {
        AppSideDrawer(visible = true, onDismiss = {}) {
            Text("Panel Filter & Ekspor")
        }
    }
}
