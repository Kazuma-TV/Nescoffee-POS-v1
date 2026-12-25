package com.example.ui.pengaturan

import android.app.TimePickerDialog
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.AppButton
import com.example.ui.components.AppButtonVariant
import com.example.ui.components.AppCard
import com.example.ui.components.AppChip
import com.example.ui.components.AppSegmented
import com.example.ui.components.AppSwitch
import com.example.ui.components.AppTopBar
import com.example.ui.components.SectionHeader
import com.example.ui.theme.AppStyle
import com.example.ui.theme.AppTheme
import com.example.ui.theme.AppearanceSettings
import com.example.ui.theme.ColorMode
import com.example.ui.theme.ColorModeLogic
import com.example.ui.theme.ContrastMode
import com.example.ui.theme.EffectLevel
import com.example.ui.theme.MotionMode
import com.example.ui.theme.MotionResolver
import com.example.ui.theme.PalettePreset
import com.example.ui.theme.buildAppColors
import com.example.ui.theme.buildAppShapes
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TampilanScreen(
    appearance: AppearanceSettings,
    isCurrentlyDark: Boolean,
    onUpdate: (AppearanceSettings) -> Unit,
    onResetToClassic: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val isLowRam = remember { MotionResolver.isLowRamDevice(context) }
    val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val paletteDisabled = appearance.style == AppStyle.MATERIAL3 && appearance.dynamicColor && supportsDynamic
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent)
    ) {
        AppTopBar(
            title = "Tampilan",
            collapseFraction = 1f,
            navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("tampilan_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Kembali",
                        tint = colors.onSurface
                    )
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(horizontal = spacing.screenPadding, vertical = spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.lg)
        ) {
            // 1. Gaya (4 live mini preview cards)
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                SectionHeader("Gaya")
                val rows = AppStyle.entries.chunked(2)
                rows.forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.md)
                    ) {
                        pair.forEach { styleOption ->
                            StylePreviewCard(
                                style = styleOption,
                                selected = appearance.style == styleOption,
                                previewAppearance = appearance.copy(style = styleOption),
                                isDark = isCurrentlyDark,
                                onClick = { onUpdate(appearance.copy(style = styleOption)) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("style_card_${styleOption.key.lowercase()}")
                            )
                        }
                    }
                }
            }

            // 2. Mode warna
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                SectionHeader("Mode warna")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    ColorMode.entries.forEach { mode ->
                        AppChip(
                            label = mode.label,
                            selected = appearance.colorMode == mode,
                            onClick = { onUpdate(appearance.copy(colorMode = mode)) },
                            testTag = "color_mode_${mode.key.lowercase()}"
                        )
                    }
                }
                if (appearance.colorMode == ColorMode.JADWAL) {
                    AppCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(spacing.md),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            ScheduleTimeButton(
                                label = "Mulai gelap",
                                minuteOfDay = appearance.scheduleStartMinute,
                                onPick = {
                                    openTimePicker(context, appearance.scheduleStartMinute) { h, m ->
                                        onUpdate(appearance.copy(scheduleStartMinute = h * 60 + m))
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            ScheduleTimeButton(
                                label = "Mulai terang",
                                minuteOfDay = appearance.scheduleEndMinute,
                                onPick = {
                                    openTimePicker(context, appearance.scheduleEndMinute) { h, m ->
                                        onUpdate(appearance.copy(scheduleEndMinute = h * 60 + m))
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // 3. Palet warna + Warna dinamis (M3)
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                SectionHeader("Palet warna")
                if (appearance.style == AppStyle.MATERIAL3 && supportsDynamic) {
                    AppCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.lg, vertical = spacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = "Warna dinamis (Material You)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.onSurface,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Ikuti warna wallpaper perangkat",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                            AppSwitch(
                                checked = appearance.dynamicColor,
                                onCheckedChange = { onUpdate(appearance.copy(dynamicColor = it)) },
                                modifier = Modifier.testTag("switch_dynamic_color")
                            )
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    PalettePreset.entries.forEach { preset ->
                        val isSelected = appearance.palette == preset
                        val swatchColor = if (preset == PalettePreset.CUSTOM) {
                            Color(appearance.copy(palette = PalettePreset.CUSTOM).seedArgb().toInt())
                        } else {
                            Color(preset.seedArgb.toInt())
                        }
                        AppCard(
                            onClick = if (paletteDisabled) null else ({ onUpdate(appearance.copy(palette = preset)) }),
                            containerColor = if (isSelected && !paletteDisabled) colors.primaryContainer else colors.surface,
                            borderStroke = BorderStroke(
                                width = if (isSelected && !paletteDisabled) 2.dp else 1.dp,
                                color = if (isSelected && !paletteDisabled) colors.primary else colors.outline
                            ),
                            useGlass = false,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("palette_${preset.key.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(if (paletteDisabled) swatchColor.copy(alpha = 0.4f) else swatchColor)
                                        .border(1.dp, colors.outline, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected && !paletteDisabled) {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (paletteDisabled) colors.onSurfaceVariant.copy(alpha = 0.5f) else colors.onSurface,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                if (appearance.palette == PalettePreset.CUSTOM && !paletteDisabled) {
                    val liveSwatch = Color(appearance.seedArgb().toInt())
                    AppCard {
                        Column(
                            modifier = Modifier.padding(spacing.lg),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(AppTheme.shapes.chip)
                                        .background(liveSwatch)
                                        .border(1.dp, colors.outline, AppTheme.shapes.chip)
                                )
                                Text(
                                    text = "Warna kustom (kontras dikoreksi otomatis)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurface
                                )
                            }
                            Text(
                                text = "Rona: ${appearance.customHue.roundToInt()}°",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant
                            )
                            Slider(
                                value = appearance.customHue,
                                onValueChange = { onUpdate(appearance.copy(customHue = it)) },
                                valueRange = 0f..360f,
                                colors = SliderDefaults.colors(thumbColor = colors.primary, activeTrackColor = colors.primary)
                            )
                            Text(
                                text = "Intensitas: ${(appearance.customSaturation * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant
                            )
                            Slider(
                                value = appearance.customSaturation,
                                onValueChange = { onUpdate(appearance.copy(customSaturation = it)) },
                                valueRange = AppearanceSettings.MIN_CUSTOM_SATURATION..AppearanceSettings.MAX_CUSTOM_SATURATION,
                                colors = SliderDefaults.colors(thumbColor = colors.primary, activeTrackColor = colors.primary)
                            )
                        }
                    }
                }
            }

            // 4. Transparansi kaca (Kaca only)
            if (appearance.style == AppStyle.KACA) {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    SectionHeader("Transparansi kaca")
                    AppCard {
                        Column(
                            modifier = Modifier.padding(spacing.lg),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs)
                        ) {
                            Text(
                                text = "Opasitas panel: ${(appearance.clampedGlassOpacity() * 100).roundToInt()}%",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface
                            )
                            Slider(
                                value = appearance.clampedGlassOpacity().coerceIn(0.60f, 0.95f),
                                onValueChange = { onUpdate(appearance.copy(glassOpacity = it.coerceIn(0.60f, 0.95f))) },
                                valueRange = 0.60f..AppearanceSettings.MAX_GLASS_OPACITY,
                                colors = SliderDefaults.colors(thumbColor = colors.primary, activeTrackColor = colors.primary),
                                modifier = Modifier.testTag("slider_glass_opacity")
                            )
                        }
                    }
                }
            }

            // 5. Efek visual
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                val activeEffects = appearance.resolvedEffects(isLowRam, Build.VERSION.SDK_INT)
                SectionHeader("Efek visual")
                AppSegmented(
                    options = EffectLevel.entries,
                    selected = activeEffects,
                    labelProvider = { it.label },
                    onSelect = { onUpdate(appearance.copy(effects = it)) }
                )
            }

            // 6. Kontras terik
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                SectionHeader("Kontras terik")
                AppSegmented(
                    options = ContrastMode.entries,
                    selected = appearance.contrast,
                    labelProvider = { it.label },
                    onSelect = { onUpdate(appearance.copy(contrast = it)) }
                )
            }

            // 7. Animasi
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                SectionHeader("Animasi")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    MotionMode.entries.forEach { mode ->
                        AppChip(
                            label = mode.label,
                            selected = appearance.motion == mode,
                            onClick = { onUpdate(appearance.copy(motion = mode)) },
                            testTag = "motion_mode_${mode.key.lowercase()}"
                        )
                    }
                }
            }

            // 8. Haptik
            AppCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.lg, vertical = spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Haptik",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Text(
                            text = "Getaran halus saat menekan tombol & tab",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    AppSwitch(
                        checked = appearance.hapticsEnabled,
                        onCheckedChange = { onUpdate(appearance.copy(hapticsEnabled = it)) },
                        modifier = Modifier.testTag("switch_haptics")
                    )
                }
            }

            // 8b. Navigasi
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                SectionHeader("Navigasi")
                AppCard {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.lg, vertical = spacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = "Geser antar tab",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface
                                )
                                Text(
                                    text = "Pindah tab utama dengan usapan kiri atau kanan",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                            AppSwitch(
                                checked = appearance.swipeBetweenTabs,
                                onCheckedChange = { onUpdate(appearance.copy(swipeBetweenTabs = it)) },
                                modifier = Modifier.testTag("switch_swipe_between_tabs")
                            )
                        }
                    }
                }
            }

            // 8c. Kustomisasi Lanjutan & 3 Preset Slot
            TampilanAdvancedSection(
                appearance = appearance,
                isDark = isCurrentlyDark,
                onUpdate = onUpdate
            )

            // 9. Reset tampilan
            AppButton(
                text = "Reset tampilan",
                onClick = onResetToClassic,
                variant = AppButtonVariant.SECONDARY,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reset_appearance_button")
            )
            Spacer(Modifier.height(spacing.lg))
        }
    }
}

@Composable
private fun StylePreviewCard(
    style: AppStyle,
    selected: Boolean,
    previewAppearance: AppearanceSettings,
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val previewColors = remember(previewAppearance, isDark) {
        buildAppColors(previewAppearance, isDark = isDark, highContrast = false)
    }
    val previewShapes = remember(style) { buildAppShapes(style) }
    val outerColors = AppTheme.colors

    AppCard(
        onClick = onClick,
        borderStroke = BorderStroke(
            width = if (selected) 2.5.dp else 1.dp,
            color = if (selected) outerColors.primary else outerColors.outline
        ),
        useGlass = false,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Live mini preview (4 tiles + cart bar + bottom bar)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp)
                    .clip(RoundedCornerShape(previewShapes.cardRadius.coerceAtMost(14.dp)))
                    .then(
                        if (style == AppStyle.KACA) {
                            Modifier.background(
                                Brush.verticalGradient(
                                    listOf(previewColors.background, previewColors.backgroundGradientEnd)
                                )
                            )
                        } else {
                            Modifier.background(previewColors.background)
                        }
                    )
                    .border(
                        width = if (style == AppStyle.KLASIK) 1.dp else 0.5.dp,
                        color = previewColors.outline.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(previewShapes.cardRadius.coerceAtMost(14.dp))
                    )
                    .padding(6.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // 4 mini menu tiles (2x2)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(2) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                repeat(2) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(18.dp)
                                            .clip(RoundedCornerShape(previewShapes.cardRadius.coerceAtMost(8.dp)))
                                            .background(previewColors.surface.copy(alpha = if (style == AppStyle.KACA) 0.72f else 1f))
                                            .then(
                                                if (style == AppStyle.KLASIK) Modifier.border(
                                                    0.75.dp,
                                                    previewColors.outline,
                                                    RoundedCornerShape(previewShapes.cardRadius.coerceAtMost(8.dp))
                                                ) else Modifier
                                            )
                                    )
                                }
                            }
                        }
                    }
                    // Mini cart bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .clip(if (style == AppStyle.KACA || style == AppStyle.MATERIAL3) CircleShape else RoundedCornerShape(4.dp))
                            .background(previewColors.primary)
                    )
                    // Mini bottom bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .clip(if (style == AppStyle.KACA) CircleShape else RoundedCornerShape(3.dp))
                            .background(previewColors.surface.copy(alpha = if (style == AppStyle.KACA) 0.8f else 1f))
                            .padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 14.dp, height = 6.dp)
                                .clip(CircleShape)
                                .background(previewColors.primary)
                        )
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(previewColors.onSurfaceVariant.copy(alpha = 0.45f))
                        )
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(previewColors.onSurfaceVariant.copy(alpha = 0.45f))
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = style.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = outerColors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = style.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = outerColors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (selected) {
                    Spacer(Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(outerColors.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = "Dipilih",
                            tint = outerColors.onPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleTimeButton(
    label: String,
    minuteOfDay: Int,
    onPick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(AppTheme.shapes.button)
            .background(colors.surfaceAlt)
            .border(1.dp, colors.outline, AppTheme.shapes.button)
            .clickable(onClick = onPick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            Text(
                ColorModeLogic.formatMinuteOfDay(minuteOfDay),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface
            )
        }
        Icon(Icons.Outlined.Schedule, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
    }
}

private fun openTimePicker(
    context: android.content.Context,
    initialMinuteOfDay: Int,
    onSelected: (hour: Int, minute: Int) -> Unit
) {
    val safe = initialMinuteOfDay.coerceIn(0, 1439)
    TimePickerDialog(
        context,
        { _, hour, minute -> onSelected(hour, minute) },
        safe / 60,
        safe % 60,
        true
    ).show()
}
