package com.example.ui.components

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.example.ui.theme.AppStyle
import com.example.ui.theme.AppTheme
import com.example.ui.theme.DeviceTier
import com.example.ui.theme.DeviceTierClassifier
import com.example.ui.theme.ResolvedMotionLevel

/**
 * True while the root HorizontalPager is actively scrolling so expensive RenderEffect blurs
 * pause smoothly without dropping frames.
 */
val LocalPagerScrolling = compositionLocalOf { false }

/**
 * Glass surface wrapper using GraphicsLayer + RenderEffect (API 31+) fallback.
 * On API < 31 or EffectLevel.HEMAT, falls back cleanly to a higher-opacity tinted surface
 * with identical shape, gradient border, and inner top highlight.
 */
@Composable
fun AppGlassBox(
    shape: Shape,
    modifier: Modifier = Modifier,
    tintColor: Color? = null,
    isMoneyCard: Boolean = false,
    applyBorder: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = AppTheme.colors
    val glass = AppTheme.glass
    val borders = AppTheme.borders

    val motion = AppTheme.motion
    if (!glass.enabled) {
        val bg = tintColor ?: colors.surface
        val stroke = if (applyBorder) borders.cardStroke(colors.outline) else null
        val useShadow = borders.cardShadowElevation > 0.dp && motion.level == ResolvedMotionLevel.PENUH
        Box(
            modifier = modifier
                .then(if (useShadow) Modifier.shadow(borders.cardShadowElevation, shape, clip = false) else Modifier)
                .clip(shape)
                .background(bg)
                .then(if (stroke != null) Modifier.border(stroke, shape) else Modifier),
            content = content
        )
        return
    }

    val opacity = if (isMoneyCard) glass.cardMoneyOpacity else glass.opacity
    val effectiveTint = (tintColor ?: colors.surface).copy(alpha = opacity)
    val borderBrush = remember(colors.glassBorderTopLeft, colors.glassBorderBottomRight) {
        Brush.linearGradient(
            colors = listOf(colors.glassBorderTopLeft, colors.glassBorderBottomRight),
            start = Offset.Zero,
            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
        )
    }
    val borderWidth: Dp = if (colors.highContrast) 2.dp else 1.dp
    val borderStroke = remember(applyBorder, colors.highContrast, borderWidth, colors.outline, borderBrush) {
        if (!applyBorder) null
        else if (colors.highContrast) BorderStroke(borderWidth, colors.outline)
        else BorderStroke(borderWidth, borderBrush)
    }

    val shadowColor = remember(glass.shadowAlpha) {
        Color.Black.copy(alpha = glass.shadowAlpha)
    }
    val context = LocalContext.current
    val deviceTier = remember(context) { DeviceTierClassifier.detect(context) }
    val isPagerScrolling = LocalPagerScrolling.current
    val shouldBlur = glass.blurEnabled &&
        motion.level == ResolvedMotionLevel.PENUH &&
        deviceTier != DeviceTier.LOW &&
        !isPagerScrolling &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val quantizedRadiusPx = (glass.blurRadius.value * 2f).toInt().coerceAtLeast(1)
    val cachedBlurEffect = remember(shouldBlur, quantizedRadiusPx, glass.saturationBoost) {
        if (shouldBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val radiusPx = quantizedRadiusPx.toFloat()
            val blur = RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP)
            val satMatrix = ColorMatrix().apply { setSaturation(glass.saturationBoost) }
            val sat = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(satMatrix))
            RenderEffect.createChainEffect(sat, blur).asComposeRenderEffect()
        } else {
            null
        }
    }

    val shadowMod = if (glass.blurEnabled && motion.level == ResolvedMotionLevel.PENUH && deviceTier != DeviceTier.LOW) {
        Modifier.shadow(
            elevation = if (colors.highContrast) 2.dp else 8.dp,
            shape = shape,
            clip = false,
            ambientColor = shadowColor,
            spotColor = shadowColor
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(shadowMod)
            .clip(shape)
    ) {
        // Single backdrop layer combining optional blur, tint, inner top highlight, and border
        Box(
            modifier = Modifier
                .matchParentSize()
                .then(
                    if (cachedBlurEffect != null) {
                        Modifier.graphicsLayer { renderEffect = cachedBlurEffect }
                    } else {
                        Modifier
                    }
                )
                .background(effectiveTint)
                .drawWithContent {
                    drawContent()
                    if (!colors.highContrast) {
                        val y = 0.5.dp.toPx()
                        drawLine(
                            color = colors.glassInnerHighlight,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 0.75.dp.toPx()
                        )
                    }
                }
                .then(if (borderStroke != null) Modifier.border(borderStroke, shape) else Modifier)
        )
        content()
    }
}

/**
 * Helper to draw the KACA background gradient + two large static accent blobs (removed in Kontras terik).
 */
@Composable
fun AppBackgroundLayer(
    modifier: Modifier = Modifier,
    backgroundParallaxOffsetPx: () -> Float = { 0f },
    content: @Composable BoxScope.() -> Unit
) {
    val colors = AppTheme.colors
    val glass = AppTheme.glass
    val isGlass = colors.style == AppStyle.KACA

    val verticalGradient = if (isGlass) {
        remember(colors.background, colors.backgroundGradientEnd) {
            Brush.verticalGradient(
                colors = listOf(colors.background, colors.backgroundGradientEnd)
            )
        }
    } else null

    Box(
        modifier = modifier.then(
            if (isGlass && verticalGradient != null) {
                Modifier
                    .background(verticalGradient)
                    .drawWithCache {
                        val showBlobs = glass.showBlobs
                        val primaryBlobColor = colors.blobColor
                        val secondaryBlobColor = primaryBlobColor.copy(alpha = primaryBlobColor.alpha * 0.85f)
                        val r1 = size.width * 0.62f
                        val r2 = size.width * 0.58f
                        val cx1 = size.width * 0.14f
                        val cy1 = size.height * 0.16f
                        val cx2 = size.width * 0.90f
                        val cy2 = size.height * 0.76f
                        onDrawBehind {
                            if (showBlobs) {
                                val shift = backgroundParallaxOffsetPx()
                                drawCircle(
                                    color = primaryBlobColor,
                                    radius = r1,
                                    center = Offset(cx1 + shift, cy1)
                                )
                                drawCircle(
                                    color = secondaryBlobColor,
                                    radius = r2,
                                    center = Offset(cx2 - shift * 0.65f, cy2)
                                )
                            }
                        }
                    }
            } else {
                Modifier.background(colors.background)
            }
        ),
        content = content
    )
}
