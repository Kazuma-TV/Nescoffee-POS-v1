package com.example.ui.pengaturan

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.AppBadge
import com.example.ui.components.AppButton
import com.example.ui.components.AppButtonVariant
import com.example.ui.components.AppCard
import com.example.ui.components.AppChip
import com.example.ui.components.AppSwitch
import com.example.ui.components.SectionHeader
import com.example.ui.theme.AppTheme
import com.example.ui.theme.AppearancePresetStore
import com.example.ui.theme.AppearanceSettings
import com.example.ui.theme.ContrastGuardCalculator
import com.example.ui.theme.CustomAppearancePreset
import com.example.ui.theme.DensityPreset
import com.example.ui.theme.DeviceTierClassifier
import com.example.ui.theme.PalettePreset
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TampilanAdvancedSection(
    appearance: AppearanceSettings,
    isDark: Boolean,
    onUpdate: (AppearanceSettings) -> Unit
) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val deviceTier = remember(context) { DeviceTierClassifier.detect(context) }

    var hexInput by remember(appearance.customAccentHex) {
        mutableStateOf(appearance.customAccentHex ?: ContrastGuardCalculator.formatHexColor(appearance.seedArgb()))
    }
    val parsedHex = remember(hexInput) { ContrastGuardCalculator.parseHexColor(hexInput) }
    val surfaceArgb = if (isDark) 0xFF1C1C1EL else 0xFFFFFFFFL
    val contrastRatio = remember(parsedHex, surfaceArgb) {
        parsedHex?.let { ContrastGuardCalculator.contrastRatio(it, surfaceArgb) }
    }
    val meetsAa = contrastRatio != null && contrastRatio >= ContrastGuardCalculator.WCAG_AA_NORMAL_TEXT
    val presets = remember(appearance.customPresetsJson) {
        AppearancePresetStore.decode(appearance.customPresetsJson)
    }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.lg)) {
        // Live Mini Preview Card
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            SectionHeader("Pratinjau Kustomisasi")
            val previewRadius = (appearance.cornerRadiusOverrideDp ?: AppTheme.shapes.cardRadius.value.roundToInt()).dp
            val previewBorder = (appearance.borderWidthOverrideDp ?: AppTheme.borders.cardWidth.value).dp
            val previewCols = appearance.clampedKasirColumns()
            val previewScale = appearance.clampedFontScale()

            Surface(
                shape = RoundedCornerShape(previewRadius),
                color = colors.background,
                border = if (previewBorder > 0.dp) BorderStroke(previewBorder, colors.outline) else null,
                shadowElevation = if (appearance.cardShadowEnabled == true) 3.dp else 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("appearance_live_mini_preview")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Profil perangkat: ${deviceTier.label}",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant
                        )
                        AppBadge(
                            text = "${previewCols} kolom",
                            containerColor = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        repeat(previewCols) { idx ->
                            Surface(
                                shape = RoundedCornerShape(previewRadius.coerceAtMost(20.dp)),
                                color = colors.surface,
                                border = if (previewBorder > 0.dp) BorderStroke(previewBorder, colors.outlineVariant) else null,
                                shadowElevation = if (appearance.cardShadowEnabled == true) 2.dp else 0.dp,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = if (idx == 0) "Kopi Susu" else if (idx == 1) "Americano" else "Matcha",
                                        fontSize = (12f * previewScale).sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.onSurface,
                                        maxLines = 1
                                    )
                                    if (appearance.showMenuSubtitle) {
                                        Text(
                                            text = "Rp 15.000",
                                            fontSize = (10f * previewScale).sp,
                                            color = colors.primary
                                        )
                                    }
                                    if (appearance.showStockBadge) {
                                        AppBadge(
                                            text = "Sisa 12",
                                            containerColor = colors.successContainer,
                                            contentColor = colors.success
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Hex Accent + WCAG AA Guard
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            SectionHeader("Warna Aksen Hex & Kontras")
            AppCard {
                Column(
                    modifier = Modifier.padding(spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(AppTheme.shapes.chip)
                                .background(parsedHex?.let { Color(it.toInt()) } ?: colors.primary)
                                .border(1.dp, colors.outline, AppTheme.shapes.chip)
                        )
                        OutlinedTextField(
                            value = hexInput,
                            onValueChange = { raw ->
                                hexInput = raw.take(9)
                                val p = ContrastGuardCalculator.parseHexColor(raw)
                                if (p != null) {
                                    onUpdate(
                                        appearance.copy(
                                            palette = PalettePreset.CUSTOM,
                                            customAccentHex = ContrastGuardCalculator.formatHexColor(p)
                                        )
                                    )
                                }
                            },
                            label = { Text("Kode Hex (#RRGGBB)") },
                            singleLine = true,
                            isError = hexInput.isNotBlank() && parsedHex == null,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("input_custom_accent_hex")
                        )
                    }
                    if (contrastRatio != null) {
                        val ratioStr = String.format(java.util.Locale.US, "%.2f:1", contrastRatio)
                        Text(
                            text = if (meetsAa) {
                                "Kontras $ratioStr (Memenuhi WCAG AA)"
                            } else {
                                "Kontras $ratioStr (< 4.5:1) — disarankan dikoreksi otomatis"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (meetsAa) colors.success else colors.warning,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (!meetsAa && parsedHex != null) {
                            AppButton(
                                text = "Koreksi Otomatis WCAG AA",
                                onClick = {
                                    val fixed = ContrastGuardCalculator.ensureWcagAaAccentOnSurface(parsedHex, surfaceArgb)
                                    val fixedHex = ContrastGuardCalculator.formatHexColor(fixed)
                                    hexInput = fixedHex
                                    onUpdate(
                                        appearance.copy(
                                            palette = PalettePreset.CUSTOM,
                                            customAccentHex = fixedHex
                                        )
                                    )
                                },
                                variant = AppButtonVariant.SECONDARY,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("btn_fix_accent_contrast")
                            )
                        }
                    }
                }
            }
        }

        // Shape, Border, Shadow Overrides
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            SectionHeader("Bentuk, Garis & Bayangan")
            AppCard {
                Column(
                    modifier = Modifier.padding(spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    val curRadius = (appearance.cornerRadiusOverrideDp ?: AppTheme.shapes.cardRadius.value.roundToInt()).toFloat()
                    Text("Radius sudut: ${curRadius.roundToInt()} dp", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = curRadius,
                        onValueChange = { onUpdate(appearance.copy(cornerRadiusOverrideDp = it.roundToInt().coerceIn(0, 24))) },
                        valueRange = 0f..24f,
                        colors = SliderDefaults.colors(thumbColor = colors.primary, activeTrackColor = colors.primary),
                        modifier = Modifier.testTag("slider_corner_radius")
                    )

                    val curBorder = appearance.borderWidthOverrideDp ?: AppTheme.borders.cardWidth.value
                    Text(
                        "Ketebalan garis: ${String.format(java.util.Locale.US, "%.1f", curBorder)} dp",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Slider(
                        value = curBorder,
                        onValueChange = { onUpdate(appearance.copy(borderWidthOverrideDp = it.coerceIn(0f, 2f))) },
                        valueRange = 0f..2f,
                        colors = SliderDefaults.colors(thumbColor = colors.primary, activeTrackColor = colors.primary),
                        modifier = Modifier.testTag("slider_border_width")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Bayangan kartu", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("Aktifkan elevasi halus pada kartu menu & ringkasan", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                        AppSwitch(
                            checked = appearance.cardShadowEnabled ?: (AppTheme.borders.cardShadowElevation > 0.dp),
                            onCheckedChange = { onUpdate(appearance.copy(cardShadowEnabled = it)) },
                            modifier = Modifier.testTag("switch_card_shadow")
                        )
                    }
                }
            }
        }

        // Kasir Grid, Font Scale & Density
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            SectionHeader("Grid Kasir, Font & Kepadatan")
            AppCard {
                Column(
                    modifier = Modifier.padding(spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    Text("Jumlah kolom menu Kasir", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 2, 3).forEach { cols ->
                            AppChip(
                                label = "$cols Kolom",
                                selected = appearance.clampedKasirColumns() == cols,
                                onClick = { onUpdate(appearance.copy(kasirGridColumns = cols)) },
                                testTag = "kasir_cols_$cols"
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Tampilkan subjudul harga di pratinjau", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        AppSwitch(
                            checked = appearance.showMenuSubtitle,
                            onCheckedChange = { onUpdate(appearance.copy(showMenuSubtitle = it)) },
                            modifier = Modifier.testTag("switch_show_menu_subtitle")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Tampilkan badge sisa stok di Kasir", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        AppSwitch(
                            checked = appearance.showStockBadge,
                            onCheckedChange = { onUpdate(appearance.copy(showStockBadge = it)) },
                            modifier = Modifier.testTag("switch_show_stock_badge")
                        )
                    }

                    val curScale = appearance.clampedFontScale()
                    Text(
                        "Skala font: ${(curScale * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Slider(
                        value = curScale,
                        onValueChange = { onUpdate(appearance.copy(fontScale = it.coerceIn(AppearanceSettings.MIN_FONT_SCALE, AppearanceSettings.MAX_FONT_SCALE))) },
                        valueRange = AppearanceSettings.MIN_FONT_SCALE..AppearanceSettings.MAX_FONT_SCALE,
                        colors = SliderDefaults.colors(thumbColor = colors.primary, activeTrackColor = colors.primary),
                        modifier = Modifier.testTag("slider_font_scale")
                    )

                    Text("Kepadatan jarak (target sentuh tetap ≥ 48 dp)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DensityPreset.entries.forEach { d ->
                            AppChip(
                                label = d.label,
                                selected = appearance.densityPreset == d,
                                onClick = { onUpdate(appearance.copy(densityPreset = d)) },
                                testTag = "density_${d.key.lowercase()}"
                            )
                        }
                    }
                }
            }
        }

        // 3 Custom Preset Slots
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            SectionHeader("3 Slot Preset Tampilan")
            (1..AppearancePresetStore.SLOT_COUNT).forEach { slot ->
                val saved = presets[slot]
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(spacing.md),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (saved != null) "Slot $slot · ${saved.name} (${saved.styleKey}, ${saved.kasirGridColumns} kol)" else "Slot $slot · Kosong",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AppButton(
                                text = "Simpan",
                                onClick = {
                                    val nextMap = presets.toMutableMap()
                                    nextMap[slot] = CustomAppearancePreset.fromAppearance(
                                        slot = slot,
                                        name = "Gaya $slot",
                                        a = appearance
                                    )
                                    onUpdate(appearance.copy(customPresetsJson = AppearancePresetStore.encode(nextMap)))
                                },
                                variant = AppButtonVariant.SECONDARY,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("preset_save_$slot")
                            )
                            if (saved != null) {
                                AppButton(
                                    text = "Pakai",
                                    onClick = { onUpdate(saved.applyTo(appearance)) },
                                    variant = AppButtonVariant.PRIMARY,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("preset_apply_$slot")
                                )
                                AppButton(
                                    text = "Hapus",
                                    onClick = {
                                        val nextMap = presets.toMutableMap()
                                        nextMap.remove(slot)
                                        onUpdate(appearance.copy(customPresetsJson = AppearancePresetStore.encode(nextMap)))
                                    },
                                    variant = AppButtonVariant.SECONDARY,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("preset_delete_$slot")
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
