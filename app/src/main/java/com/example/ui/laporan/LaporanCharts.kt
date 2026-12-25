package com.example.ui.laporan

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.AppGlassBox
import com.example.ui.components.AppHapticType
import com.example.ui.components.ReceiptCard
import com.example.ui.components.rememberAppHaptics
import com.example.ui.theme.AppStyle
import com.example.ui.theme.AppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@androidx.compose.runtime.Immutable
data class ChartBarPoint(
    val label: String,
    val value: Long
)

/**
 * Theme-aware flat bar chart with:
 * - baseline grow animation + 20 ms stagger on first appearance
 * - smooth morph by index on data/metric change
 * - interactive touch/drag scrubbing with vertical guide line, value bubble & haptic tick per bar
 */
@Composable
fun FlatBarChartCard(
    title: String,
    subtitle: String,
    bars: List<ChartBarPoint>,
    barColor: Color? = null,
    valueFormatter: (Long) -> String = { it.toString() },
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion
    val haptics = rememberAppHaptics()
    val resolvedBarColor = barColor ?: colors.primary
    val textMeasurer = rememberTextMeasurer()

    val rawMax = bars.maxOfOrNull { it.value } ?: 0L
    val rawMin = bars.minOfOrNull { it.value } ?: 0L
    val maxVal = rawMax.coerceAtLeast(if (rawMin < 0L) 0L else 1L)
    val minVal = rawMin.coerceAtMost(0L)
    val span = (maxVal - minVal).coerceAtLeast(1L)

    // Animated height multiplier per bar index (staggered on first appearance, morphed on updates)
    val animValues = remember(bars.size) { List(bars.size) { Animatable(if (motion.isOff) 1f else 0f) } }
    LaunchedEffect(bars, motion.level) {
        bars.forEachIndexed { idx, point ->
            val targetRatio = point.value.toFloat() / span.toFloat()
            val anim = animValues.getOrNull(idx) ?: return@forEachIndexed
            if (motion.isOff) {
                anim.snapTo(targetRatio)
            } else {
                launch {
                    if (motion.enableStagger && anim.value == 0f) {
                        delay((idx * 20L).coerceAtMost(240L))
                    }
                    anim.animateTo(
                        targetValue = targetRatio,
                        animationSpec = if (motion.isReduced) tween(120) else motion.smoothSpring
                    )
                }
            }
        }
    }

    var scrubbedIndex by remember(bars.size) { mutableIntStateOf(-1) }
    var isScrubbing by remember { mutableStateOf(false) }

    ReceiptCard(
        modifier = modifier.fillMaxWidth(),
        isMoneyCard = true
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }

            if (isScrubbing && scrubbedIndex in bars.indices) {
                val pt = bars[scrubbedIndex]
                Spacer(modifier = Modifier.height(6.dp))
                AppGlassBox(
                    shape = AppTheme.shapes.chip,
                    tintColor = colors.surfaceAlt
                ) {
                    Text(
                        text = "${pt.label}: ${valueFormatter(pt.value)}",
                        style = MaterialTheme.typography.labelLarge.merge(AppTheme.moneyTextStyle),
                        color = colors.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (bars.isEmpty() || bars.all { it.value == 0L }) {
                Text(
                    text = "Belum ada penjualan di periode ini",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
            } else {
                val moneyFontFamily = AppTheme.moneyTextStyle.fontFamily
                val axisTextStyle = remember(moneyFontFamily, colors.onSurface) {
                    TextStyle(
                        fontFamily = moneyFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                        color = colors.onSurface
                    )
                }
                val barRadiusDp = if (colors.style == AppStyle.KLASIK) 0.dp else 4.dp
                val labelStep = remember(bars.size) {
                    when {
                        bars.size <= 8 -> 1
                        bars.size <= 16 -> 2
                        bars.size <= 24 -> 3
                        else -> 5
                    }
                }
                val maxLayout = remember(textMeasurer, maxVal, axisTextStyle, valueFormatter) {
                    textMeasurer.measure(valueFormatter(maxVal), axisTextStyle)
                }
                val zeroLayout = remember(textMeasurer, axisTextStyle) {
                    textMeasurer.measure("0", axisTextStyle)
                }
                val minLayout = remember(textMeasurer, minVal, axisTextStyle, valueFormatter) {
                    if (minVal < 0L) textMeasurer.measure(valueFormatter(minVal), axisTextStyle) else null
                }
                val midVal = if (minVal == 0L) maxVal / 2L else 0L
                val midLayout = remember(textMeasurer, minVal, maxVal, midVal, axisTextStyle, valueFormatter) {
                    if (minVal == 0L && midVal > 0L && midVal < maxVal) {
                        textMeasurer.measure(valueFormatter(midVal), axisTextStyle)
                    } else null
                }
                val widestLabel = remember(maxLayout, zeroLayout, minLayout, midLayout) {
                    maxOf(
                        maxLayout.size.width,
                        zeroLayout.size.width,
                        minLayout?.size?.width ?: 0,
                        midLayout?.size?.width ?: 0
                    )
                }
                val barLabelLayouts = remember(textMeasurer, bars, labelStep, axisTextStyle) {
                    val lastIdx = bars.lastIndex
                    Array(bars.size) { idx ->
                        if (idx % labelStep == 0 || idx == lastIdx) {
                            textMeasurer.measure(bars[idx].label, axisTextStyle)
                        } else null
                    }
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .pointerInput(bars) {
                            fun pickIndex(x: Float) {
                                val approxLeft = 42.dp.toPx()
                                val chartW = (size.width - approxLeft).coerceAtLeast(1f)
                                val rel = ((x - approxLeft) / chartW).coerceIn(0f, 0.999f)
                                val idx = (rel * bars.size).toInt().coerceIn(0, bars.lastIndex)
                                if (idx != scrubbedIndex) {
                                    scrubbedIndex = idx
                                    haptics.perform(AppHapticType.SELECTION)
                                }
                            }
                            detectTapGestures(
                                onPress = { pos ->
                                    isScrubbing = true
                                    pickIndex(pos.x)
                                    tryAwaitRelease()
                                    isScrubbing = false
                                    scrubbedIndex = -1
                                }
                            )
                        }
                        .pointerInput(bars) {
                            detectHorizontalDragGestures(
                                onDragStart = { pos ->
                                    isScrubbing = true
                                    val approxLeft = 42.dp.toPx()
                                    val chartW = (size.width - approxLeft).coerceAtLeast(1f)
                                    val rel = ((pos.x - approxLeft) / chartW).coerceIn(0f, 0.999f)
                                    val idx = (rel * bars.size).toInt().coerceIn(0, bars.lastIndex)
                                    scrubbedIndex = idx
                                    haptics.perform(AppHapticType.SELECTION)
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    val approxLeft = 42.dp.toPx()
                                    val chartW = (size.width - approxLeft).coerceAtLeast(1f)
                                    val rel = ((change.position.x - approxLeft) / chartW).coerceIn(0f, 0.999f)
                                    val idx = (rel * bars.size).toInt().coerceIn(0, bars.lastIndex)
                                    if (idx != scrubbedIndex) {
                                        scrubbedIndex = idx
                                        haptics.perform(AppHapticType.SELECTION)
                                    }
                                },
                                onDragEnd = {
                                    isScrubbing = false
                                    scrubbedIndex = -1
                                },
                                onDragCancel = {
                                    isScrubbing = false
                                    scrubbedIndex = -1
                                }
                            )
                        }
                ) {
                    val leftPadding = maxOf(34.dp.toPx(), widestLabel + 8.dp.toPx())
                    val bottomPadding = 24.dp.toPx()
                    val topPadding = 12.dp.toPx()
                    val chartWidth = (size.width - leftPadding).coerceAtLeast(1f)
                    val chartHeight = (size.height - bottomPadding - topPadding).coerceAtLeast(1f)

                    val zeroRatioFromTop = maxVal.toFloat() / span.toFloat()
                    val zeroY = topPadding + chartHeight * zeroRatioFromTop
                    val axisStrokePx = 1.5.dp.toPx()
                    val labelGapPx = 6.dp.toPx()
                    val barRadiusPx = barRadiusDp.toPx()
                    val cornerRadius = CornerRadius(barRadiusPx, barRadiusPx)
                    val minBarHeightPx = 2.dp.toPx()

                    // Axes
                    drawLine(
                        color = colors.outline,
                        start = Offset(leftPadding, topPadding),
                        end = Offset(leftPadding, topPadding + chartHeight),
                        strokeWidth = axisStrokePx
                    )
                    drawLine(
                        color = colors.outline,
                        start = Offset(leftPadding, zeroY),
                        end = Offset(size.width, zeroY),
                        strokeWidth = axisStrokePx
                    )

                    drawText(
                        textLayoutResult = maxLayout,
                        topLeft = Offset((leftPadding - maxLayout.size.width - labelGapPx).coerceAtLeast(0f), topPadding - maxLayout.size.height / 2f)
                    )
                    if (midLayout != null) {
                        drawText(
                            textLayoutResult = midLayout,
                            topLeft = Offset((leftPadding - midLayout.size.width - labelGapPx).coerceAtLeast(0f), topPadding + chartHeight / 2f - midLayout.size.height / 2f)
                        )
                    }
                    drawText(
                        textLayoutResult = zeroLayout,
                        topLeft = Offset((leftPadding - zeroLayout.size.width - labelGapPx).coerceAtLeast(0f), zeroY - zeroLayout.size.height / 2f)
                    )
                    if (minLayout != null) {
                        drawText(
                            textLayoutResult = minLayout,
                            topLeft = Offset((leftPadding - minLayout.size.width - labelGapPx).coerceAtLeast(0f), topPadding + chartHeight - minLayout.size.height / 2f)
                        )
                    }

                    val count = bars.size
                    val slotWidth = chartWidth / count
                    val barWidth = (slotWidth * 0.62f).coerceIn(4.dp.toPx(), 28.dp.toPx())
                    val dimmedBarColor = resolvedBarColor.copy(alpha = 0.45f)
                    val highlightGuideColor = colors.primary.copy(alpha = 0.55f)
                    val bottomLabelY = topPadding + chartHeight + 5.dp.toPx()

                    for (idx in 0 until count) {
                        val point = bars[idx]
                        val barX = leftPadding + idx * slotWidth + (slotWidth - barWidth) / 2f
                        val centerBarX = barX + barWidth / 2f
                        val ratio = animValues.getOrNull(idx)?.value ?: (point.value.toFloat() / span.toFloat())
                        val isHighlighted = isScrubbing && idx == scrubbedIndex
                        val drawColor = when {
                            ratio < 0f -> colors.danger
                            isScrubbing && !isHighlighted -> dimmedBarColor
                            else -> resolvedBarColor
                        }

                        if (isHighlighted) {
                            drawLine(
                                color = highlightGuideColor,
                                start = Offset(centerBarX, topPadding),
                                end = Offset(centerBarX, topPadding + chartHeight),
                                strokeWidth = axisStrokePx
                            )
                        }

                        if (ratio > 0.001f) {
                            val barHeight = (chartHeight * ratio).coerceAtLeast(minBarHeightPx)
                            drawRoundRect(
                                color = drawColor,
                                topLeft = Offset(barX, zeroY - barHeight),
                                size = Size(barWidth, barHeight),
                                cornerRadius = cornerRadius
                            )
                        } else if (ratio < -0.001f) {
                            val barHeight = (chartHeight * (-ratio)).coerceAtLeast(minBarHeightPx)
                            drawRoundRect(
                                color = drawColor,
                                topLeft = Offset(barX, zeroY),
                                size = Size(barWidth, barHeight),
                                cornerRadius = cornerRadius
                            )
                        }

                        val lblLayout = barLabelLayouts.getOrNull(idx)
                        if (lblLayout != null) {
                            val lblX = (centerBarX - lblLayout.size.width / 2f)
                                .coerceIn(leftPadding, size.width - lblLayout.size.width)
                            drawText(
                                textLayoutResult = lblLayout,
                                topLeft = Offset(lblX, bottomLabelY)
                            )
                        }
                    }
                }
            }
        }
    }
}
