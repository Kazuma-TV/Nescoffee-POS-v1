package com.example.ui.motion

import androidx.compose.animation.graphics.ExperimentalAnimationGraphicsApi
import androidx.compose.animation.graphics.res.animatedVectorResource
import androidx.compose.animation.graphics.res.rememberAnimatedVectorPainter
import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.AppTheme
import com.example.ui.theme.ResolvedMotionLevel

/**
 * Canvas morphing icon transitioning smoothly between 3 menu bars (progress = 0)
 * and a close X (progress = 1). In HEMAT/MATI it snaps at 0.5 to avoid morph motion.
 */
@Composable
fun MorphingIcon(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = AppTheme.colors.onSurface,
    size: Dp = 24.dp,
    strokeWidth: Dp = 2.dp
) {
    val level = AppTheme.motion.level
    val p = when (level) {
        ResolvedMotionLevel.PENUH -> progress.coerceIn(0f, 1f)
        ResolvedMotionLevel.HEMAT, ResolvedMotionLevel.MATI -> if (progress >= 0.5f) 1f else 0f
    }

    androidx.compose.foundation.layout.Spacer(
        modifier = modifier
            .size(size)
            .drawWithCache {
                val w = this.size.width
                val h = this.size.height
                val sw = strokeWidth.toPx()
                val pad = w * 0.18f
                val left = pad
                val right = w - pad
                val topY = h * 0.28f
                val midY = h * 0.50f
                val botY = h * 0.72f
                val midAlpha = (1f - p * 1.4f).coerceIn(0f, 1f)
                val midColor = if (midAlpha > 0.02f) color.copy(alpha = midAlpha) else Color.Transparent
                val midInset = (w * 0.5f - pad) * p
                val topStart = Offset(lerp(left, pad, p), lerp(topY, pad, p))
                val topEnd = Offset(right, lerp(topY, h - pad, p))
                val midStart = Offset(left + midInset, midY)
                val midEnd = Offset(right - midInset, midY)
                val botStart = Offset(lerp(left, pad, p), lerp(botY, h - pad, p))
                val botEnd = Offset(right, lerp(botY, pad, p))
                onDrawBehind {
                    drawLine(color = color, start = topStart, end = topEnd, strokeWidth = sw, cap = StrokeCap.Round)
                    if (midAlpha > 0.02f) {
                        drawLine(color = midColor, start = midStart, end = midEnd, strokeWidth = sw, cap = StrokeCap.Round)
                    }
                    drawLine(color = color, start = botStart, end = botEnd, strokeWidth = sw, cap = StrokeCap.Round)
                }
            }
    )
}

/**
 * AnimatedVectorDrawable icon morphing chevron-up to close X via rememberAnimatedVectorPainter.
 */
@OptIn(ExperimentalAnimationGraphicsApi::class)
@Composable
fun AnimatedChevronCloseIcon(
    atEnd: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = AppTheme.colors.onSurface
) {
    val image = AnimatedImageVector.animatedVectorResource(id = R.drawable.avd_chevron_to_close)
    val painter = rememberAnimatedVectorPainter(animatedImageVector = image, atEnd = atEnd)
    Icon(
        painter = painter,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.size(24.dp)
    )
}

private fun lerp(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

@Preview(showBackground = true)
@Composable
private fun MorphingIconPreview() {
    Row(
        modifier = Modifier
            .background(Color.White)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MorphingIcon(progress = 0f, color = Color.Black)
        MorphingIcon(progress = 0.5f, color = Color.Black)
        MorphingIcon(progress = 1f, color = Color.Black)
    }
}
