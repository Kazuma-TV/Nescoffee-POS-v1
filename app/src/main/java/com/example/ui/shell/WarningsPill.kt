package com.example.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.AppButton
import com.example.ui.components.AppButtonVariant
import com.example.ui.components.AppCard
import com.example.ui.kasir.KasirWarningItem
import com.example.ui.kasir.KasirWarningTarget
import com.example.ui.theme.AppTheme

@Composable
fun WarningsPill(
    warningCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (warningCount <= 0) return
    val colors = AppTheme.colors
    Surface(
        onClick = onClick,
        shape = AppTheme.shapes.pill,
        color = colors.warningContainer,
        border = AppTheme.borders.cardStroke(colors.warning.copy(alpha = 0.65f)),
        modifier = modifier.testTag("warnings_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = "Peringatan",
                tint = colors.warning,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "$warningCount peringatan",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.warning,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun WarningsBannerRow(
    warnings: List<KasirWarningItem>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (warnings.isEmpty()) return
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    AppCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("warnings_banner_row"),
        onClick = onClick,
        containerColor = colors.warningContainer
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.lg, vertical = spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = colors.warning,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${warnings.size} peringatan perlu dicek",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.warning
                )
                Text(
                    text = warnings.first().title,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = "Lihat peringatan",
                tint = colors.warning
            )
        }
    }
}

@Composable
fun WarningsSheetContent(
    warnings: List<KasirWarningItem>,
    onAction: (KasirWarningTarget) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.md)
    ) {
        Text(
            text = "Pusat Peringatan (${warnings.size})",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface
        )
        if (warnings.isEmpty()) {
            Text(
                text = "Semua sistem berjalan normal tanpa peringatan.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
        } else {
            warnings.forEach { item ->
                AppCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = colors.warningContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface
                            )
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        AppButton(
                            text = item.actionLabel,
                            onClick = {
                                onDismiss()
                                onAction(item.target)
                            },
                            variant = AppButtonVariant.PRIMARY,
                            modifier = Modifier.testTag("warning_action_${item.id}")
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(spacing.xs))
        AppButton(
            text = "Tutup",
            onClick = onDismiss,
            variant = AppButtonVariant.SECONDARY,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(spacing.sm))
    }
}
