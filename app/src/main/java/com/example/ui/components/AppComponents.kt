package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.motion.sharedOverlayBar
import com.example.ui.theme.AppStyle
import com.example.ui.theme.AppTheme
import com.example.ui.theme.ResolvedMotionLevel
import com.example.util.formatRupiah

enum class AppButtonVariant {
    PRIMARY,
    SECONDARY,
    TEXT
}

@Composable
fun AppScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    contentWindowInsets: WindowInsets = WindowInsets.safeDrawing,
    content: @Composable (androidx.compose.foundation.layout.PaddingValues) -> Unit
) {
    val colors = AppTheme.colors
    AppBackgroundLayer(modifier = modifier) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = colors.onBackground,
            contentWindowInsets = contentWindowInsets,
            topBar = topBar,
            bottomBar = bottomBar,
            snackbarHost = snackbarHost,
            content = content
        )
    }
}

/**
 * Top bar supporting collapsing large titles on main tabs.
 * [collapseFraction]: 0f = large title expanded, 1f = compact inline title with surface/glass fade & hairline.
 */
@Composable
fun AppTopBar(
    title: String,
    modifier: Modifier = Modifier,
    collapseFraction: Float = 1f,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val colors = AppTheme.colors
    val glass = AppTheme.glass
    val fraction = collapseFraction.coerceIn(0f, 1f)
    val bgAlpha = if (colors.style == AppStyle.KACA) fraction * glass.opacity else fraction

    Column(
        modifier = modifier
            .fillMaxWidth()
            .sharedOverlayBar(zIndexInOverlay = 1f)
            .background(colors.surface.copy(alpha = bgAlpha))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            navigationIcon?.invoke()
            AnimatedContent(
                targetState = if (fraction >= 0.45f) title else "",
                transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(150)) },
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                label = "topbar_title"
            ) { shown ->
                Text(
                    text = shown,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (shown.isNotEmpty()) Modifier.semantics { heading() } else Modifier
                )
            }
            actions()
        }
        if (fraction < 0.99f) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .semantics { heading() }
                    .padding(horizontal = 16.dp)
                    .padding(bottom = (8 * (1f - fraction)).dp)
                    .graphicsLayer {
                        alpha = 1f - fraction
                        val scale = 1f - 0.12f * fraction
                        scaleX = scale
                        scaleY = scale
                    }
            )
        }
        if (fraction > 0.15f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(AppTheme.borders.hairlineWidth)
                    .background(colors.outlineVariant.copy(alpha = fraction))
            )
        }
    }
}

data class AppNavTab(
    val id: String,
    val label: String,
    val icon: ImageVector
)

@Composable
fun AppBottomBar(
    tabs: List<AppNavTab>,
    activeTabId: String,
    onSelectTab: (String) -> Unit,
    onReselectTab: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    selectedPosition: Float? = null,
    selectedPositionProvider: (() -> Float)? = null
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion
    val haptics = rememberAppHaptics()

    when (colors.style) {
        AppStyle.MATERIAL3 -> {
            NavigationBar(
                modifier = modifier,
                containerColor = colors.surface,
                contentColor = colors.onSurface
            ) {
                tabs.forEach { tab ->
                    val selected = tab.id == activeTabId
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            haptics.perform(AppHapticType.SELECTION)
                            if (selected) onReselectTab(tab.id) else onSelectTab(tab.id)
                        },
                        icon = {
                            Icon(tab.icon, contentDescription = tab.label)
                        },
                        label = {
                            Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = colors.onPrimaryContainer,
                            selectedTextColor = colors.onSurface,
                            indicatorColor = colors.primaryContainer,
                            unselectedIconColor = colors.onSurfaceVariant,
                            unselectedTextColor = colors.onSurfaceVariant
                        ),
                        modifier = Modifier.testTag("bottom_tab_${tab.id.lowercase()}")
                    )
                }
            }
        }

        AppStyle.KACA -> {
            val activeIndex = tabs.indexOfFirst { it.id == activeTabId }.coerceAtLeast(0)
            val indicatorPos = remember { Animatable(activeIndex.toFloat()) }
            val stretchX = remember { Animatable(1f) }

            val hasContinuous = selectedPositionProvider != null || selectedPosition != null
            LaunchedEffect(activeIndex, motion.level, hasContinuous) {
                if (hasContinuous) return@LaunchedEffect
                if (motion.isOff || motion.isReduced) {
                    indicatorPos.snapTo(activeIndex.toFloat())
                    stretchX.snapTo(1f)
                } else {
                    stretchX.animateTo(1.12f, tween(90))
                    indicatorPos.animateTo(activeIndex.toFloat(), motion.snappySpring)
                    stretchX.animateTo(1f, motion.bouncySpring)
                }
            }

            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                AppGlassBox(
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                ) {
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth().fillMaxHeight().padding(4.dp)) {
                        val slotWidth = maxWidth / tabs.size.coerceAtLeast(1)
                        val maxIdx = (tabs.size - 1).coerceAtLeast(0).toFloat()
                        // Liquid sliding capsule indicator (reads provider strictly in graphicsLayer)
                        Box(
                            modifier = Modifier
                                .width(slotWidth)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    val rawPos = selectedPositionProvider?.invoke()
                                        ?: selectedPosition
                                        ?: indicatorPos.value
                                    translationX = slotWidth.toPx() * rawPos.coerceIn(0f, maxIdx)
                                    scaleX = if (hasContinuous) 1f else stretchX.value
                                }
                                .clip(CircleShape)
                                .background(colors.primary.copy(alpha = 0.22f))
                                .border(
                                    width = 1.dp,
                                    color = colors.primary.copy(alpha = 0.45f),
                                    shape = CircleShape
                                )
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            tabs.forEach { tab ->
                                val selected = tab.id == activeTabId
                                val bounce = remember { Animatable(1f) }
                                LaunchedEffect(selected) {
                                    if (selected && !motion.isReduced) {
                                        bounce.animateTo(1.18f, tween(90))
                                        bounce.animateTo(1f, motion.bouncySpring)
                                    }
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .testTag("bottom_tab_${tab.id.lowercase()}")
                                        .clip(CircleShape)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {
                                            haptics.perform(AppHapticType.SELECTION)
                                            if (selected) onReselectTab(tab.id) else onSelectTab(tab.id)
                                        },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.label,
                                        tint = if (selected) colors.primary else colors.onSurfaceVariant,
                                        modifier = Modifier
                                            .size(22.dp)
                                            .graphicsLayer {
                                                scaleX = bounce.value
                                                scaleY = bounce.value
                                            }
                                    )
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) colors.primary else colors.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        AppStyle.KLASIK, AppStyle.MINIMALIS -> {
            val isClassic = colors.style == AppStyle.KLASIK
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .background(colors.surface)
                    .then(
                        if (isClassic) Modifier.border(BorderStroke(AppTheme.borders.strongWidth, colors.outline))
                        else Modifier
                    )
                    .navigationBarsPadding()
            ) {
                if (!isClassic) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(AppTheme.borders.hairlineWidth)
                            .background(colors.outlineVariant)
                    )
                }
                if ((selectedPositionProvider != null || selectedPosition != null) && tabs.isNotEmpty()) {
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth().height(2.5.dp)) {
                        val slotWidth = maxWidth / tabs.size
                        val maxIdx = (tabs.size - 1).coerceAtLeast(0).toFloat()
                        Box(
                            modifier = Modifier
                                .width(slotWidth)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    val rawPos = selectedPositionProvider?.invoke() ?: selectedPosition ?: 0f
                                    translationX = slotWidth.toPx() * rawPos.coerceIn(0f, maxIdx)
                                }
                                .background(if (isClassic) colors.onSurface else colors.primary)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    tabs.forEach { tab ->
                        val selected = tab.id == activeTabId
                        val bounce = remember { Animatable(1f) }
                        LaunchedEffect(selected) {
                            if (selected && !motion.isReduced) {
                                bounce.animateTo(1.18f, tween(90))
                                bounce.animateTo(1f, motion.bouncySpring)
                            }
                        }
                        val bg = if (isClassic && selected) colors.primary else colors.surface
                        val fg = when {
                            isClassic && selected -> colors.onPrimary
                            selected -> colors.primary
                            else -> colors.onSurfaceVariant
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .testTag("bottom_tab_${tab.id.lowercase()}")
                                .defaultMinSize(minHeight = 60.dp)
                                .background(bg)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    haptics.perform(AppHapticType.SELECTION)
                                    if (selected) onReselectTab(tab.id) else onSelectTab(tab.id)
                                }
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = fg,
                                modifier = Modifier.graphicsLayer {
                                    scaleX = bounce.value
                                    scaleY = bounce.value
                                }
                            )
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = fg,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    containerColor: Color? = null,
    borderStroke: BorderStroke? = null,
    shape: Shape? = null,
    isMoneyCard: Boolean = false,
    useGlass: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = AppTheme.colors
    val shapes = AppTheme.shapes
    val borders = AppTheme.borders
    val finalShape = shape ?: shapes.card
    val finalBg = containerColor ?: colors.surface
    val clickMod = if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        val haptics = rememberAppHaptics()
        Modifier
            .appPressScale(interactionSource, pressedScale = 0.98f)
            .clickable(
                interactionSource = interactionSource,
                indication = if (AppTheme.tokens.useRipple) androidx.compose.material3.ripple() else null
            ) {
                haptics.perform(AppHapticType.LIGHT_IMPACT)
                onClick()
            }
    } else Modifier

    if (useGlass && AppTheme.glass.enabled) {
        AppGlassBox(
            shape = finalShape,
            tintColor = finalBg,
            isMoneyCard = isMoneyCard,
            modifier = modifier.then(clickMod)
        ) {
            Column(content = content)
        }
    } else {
        val stroke = borderStroke ?: borders.cardStroke(colors.outline)
        Surface(
            modifier = modifier
                .then(clickMod)
                .clip(finalShape),
            shape = finalShape,
            color = finalBg,
            border = stroke,
            shadowElevation = borders.cardShadowElevation,
            tonalElevation = if (colors.style == AppStyle.MATERIAL3) 1.dp else 0.dp
        ) {
            Column(content = content)
        }
    }
}

@Composable
fun AppButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: AppButtonVariant = AppButtonVariant.PRIMARY,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    containerColor: Color? = null,
    contentColor: Color? = null,
    minHeight: Dp = 56.dp,
    testTag: String? = null
) {
    val colors = AppTheme.colors
    val shapes = AppTheme.shapes
    val borders = AppTheme.borders
    val haptics = rememberAppHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val tagMod = if (testTag != null) Modifier.testTag(testTag) else Modifier
    val effectiveEnabled = enabled && !isLoading
    val onClickHaptic = {
        haptics.perform(AppHapticType.LIGHT_IMPACT)
        onClick()
    }

    when (variant) {
        AppButtonVariant.PRIMARY -> {
            val isGlass = colors.style == AppStyle.KACA
            val baseBg = containerColor ?: colors.primary
            val bg = if (isGlass) baseBg.copy(alpha = 0.92f) else baseBg
            val fg = contentColor ?: colors.onPrimary
            val stroke = when (colors.style) {
                AppStyle.KLASIK -> BorderStroke(borders.strongWidth, if (effectiveEnabled) colors.outline else colors.outline.copy(alpha = 0.4f))
                AppStyle.KACA -> BorderStroke(if (colors.highContrast) 2.dp else 1.dp, if (colors.highContrast) colors.outline else colors.glassBorderTopLeft)
                else -> if (colors.highContrast) BorderStroke(1.5.dp, colors.outline) else null
            }
            Button(
                onClick = onClickHaptic,
                enabled = effectiveEnabled,
                interactionSource = interactionSource,
                modifier = modifier
                    .then(tagMod)
                    .appPressScale(interactionSource, pressedScale = 0.96f)
                    .defaultMinSize(minHeight = minHeight),
                shape = shapes.button,
                border = stroke,
                elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = bg,
                    contentColor = fg,
                    disabledContainerColor = colors.surfaceAlt,
                    disabledContentColor = colors.onSurface.copy(alpha = 0.55f)
                )
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = colors.onSurface.copy(alpha = 0.7f)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        AppButtonVariant.SECONDARY -> {
            val bg = containerColor ?: colors.surface
            val fg = contentColor ?: colors.onSurface
            val stroke = BorderStroke(
                width = if (colors.style == AppStyle.KLASIK || colors.highContrast) borders.cardWidth.coerceAtLeast(1.5.dp) else 1.dp,
                color = if (effectiveEnabled) colors.outline else colors.outline.copy(alpha = 0.35f)
            )
            OutlinedButton(
                onClick = onClickHaptic,
                enabled = effectiveEnabled,
                interactionSource = interactionSource,
                modifier = modifier
                    .then(tagMod)
                    .appPressScale(interactionSource, pressedScale = 0.96f)
                    .defaultMinSize(minHeight = minHeight),
                shape = shapes.button,
                border = stroke,
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = bg,
                    contentColor = fg
                )
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = fg.copy(alpha = 0.7f)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        AppButtonVariant.TEXT -> {
            TextButton(
                onClick = onClickHaptic,
                enabled = enabled,
                interactionSource = interactionSource,
                modifier = modifier
                    .then(tagMod)
                    .appPressScale(interactionSource, pressedScale = 0.96f)
                    .defaultMinSize(minHeight = 48.dp)
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    color = contentColor ?: colors.primary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun AppChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null
) {
    val colors = AppTheme.colors
    val shapes = AppTheme.shapes
    val borders = AppTheme.borders
    val haptics = rememberAppHaptics()
    val interactionSource = remember { MutableInteractionSource() }

    val bg = when {
        selected && colors.style == AppStyle.MATERIAL3 -> colors.primaryContainer
        selected -> colors.primary
        else -> colors.surface
    }
    val fg = when {
        selected && colors.style == AppStyle.MATERIAL3 -> colors.onPrimaryContainer
        selected -> colors.onPrimary
        else -> colors.onSurface
    }
    val borderColor = if (selected && colors.style != AppStyle.KLASIK) colors.primary else colors.outline
    val borderWidth = if (colors.style == AppStyle.KLASIK || colors.highContrast) 1.5.dp else borders.hairlineWidth
    val tagMod = if (testTag != null) Modifier.testTag(testTag) else Modifier

    Box(
        modifier = modifier
            .then(tagMod)
            .semantics {
                stateDescription = if (selected) "Dipilih" else "Tidak dipilih"
            }
            .appPressScale(interactionSource, pressedScale = 0.96f)
            .defaultMinSize(minHeight = 48.dp)
            .clip(shapes.chip)
            .background(bg)
            .border(borderWidth, borderColor, shapes.chip)
            .clickable(
                interactionSource = interactionSource,
                indication = if (AppTheme.tokens.useRipple) androidx.compose.material3.ripple() else null
            ) {
                haptics.perform(AppHapticType.SELECTION)
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

/**
 * Segmented control whose thumb slides smoothly with the snappy spring.
 */
@Composable
fun <T> AppSegmented(
    options: List<T>,
    selected: T,
    labelProvider: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    if (options.isEmpty()) return
    val colors = AppTheme.colors
    val shapes = AppTheme.shapes
    val motion = AppTheme.motion
    val haptics = rememberAppHaptics()
    val selectedIndex = options.indexOf(selected).coerceAtLeast(0)
    val thumbProgress by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = motion.snappySpring,
        label = "segmented_thumb"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(shapes.chip)
            .background(colors.surfaceAlt)
            .border(if (colors.style == AppStyle.KLASIK || colors.highContrast) 1.5.dp else 1.dp, colors.outline, shapes.chip)
            .padding(3.dp)
    ) {
        val slotWidth = maxWidth / options.size
        Box(
            modifier = Modifier
                .offset(x = slotWidth * thumbProgress)
                .width(slotWidth)
                .defaultMinSize(minHeight = 42.dp)
                .clip(shapes.chip)
                .background(if (colors.style == AppStyle.KLASIK) colors.primary else colors.surface)
                .then(
                    if (colors.style == AppStyle.KLASIK) Modifier.border(1.dp, colors.outline, shapes.chip)
                    else Modifier.border(1.dp, colors.outlineVariant, shapes.chip)
                )
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEach { option ->
                val isSelected = option == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 42.dp)
                        .clip(shapes.chip)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            haptics.perform(AppHapticType.SELECTION)
                            onSelect(option)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = labelProvider(option),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected && colors.style == AppStyle.KLASIK) colors.onPrimary else if (isSelected) colors.onSurface else colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Tabular-figure money display with optional odometer rolling digits.
 * When more than 5 digits change, uses a single clean cross-slide instead.
 */
@Composable
fun AppMoneyText(
    amount: Long,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleLarge,
    color: Color? = null,
    prefix: String = ""
) {
    val text = "$prefix${formatRupiah(amount)}"
    val finalColor = color ?: AppTheme.colors.onSurface
    val finalStyle = style.merge(AppTheme.moneyTextStyle).copy(fontFeatureSettings = "tnum")
    val motion = AppTheme.motion

    if (!motion.enableRollingDigits) {
        Text(
            text = text,
            style = finalStyle,
            color = finalColor,
            maxLines = 1,
            modifier = modifier
        )
        return
    }

    AnimatedContent(
        targetState = text,
        transitionSpec = {
            val diffCount = countCharDiff(initialState, targetState)
            val goingUp = targetState.length >= initialState.length && targetState >= initialState
            if (diffCount > 5) {
                (slideInVertically(tween(260)) { if (goingUp) it / 2 else -it / 2 } + fadeIn(tween(220))) togetherWith
                    (slideOutVertically(tween(260)) { if (goingUp) -it / 2 else it / 2 } + fadeOut(tween(180)))
            } else {
                fadeIn(tween(140)) togetherWith fadeOut(tween(100))
            }
        },
        modifier = modifier,
        label = "money_roll"
    ) { targetText ->
        val diffCount = countCharDiff(text, targetText)
        if (diffCount <= 5) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                targetText.forEachIndexed { idx, ch ->
                    AnimatedContent(
                        targetState = ch,
                        transitionSpec = {
                            val dir = if (targetState >= initialState) 1 else -1
                            (slideInVertically(tween(280)) { dir * it / 2 } + fadeIn(tween(200))) togetherWith
                                (slideOutVertically(tween(280)) { -dir * it / 2 } + fadeOut(tween(160)))
                        },
                        label = "digit_$idx"
                    ) { d ->
                        Text(
                            text = d.toString(),
                            style = finalStyle,
                            color = finalColor,
                            maxLines = 1
                        )
                    }
                }
            }
        } else {
            Text(
                text = targetText,
                style = finalStyle,
                color = finalColor,
                maxLines = 1
            )
        }
    }
}

private fun countCharDiff(a: String, b: String): Int {
    val maxLen = maxOf(a.length, b.length)
    val pa = a.padStart(maxLen, ' ')
    val pb = b.padStart(maxLen, ' ')
    var diff = 0
    for (i in 0 until maxLen) {
        if (pa[i] != pb[i]) diff++
    }
    return diff
}

@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    singleLine: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    val colors = AppTheme.colors
    val shapes = AppTheme.shapes
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = label?.let { { Text(it) } },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = singleLine,
        isError = isError,
        supportingText = supportingText?.let { { Text(it, color = if (isError) colors.danger else colors.onSurfaceVariant) } },
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        shape = shapes.input,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = colors.primary,
            unfocusedBorderColor = colors.outline,
            focusedContainerColor = colors.surface,
            unfocusedContainerColor = colors.surface,
            focusedTextColor = colors.onSurface,
            unfocusedTextColor = colors.onSurface,
            errorBorderColor = colors.danger
        )
    )
}

@Composable
fun AppListItem(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val colors = AppTheme.colors
    val haptics = rememberAppHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val clickMod = if (onClick != null) {
        Modifier
            .appPressScale(interactionSource, pressedScale = 0.98f)
            .clickable(
                interactionSource = interactionSource,
                indication = if (AppTheme.tokens.useRipple) androidx.compose.material3.ripple() else null
            ) {
                haptics.perform(AppHapticType.LIGHT_IMPACT)
                onClick()
            }
    } else Modifier

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(clickMod)
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        leading?.invoke()
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun AppBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color? = null,
    contentColor: Color? = null
) {
    val colors = AppTheme.colors
    val shapes = AppTheme.shapes
    Box(
        modifier = modifier
            .clip(shapes.badge)
            .background(containerColor ?: colors.primaryContainer)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor ?: colors.onPrimaryContainer,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun AppSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = AppTheme.colors
    val haptics = rememberAppHaptics()
    Switch(
        checked = checked,
        onCheckedChange = {
            haptics.perform(AppHapticType.SELECTION)
            onCheckedChange(it)
        },
        enabled = enabled,
        modifier = modifier.semantics {
            stateDescription = if (checked) "Aktif" else "Nonaktif"
        },
        colors = SwitchDefaults.colors(
            checkedThumbColor = colors.onPrimary,
            checkedTrackColor = colors.primary,
            uncheckedThumbColor = colors.onSurfaceVariant,
            uncheckedTrackColor = colors.surfaceAlt,
            uncheckedBorderColor = colors.outline
        )
    )
}

@Composable
fun AppSkeleton(
    modifier: Modifier = Modifier,
    height: Dp = 64.dp
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion
    val alphaState = if (motion.level != ResolvedMotionLevel.PENUH) {
        remember { androidx.compose.runtime.mutableFloatStateOf(0.55f) }
    } else {
        val transition = rememberInfiniteTransition(label = "skeleton")
        transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.72f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 800, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "skeleton_alpha"
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer { alpha = alphaState.value }
            .clip(AppTheme.shapes.card)
            .background(colors.surfaceAlt)
    )
}

@Composable
fun AppEmptyState(
    icon: ImageVector,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val colors = AppTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(32.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant
        )
        if (actionLabel != null && onAction != null) {
            AppButton(
                text = actionLabel,
                onClick = onAction,
                variant = AppButtonVariant.SECONDARY
            )
        }
    }
}
