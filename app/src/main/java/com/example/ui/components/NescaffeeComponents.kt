package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AppTheme

val ReceiptCornerRadius = 8.dp
val ReceiptShape = RoundedCornerShape(ReceiptCornerRadius)

@Composable
fun ReceiptCard(
    modifier: Modifier = Modifier,
    containerColor: Color? = null,
    borderStroke: BorderStroke? = null,
    isMoneyCard: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    AppCard(
        modifier = modifier,
        containerColor = containerColor ?: AppTheme.colors.surface,
        borderStroke = borderStroke,
        isMoneyCard = isMoneyCard,
        onClick = onClick,
        content = content
    )
}

@Composable
fun InkFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null
) {
    AppChip(
        label = label,
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        testTag = testTag
    )
}

@Composable
fun PrimaryThumbButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color? = null,
    contentColor: Color? = null,
    minHeight: Dp = 56.dp,
    testTag: String? = null
) {
    AppButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        variant = AppButtonVariant.PRIMARY,
        enabled = enabled,
        containerColor = containerColor,
        contentColor = contentColor,
        minHeight = minHeight,
        testTag = testTag
    )
}

@Composable
fun SecondaryInkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color? = null,
    contentColor: Color? = null,
    minHeight: Dp = 56.dp,
    testTag: String? = null
) {
    AppButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        variant = AppButtonVariant.SECONDARY,
        enabled = enabled,
        containerColor = containerColor,
        contentColor = contentColor,
        minHeight = minHeight,
        testTag = testTag
    )
}

@Composable
fun ReceiptDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(AppTheme.colors.outline.copy(alpha = 0.25f))
            .defaultMinSize(minHeight = AppTheme.borders.hairlineWidth)
    )
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = AppTheme.colors.onBackground,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() }
        )
        trailing?.invoke()
    }
}
