package com.example.ui.motion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalAppTokens
import com.example.ui.theme.ResolvedMotionLevel

/**
 * Tracks accumulated consumed scroll offset from any LazyColumn or scrollable descendant.
 */
@Stable
class ScrollTracker {
    var scrollY by mutableFloatStateOf(0f)
        private set

    var scrollX by mutableFloatStateOf(0f)
        private set

    val connection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource
        ): Offset {
            scrollY = (scrollY - consumed.y).coerceAtLeast(0f)
            scrollX -= consumed.x
            return Offset.Zero
        }
    }

    fun reset() {
        scrollY = 0f
        scrollX = 0f
    }
}

@Composable
fun rememberScrollTracker(): ScrollTracker = remember { ScrollTracker() }

private class ParallaxNode(
    var provider: () -> Float,
    var factor: Float,
    var isHorizontal: Boolean
) : Modifier.Node(), LayoutModifierNode, CompositionLocalConsumerModifierNode {
    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        val level = currentValueOf(LocalAppTokens).motion.level
        if (level != ResolvedMotionLevel.PENUH) {
            return layout(placeable.width, placeable.height) {
                placeable.place(0, 0)
            }
        }
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                if (isHorizontal) {
                    translationX = -provider() * placeable.width * factor
                } else {
                    translationY = -provider() * factor
                }
            }
        }
    }
}

private data class ParallaxElement(
    val provider: () -> Float,
    val factor: Float,
    val isHorizontal: Boolean
) : ModifierNodeElement<ParallaxNode>() {
    override fun create(): ParallaxNode = ParallaxNode(provider, factor, isHorizontal)
    override fun update(node: ParallaxNode) {
        node.provider = provider
        node.factor = factor
        node.isHorizontal = isHorizontal
    }
    override fun InspectorInfo.inspectableProperties() {
        name = if (isHorizontal) "pagerParallax" else "parallax"
        properties["factor"] = factor
    }
}

/**
 * Shifts content vertically inside graphicsLayer at [factor] * scroll offset (default 0.5x).
 * Zero-cost no-op (no layer allocation) when Animasi level is HEMAT or MATI.
 */
fun Modifier.parallax(
    scrollProvider: () -> Float,
    factor: Float = MotionTokens.ParallaxFactor
): Modifier = this.then(ParallaxElement(scrollProvider, factor, isHorizontal = false))

/**
 * Horizontal parallax variant driven by pager offset fraction (default 0.5x).
 * Zero-cost no-op (no layer allocation) when Animasi level is HEMAT or MATI.
 */
fun Modifier.pagerParallax(
    pageOffsetProvider: () -> Float,
    factor: Float = MotionTokens.ParallaxFactor
): Modifier = this.then(ParallaxElement(pageOffsetProvider, factor, isHorizontal = true))

@Preview(showBackground = true)
@Composable
private fun ParallaxPreview() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp)
            .background(Color(0xFFEAECEF))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(80.dp)
                .parallax(scrollProvider = { 40f }, factor = MotionTokens.ParallaxFactor)
                .background(Color(0xFFC4501B).copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center
        ) {
            Text("Lapisan Paralaks 0.5x", modifier = Modifier.padding(12.dp))
        }
    }
}
