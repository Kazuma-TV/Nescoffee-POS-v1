package com.example.ui.motion

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AppTheme
import com.example.ui.theme.ResolvedMotionLevel

/**
 * Reusable dialog overlay with AnimatedVisibility using PopSpring (MediumBouncy, Low).
 * Dismissal waits for the exit animation to finish before invoking [onDismissFinished].
 */
@Composable
fun BouncyDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    onDismissFinished: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = AppTheme.colors
    val shapes = AppTheme.shapes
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
        onDismissRequest()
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

    val dialogEnter = when (motion.level) {
        ResolvedMotionLevel.MATI -> fadeIn(tween(0))
        ResolvedMotionLevel.HEMAT -> fadeIn(tween(MotionTokens.HematFadeMs, easing = FastOutSlowInEasing))
        ResolvedMotionLevel.PENUH -> scaleIn(
            initialScale = 0.86f,
            animationSpec = MotionTokens.PopSpring
        ) + fadeIn(tween(MotionTokens.FadeThroughInMs))
    }
    val dialogExit = when (motion.level) {
        ResolvedMotionLevel.MATI -> fadeOut(tween(0))
        ResolvedMotionLevel.HEMAT -> fadeOut(tween(MotionTokens.HematFadeMs, easing = FastOutSlowInEasing))
        ResolvedMotionLevel.PENUH -> scaleOut(
            targetScale = 0.88f,
            animationSpec = MotionTokens.PrimarySpring
        ) + fadeOut(tween(MotionTokens.FadeThroughOutMs))
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
        contentAlignment = Alignment.Center
    ) {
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
                        onClick = onDismissRequest
                    )
            )
        }

        AnimatedVisibility(
            visibleState = transitionState,
            enter = dialogEnter,
            exit = dialogExit
        ) {
            Surface(
                shape = shapes.dialog,
                color = colors.surface,
                shadowElevation = if (motion.level == ResolvedMotionLevel.PENUH) 8.dp else 0.dp,
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    content = content
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun BouncyDialogPreview() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(260.dp)
            .background(Color(0xFFEAECEF))
    ) {
        BouncyDialog(visible = true, onDismissRequest = {}) {
            Text("Konfirmasi tindakan dengan pegas memantul.")
        }
    }
}
