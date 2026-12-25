package com.example.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.ui.components.AppHapticType
import com.example.ui.components.rememberAppHaptics
import com.example.ui.theme.AppTheme
import com.example.ui.theme.ResolvedMotionLevel
import kotlinx.coroutines.launch

/**
 * Stacked swipeable cards for non-destructive queue triage (e.g. Pesanan Berjalan, Rekonsiliasi QRIS).
 * - Drag rotates up to ±15° based on offsetX / width.
 * - Threshold: |offsetX| > 35% width or velocity > 1000 dp/s.
 * - Next two cards sit underneath scaled to 0.95 and 0.90.
 * - Haptic fires once when crossing the threshold.
 * - Always renders two accessible buttons and exposes matching TalkBack customActions.
 */
@Composable
fun <T> SwipeableCardStack(
    items: List<T>,
    itemKey: (T) -> Any,
    onSwipeRight: (T) -> Unit,
    onSwipeLeft: (T) -> Unit,
    rightActionLabel: String,
    leftActionLabel: String,
    modifier: Modifier = Modifier,
    rightHintLabel: String = rightActionLabel,
    leftHintLabel: String = leftActionLabel,
    emptyContent: @Composable () -> Unit = {},
    cardContent: @Composable (T) -> Unit
) {
    if (items.isEmpty()) {
        emptyContent()
        return
    }

    val colors = AppTheme.colors
    val shapes = AppTheme.shapes
    val motion = AppTheme.motion
    val haptics = rememberAppHaptics()
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()

    val topItem = items.first()
    val visibleStack = items.take(3)
    var cardWidthPx by remember { mutableStateOf(1f) }
    var crossedThreshold by remember(itemKey(topItem)) { mutableStateOf(false) }

    val offset = remember(itemKey(topItem)) { Animatable(Offset.Zero, Offset.VectorConverter) }
    val velocityTracker = remember(itemKey(topItem)) { VelocityTracker() }

    LaunchedEffect(itemKey(topItem)) {
        offset.snapTo(Offset.Zero)
        crossedThreshold = false
    }

    fun throwOut(direction: Int, item: T) {
        scope.launch {
            offset.stop()
            val targetX = direction * cardWidthPx * 1.45f
            when (motion.level) {
                ResolvedMotionLevel.MATI -> Unit
                ResolvedMotionLevel.HEMAT -> offset.animateTo(
                    Offset(if (direction > 0) 24f else -24f, 0f),
                    tween(MotionTokens.HematFadeMs)
                )
                ResolvedMotionLevel.PENUH -> offset.animateTo(
                    Offset(targetX, offset.value.y * 0.4f),
                    tween(MotionTokens.SwipeThrowOutMs)
                )
            }
            if (direction > 0) onSwipeRight(item) else onSwipeLeft(item)
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { if (it.width > 0) cardWidthPx = it.width.toFloat() },
            contentAlignment = Alignment.TopCenter
        ) {
            visibleStack.reversed().forEachIndexed { revIdx, item ->
                val depth = (visibleStack.lastIndex - revIdx) // 0 = top, 1 = next, 2 = third
                val isTop = depth == 0
                val baseScale = when (depth) {
                    0 -> 1f
                    1 -> 0.95f
                    else -> 0.90f
                }
                val baseOffsetY = (depth * 10).dp

                key(itemKey(item)) {
                    val dragMod = if (isTop) {
                        Modifier
                            .pointerInput(itemKey(item), cardWidthPx) {
                                detectDragGestures(
                                    onDragStart = {
                                        velocityTracker.resetTracking()
                                        scope.launch { offset.stop() }
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        val next = offset.value + Offset(dragAmount.x, dragAmount.y * 0.35f)
                                        val decision = MotionTokens.resolveSwipeDecision(
                                            offsetX = next.x,
                                            widthPx = cardWidthPx,
                                            velocityX = 0f,
                                            density = density
                                        )
                                        if (decision != 0 && !crossedThreshold) {
                                            crossedThreshold = true
                                            haptics.perform(AppHapticType.LIGHT_IMPACT)
                                        } else if (decision == 0 && crossedThreshold) {
                                            crossedThreshold = false
                                        }
                                        scope.launch { offset.snapTo(next) }
                                    },
                                    onDragCancel = {
                                        scope.launch {
                                            offset.animateTo(Offset.Zero, tween(MotionTokens.HematFadeMs))
                                        }
                                    },
                                    onDragEnd = {
                                        val velX = velocityTracker.calculateVelocity().x
                                        val decision = MotionTokens.resolveSwipeDecision(
                                            offsetX = offset.value.x,
                                            widthPx = cardWidthPx,
                                            velocityX = velX,
                                            density = density
                                        )
                                        if (decision != 0) {
                                            throwOut(decision, item)
                                        } else {
                                            crossedThreshold = false
                                            scope.launch {
                                                if (motion.level == ResolvedMotionLevel.MATI) {
                                                    offset.snapTo(Offset.Zero)
                                                } else {
                                                    offset.animateTo(
                                                        Offset.Zero,
                                                        tween(MotionTokens.FadeThroughInMs)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                )
                            }
                            .semantics {
                                customActions = listOf(
                                    CustomAccessibilityAction(rightActionLabel) {
                                        throwOut(1, item)
                                        true
                                    },
                                    CustomAccessibilityAction(leftActionLabel) {
                                        throwOut(-1, item)
                                        true
                                    }
                                )
                            }
                    } else {
                        Modifier
                    }

                    Surface(
                        shape = shapes.card,
                        color = colors.surface,
                        shadowElevation = if (motion.level == ResolvedMotionLevel.PENUH) {
                            if (isTop) 4.dp else 1.dp
                        } else 0.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex((10 - depth).toFloat())
                            .padding(top = baseOffsetY)
                            .graphicsLayer {
                                if (isTop) {
                                    val ox = offset.value.x
                                    val oy = offset.value.y
                                    translationX = ox
                                    translationY = oy
                                    rotationZ = if (motion.level == ResolvedMotionLevel.PENUH) {
                                        MotionTokens.computeSwipeRotationDeg(ox, cardWidthPx)
                                    } else {
                                        0f
                                    }
                                    if (motion.level == ResolvedMotionLevel.HEMAT) {
                                        alpha = (1f - kotlin.math.abs(ox) / cardWidthPx).coerceIn(0.3f, 1f)
                                    }
                                } else {
                                    scaleX = if (motion.level == ResolvedMotionLevel.PENUH) baseScale else 1f
                                    scaleY = if (motion.level == ResolvedMotionLevel.PENUH) baseScale else 1f
                                }
                            }
                            .then(dragMod)
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            cardContent(item)
                            if (isTop) {
                                Text(
                                    text = rightHintLabel.uppercase(),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.success,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(16.dp)
                                        .graphicsLayer {
                                            val threshold = (cardWidthPx * MotionTokens.SwipeThresholdFraction).coerceAtLeast(1f)
                                            val a = (offset.value.x / threshold).coerceIn(0f, 1f)
                                            alpha = if (a > 0.05f) a else 0f
                                        }
                                )
                                Text(
                                    text = leftHintLabel.uppercase(),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.warning,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(16.dp)
                                        .graphicsLayer {
                                            val threshold = (cardWidthPx * MotionTokens.SwipeThresholdFraction).coerceAtLeast(1f)
                                            val a = (-offset.value.x / threshold).coerceIn(0f, 1f)
                                            alpha = if (a > 0.05f) a else 0f
                                        }
                                )
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = { throwOut(-1, topItem) },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("swipe_stack_left_button")
            ) {
                Text(leftActionLabel)
            }
            Button(
                onClick = { throwOut(1, topItem) },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("swipe_stack_right_button")
            ) {
                Text(rightActionLabel)
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SwipeableCardStackPreview() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFFFAFAF8))
            .padding(16.dp)
    ) {
        SwipeableCardStack(
            items = listOf("#101 Kopi Susu", "#102 Matcha Latte", "#103 Americano"),
            itemKey = { it },
            onSwipeRight = {},
            onSwipeLeft = {},
            rightActionLabel = "Selesai",
            leftActionLabel = "Lewati"
        ) { title ->
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(24.dp)
            )
        }
    }
}
