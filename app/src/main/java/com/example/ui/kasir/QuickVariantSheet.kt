package com.example.ui.kasir

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import com.example.data.local.entity.MenuItemWithVariantGroups
import com.example.data.local.entity.SelectionType
import com.example.data.local.entity.VariantOptionEntity
import com.example.ui.components.AppButton
import com.example.ui.components.AppButtonVariant
import com.example.ui.components.AppChip
import com.example.ui.components.AppMoneyText
import com.example.ui.theme.AppTheme
import com.example.util.formatRupiah

/**
 * Quick variant picker shown on long-press of a menu tile in Kasir.
 * Reuses the item's existing variant groups, defaults, required flags, and price deltas.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickVariantSheetContent(
    item: MenuItemWithVariantGroups,
    onAdd: (Map<Long, List<VariantOptionEntity>>) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val sortedGroups = remember(item) { item.variantGroups.sortedBy { it.group.sortOrder } }

    var selectedByGroup by remember(item.item.id) {
        val defaults = sortedGroups.associate { gwo ->
            val activeOptions = gwo.options.sortedBy { it.sortOrder }
            val picked = if (gwo.group.selectionType == SelectionType.SINGLE) {
                listOfNotNull(activeOptions.firstOrNull { it.isDefault } ?: if (gwo.group.isRequired) activeOptions.firstOrNull() else null)
            } else {
                activeOptions.filter { it.isDefault }
            }
            gwo.group.id to picked
        }
        mutableStateOf(defaults)
    }

    val extraPrice = remember(selectedByGroup) {
        selectedByGroup.values.flatten().sumOf { it.priceDelta }
    }
    val totalPrice = item.item.price + extraPrice

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.md)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.item.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
                AppMoneyText(
                    amount = totalPrice,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                    color = colors.primary
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("quick_variant_close")
            ) {
                Icon(Icons.Outlined.Close, contentDescription = "Tutup", tint = colors.onSurface)
            }
        }

        if (sortedGroups.isEmpty()) {
            Text(
                text = "Menu ini tidak memiliki pilihan varian.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
        } else {
            sortedGroups.forEach { gwo ->
                val activeOptions = gwo.options.sortedBy { it.sortOrder }
                if (activeOptions.isEmpty()) return@forEach
                val current = selectedByGroup[gwo.group.id].orEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = gwo.group.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Text(
                            text = if (gwo.group.isRequired) "Wajib" else "Opsional",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (gwo.group.isRequired) colors.primary else colors.onSurfaceVariant
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        activeOptions.forEach { opt ->
                            val isSelected = current.any { it.id == opt.id }
                            val deltaLabel = when {
                                opt.priceDelta > 0L -> " (+${formatRupiah(opt.priceDelta)})"
                                opt.priceDelta < 0L -> " (-${formatRupiah(kotlin.math.abs(opt.priceDelta))})"
                                else -> ""
                            }
                            AppChip(
                                label = opt.name + deltaLabel,
                                selected = isSelected,
                                onClick = {
                                    val updated = current.toMutableList()
                                    if (gwo.group.selectionType == SelectionType.SINGLE) {
                                        if (isSelected && !gwo.group.isRequired) {
                                            updated.clear()
                                        } else {
                                            updated.clear()
                                            updated.add(opt)
                                        }
                                    } else {
                                        val idx = updated.indexOfFirst { it.id == opt.id }
                                        if (idx >= 0) {
                                            if (!gwo.group.isRequired || updated.size > 1) {
                                                updated.removeAt(idx)
                                            }
                                        } else {
                                            updated.add(opt)
                                        }
                                    }
                                    selectedByGroup = selectedByGroup + (gwo.group.id to updated)
                                },
                                testTag = "quick_var_${gwo.group.id}_${opt.id}"
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(spacing.xs))
        AppButton(
            text = "Tambah • ${formatRupiah(totalPrice)}",
            onClick = { onAdd(selectedByGroup) },
            variant = AppButtonVariant.PRIMARY,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("quick_variant_add_button")
        )
        Spacer(Modifier.height(spacing.xs))
    }
}
