package com.example.ui.stok

import com.example.ui.theme.AppTheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.stock.PriceUpdateDecision
import com.example.ui.components.PrimaryThumbButton
import com.example.ui.components.ReceiptCard
import com.example.ui.components.SecondaryInkButton
import com.example.util.formatRupiah
import com.example.util.formatUnitCostX100
import java.util.Locale
import kotlin.math.abs

@Composable
fun InitialPriceOfferDialog(
    decision: PriceUpdateDecision.OfferInitialPrice,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val ing = decision.ingredient
    val unitPriceText = formatUnitCostX100(decision.candidateUnitCostX100)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = {
            Text(
                text = "Isi Harga Bahan",
                style = MaterialTheme.typography.titleLarge,
                color = AppTheme.colors.onSurface,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Isi harga bahan ${ing.name} dengan $unitPriceText per ${ing.unitLabel}?",
                    style = MaterialTheme.typography.bodyLarge,
                    color = AppTheme.colors.onSurface
                )
                Text(
                    text = "Riwayat pesanan dan laporan lama tidak akan berubah.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.testTag("initial_price_confirm_button")
            ) {
                Text("Perbarui harga", fontWeight = FontWeight.Bold, color = AppTheme.colors.primary)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("initial_price_dismiss_button")
            ) {
                Text("Biarkan", color = AppTheme.colors.onSurface)
            }
        }
    )
}

@Composable
fun PriceUpdateImpactSheetContent(
    decision: PriceUpdateDecision.AskConfirmation,
    hppEnabled: Boolean,
    onConfirm: (alwaysAuto: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var alwaysAuto by remember(decision.ingredient.id) { mutableStateOf(false) }
    val ing = decision.ingredient
    val isUp = decision.changePct >= 0.0
    val pctText = String.format(Locale.US, "%s%.1f%%", if (isUp) "+" else "-", abs(decision.changePct))
    val badgeBg = when {
        decision.isSharpChange && isUp -> AppTheme.colors.dangerContainer
        decision.isSharpChange && !isUp -> AppTheme.colors.successContainer
        else -> AppTheme.colors.warningContainer
    }
    val badgeFg = when {
        decision.isSharpChange && isUp -> AppTheme.colors.danger
        decision.isSharpChange && !isUp -> AppTheme.colors.success
        else -> AppTheme.colors.warning
    }
    val sharpText = when {
        decision.isSharpChange && isUp -> "naik tajam"
        decision.isSharpChange && !isUp -> "turun tajam"
        isUp -> "naik"
        else -> "turun"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .padding(bottom = 24.dp)
            .testTag("price_update_impact_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Perbarui Harga Bahan?",
            style = MaterialTheme.typography.titleLarge,
            color = AppTheme.colors.onSurface,
            fontWeight = FontWeight.Bold
        )

        ReceiptCard(
            modifier = Modifier.fillMaxWidth(),
            borderStroke = BorderStroke(if (decision.isSharpChange) 2.dp else 1.5.dp, AppTheme.colors.onSurface)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = ing.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = AppTheme.colors.onSurface,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .background(badgeBg, AppTheme.shapes.card)
                            .border(1.dp, badgeFg, AppTheme.shapes.card)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "$pctText · $sharpText",
                            style = MaterialTheme.typography.labelMedium,
                            color = badgeFg,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Text(
                    text = "${formatUnitCostX100(decision.previousUnitCostX100)} → ${formatUnitCostX100(decision.candidateUnitCostX100)} / ${ing.unitLabel}",
                    style = AppTheme.moneyTextStyle.copy(fontSize = 15.sp),
                    color = AppTheme.colors.onSurface
                )
                Text(
                    text = "Hanya berlaku untuk perhitungan berikutnya. Laporan dan pesanan lama tidak berubah.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant
                )
            }
        }

        if (hppEnabled && decision.affectedMenus.isNotEmpty()) {
            Text(
                text = "Dampak ke Menu (${decision.affectedMenus.size})",
                style = MaterialTheme.typography.labelLarge,
                color = AppTheme.colors.onSurface,
                fontWeight = FontWeight.Bold
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(decision.affectedMenus, key = { it.menuItemId }) { row ->
                    ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = row.menuName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = AppTheme.colors.onSurface,
                                fontWeight = FontWeight.Bold
                            )
                            if (row.isManualHpp) {
                                Text(
                                    text = "HPP manual, tidak berubah",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppTheme.colors.onSurfaceVariant
                                )
                            } else {
                                val oldHpp = row.oldHpp?.let(::formatRupiah) ?: "-"
                                val newHpp = row.newHpp?.let(::formatRupiah) ?: "-"
                                val oldM = row.oldMarginPct?.let { String.format(Locale.US, "%.0f%%", it) } ?: "-"
                                val newM = row.newMarginPct?.let { String.format(Locale.US, "%.0f%%", it) } ?: "-"
                                Text(
                                    text = "HPP $oldHpp → $newHpp · Margin $oldM → $newM",
                                    style = AppTheme.moneyTextStyle.copy(fontSize = 12.sp),
                                    color = AppTheme.colors.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable { alwaysAuto = !alwaysAuto }
                .testTag("price_update_always_auto_checkbox"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = alwaysAuto,
                onCheckedChange = { alwaysAuto = it },
                colors = CheckboxDefaults.colors(checkedColor = AppTheme.colors.primary)
            )
            Text(
                text = "Selalu perbarui otomatis untuk bahan ini",
                style = MaterialTheme.typography.bodyMedium,
                color = AppTheme.colors.onSurface
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SecondaryInkButton(
                text = "Biarkan",
                minHeight = 48.dp,
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
                testTag = "price_update_keep_button"
            )
            PrimaryThumbButton(
                text = "Perbarui harga",
                minHeight = 48.dp,
                onClick = { onConfirm(alwaysAuto) },
                modifier = Modifier.weight(1f),
                testTag = "price_update_confirm_button"
            )
        }
    }
}
