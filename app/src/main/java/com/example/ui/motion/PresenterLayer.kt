package com.example.ui.motion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AppTheme
import com.example.ui.theme.ResolvedMotionLevel

/**
 * Applies the iOS-style "stack over" presenter transform behind an open panel or large sheet:
 * scales down to 0.94, rounds corners up to 24 dp, and fades in up to 12% black dim.
 * Reads [progressProvider] strictly inside graphicsLayer / drawWithContent (no per-frame recomposition).
 */
fun Modifier.presentedBehind(
    progressProvider: () -> Float,
    motionLevel: ResolvedMotionLevel = ResolvedMotionLevel.PENUH
): Modifier = this.presentedBehindInternal(progressProvider, motionLevel)

private val PRESENTED_CORNER_SHAPES: Array<RoundedCornerShape> = Array(25) { radius ->
    RoundedCornerShape(radius.dp)
}

private fun Modifier.presentedBehindInternal(
    progressProvider: () -> Float,
    level: ResolvedMotionLevel
): Modifier {
    if (level != ResolvedMotionLevel.PENUH) {
        return this
    }
    return this
        .graphicsLayer {
            val metrics = MotionTokens.computePresenterMetrics(progressProvider(), level)
            val rounded = metrics.cornerRadiusDp.toInt().coerceIn(0, 24)
            scaleX = metrics.scale
            scaleY = metrics.scale
            clip = rounded > 0
            if (rounded > 0) {
                shape = PRESENTED_CORNER_SHAPES[rounded]
            }
        }
        .drawWithContent {
            drawContent()
            val metrics = MotionTokens.computePresenterMetrics(progressProvider(), level)
            if (metrics.dimAlpha > 0.001f) {
                drawRect(color = Color.Black.copy(alpha = metrics.dimAlpha))
            }
        }
}

/**
 * Container composable applying [presentedBehind] to its content.
 */
@Composable
fun PresenterLayer(
    progressProvider: () -> Float,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val level = AppTheme.motion.level
    Box(
        modifier = modifier.presentedBehind(progressProvider = progressProvider, motionLevel = level),
        content = content
    )
}

@Preview(showBackground = true)
@Composable
private fun PresenterLayerPreview() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        PresenterLayer(
            progressProvider = { 0.85f },
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFFFAFAF8))
        ) {
            Text(
                text = "Layar utama di belakang panel",
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp)
            )
        }
    }
}
