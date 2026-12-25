package com.example.ui.motion

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AppTheme
import com.example.ui.theme.ResolvedMotionLevel

/**
 * Two-sided 3D flip card (0° -> 180° over 500 ms) swapping front/back at 90°
 * with counter-rotated back content so text is never mirrored.
 * Always provides a visible "Balik" button and TalkBack custom action.
 */
@Composable
fun FlipCard(
    flipped: Boolean,
    onToggleFlip: () -> Unit,
    modifier: Modifier = Modifier,
    flipLabel: String = "Balik",
    front: @Composable () -> Unit,
    back: @Composable () -> Unit
) {
    val colors = AppTheme.colors
    val shapes = AppTheme.shapes
    val motion = AppTheme.motion
    val density = LocalDensity.current.density

    val rotationState = if (motion.level == ResolvedMotionLevel.MATI) {
        null
    } else {
        animateFloatAsState(
            targetValue = if (flipped) 180f else 0f,
            animationSpec = if (motion.level == ResolvedMotionLevel.HEMAT) {
                tween(MotionTokens.HematFadeMs, easing = FastOutSlowInEasing)
            } else {
                tween(
                    durationMillis = MotionTokens.FlipDurationMs,
                    easing = MotionTokens.AlternativeEasing
                )
            },
            label = "flip_card_rotation"
        )
    }

    val showBack = if (rotationState == null) {
        flipped
    } else {
        val derivedShowBack by androidx.compose.runtime.remember {
            androidx.compose.runtime.derivedStateOf { rotationState.value > 90f }
        }
        derivedShowBack
    }

    Surface(
        shape = shapes.card,
        color = colors.surface,
        shadowElevation = if (motion.level == ResolvedMotionLevel.PENUH) 2.dp else 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(flipLabel) {
                        onToggleFlip()
                        true
                    }
                )
            }
            .then(
                if (rotationState == null) {
                    Modifier
                } else {
                    Modifier.graphicsLayer {
                        val rot = rotationState.value
                        if (motion.level == ResolvedMotionLevel.PENUH) {
                            rotationY = rot
                            cameraDistance = 12f * density
                        } else {
                            val distFromMid = kotlin.math.abs(rot - 90f) / 90f
                            alpha = distFromMid.coerceIn(0f, 1f)
                        }
                    }
                }
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (motion.level == ResolvedMotionLevel.PENUH && rotationState != null) {
                        Modifier.graphicsLayer {
                            if (rotationState.value > 90f) {
                                rotationY = 180f
                            }
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onToggleFlip,
                        modifier = Modifier.testTag("flip_card_toggle_button")
                    ) {
                        Text(
                            text = flipLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.primary
                        )
                    }
                }
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (showBack) back() else front()
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun FlipCardPreview() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFFFAFAF8))
            .padding(16.dp)
    ) {
        FlipCard(
            flipped = false,
            onToggleFlip = {},
            front = { Text("Sisi depan: Rp 1.250.000", modifier = Modifier.padding(16.dp)) },
            back = { Text("Sisi belakang: rincian perhitungan", modifier = Modifier.padding(16.dp)) }
        )
    }
}
