package com.example.ui.motion

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AppTheme
import com.example.ui.theme.ResolvedMotionLevel

private val AccordionSizeSpring = spring<IntSize>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
    visibilityThreshold = IntSize(1, 1)
)

/**
 * Accordion section with rotating chevron arrow and full-width clickable header.
 * Uses animateContentSize(NoBouncy, MediumLow) for small sections, and AnimatedVisibility +
 * expandVertically/shrinkVertically when [isLargeContent] is true.
 */
@Composable
fun ExpandableSection(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    isLargeContent: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = AppTheme.colors
    val motion = AppTheme.motion

    val arrowRotation = if (motion.level == ResolvedMotionLevel.MATI) {
        if (expanded) 180f else 0f
    } else {
        animateFloatAsState(
            targetValue = if (expanded) 180f else 0f,
            animationSpec = if (motion.level == ResolvedMotionLevel.HEMAT) {
                tween(MotionTokens.HematFadeMs, easing = FastOutSlowInEasing)
            } else {
                MotionTokens.PrimarySpring
            },
            label = "expandable_arrow_rotation"
        ).value
    }

    val sizeMod = if (!isLargeContent && motion.level == ResolvedMotionLevel.PENUH) {
        Modifier.animateContentSize(animationSpec = AccordionSizeSpring)
    } else {
        Modifier
    }

    Column(modifier = modifier.fillMaxWidth().then(sizeMod)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clickable(onClick = onToggle)
                .semantics {
                    stateDescription = if (expanded) "Terbuka" else "Tertutup"
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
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
            Icon(
                imageVector = Icons.Outlined.KeyboardArrowDown,
                contentDescription = if (expanded) "Ciutkan $title" else "Perluas $title",
                tint = colors.onSurfaceVariant,
                modifier = Modifier.graphicsLayer { rotationZ = arrowRotation }
            )
        }

        if (isLargeContent && motion.level != ResolvedMotionLevel.MATI) {
            AnimatedVisibility(
                visible = expanded,
                enter = if (motion.level == ResolvedMotionLevel.HEMAT) {
                    fadeIn(tween(MotionTokens.HematFadeMs, easing = FastOutSlowInEasing))
                } else {
                    expandVertically(AccordionSizeSpring) + fadeIn(tween(MotionTokens.FadeThroughInMs))
                },
                exit = if (motion.level == ResolvedMotionLevel.HEMAT) {
                    fadeOut(tween(MotionTokens.HematFadeMs, easing = FastOutSlowInEasing))
                } else {
                    shrinkVertically(AccordionSizeSpring) + fadeOut(tween(MotionTokens.FadeThroughOutMs))
                }
            ) {
                Column(modifier = Modifier.fillMaxWidth(), content = content)
            }
        } else if (expanded) {
            Column(modifier = Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ExpandableSectionPreview() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White)
            .padding(12.dp)
    ) {
        ExpandableSection(
            title = "Rincian varian",
            subtitle = "3 pilihan tersedia",
            expanded = true,
            onToggle = {}
        ) {
            Text("Es · Normal · Less sugar", modifier = Modifier.padding(12.dp))
        }
    }
}
