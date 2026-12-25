package com.example.ui.laporan

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AppSettings
import com.example.data.local.SettingsRepository
import com.example.data.report.WeeklySummaryBuilder
import com.example.data.report.WeeklySummaryData
import com.example.data.repository.PosRepository
import com.example.ui.components.AppBadge
import com.example.ui.components.AppButton
import com.example.ui.components.AppButtonVariant
import com.example.ui.components.AppCard
import com.example.ui.components.AppEmptyState
import com.example.ui.components.AppMoneyText
import com.example.ui.components.AppTopBar
import com.example.ui.theme.AppTheme
import com.example.util.BusinessCalendar
import com.example.util.formatDateTimeShort
import com.example.util.formatRupiah

@Composable
fun NewRingkasanMingguanScreen(
    posRepository: PosRepository,
    settingsRepository: SettingsRepository,
    @Suppress("UNUSED_PARAMETER") snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val settings by settingsRepository.settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())
    val defaultWeekStart = remember(settings.cutoffHour) {
        WeeklySummaryBuilder.lastCompletedWeekStartKey(System.currentTimeMillis(), settings.cutoffHour)
    }
    var weekStartKey by remember(defaultWeekStart) { mutableStateOf(defaultWeekStart) }
    var summary by remember { mutableStateOf<WeeklySummaryData?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(weekStartKey, settings.cutoffHour) {
        isLoading = true
        summary = posRepository.loadWeeklySummary(weekStartKey)
        isLoading = false
    }

    val rangeLabel = remember(weekStartKey) {
        WeeklySummaryBuilder.formatRangeShort(weekStartKey, WeeklySummaryBuilder.weekEndDayKey(weekStartKey))
    }

    Column(
        modifier = modifier
            .fillMaxSize()
    ) {
        AppTopBar(
            title = "Ringkasan Mingguan",
            collapseFraction = 1f,
            navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("ringkasan_mingguan_back_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Kembali",
                        tint = colors.onSurface
                    )
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.screenPadding, vertical = spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            // Week navigator card
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { weekStartKey = BusinessCalendar.shiftBusinessDayKey(weekStartKey, -7) },
                        modifier = Modifier.testTag("weekly_prev_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                            contentDescription = "Minggu sebelumnya",
                            tint = colors.onSurface
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = rangeLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Senin–Minggu • data saat ini",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = {
                            val next = BusinessCalendar.shiftBusinessDayKey(weekStartKey, 7)
                            if (next <= defaultWeekStart) weekStartKey = next
                        },
                        enabled = weekStartKey < defaultWeekStart,
                        modifier = Modifier.testTag("weekly_next_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = "Minggu berikutnya",
                            tint = if (weekStartKey < defaultWeekStart) {
                                colors.onSurface
                            } else {
                                colors.onSurfaceVariant.copy(alpha = 0.4f)
                            }
                        )
                    }
                }
            }

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = colors.primary)
                }
            } else {
                val data = summary ?: return@Column
                if (data.transactionCount == 0) {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = spacing.xl),
                            contentAlignment = Alignment.Center
                        ) {
                            AppEmptyState(
                                icon = Icons.Outlined.CalendarMonth,
                                message = "Tidak ada transaksi pada minggu $rangeLabel."
                            )
                        }
                    }
                } else {
                    // Hero weekly KPIs
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        WeeklyHeroKpiCard(
                            label = "Omzet",
                            amount = data.totalOmzet,
                            deltaPct = data.omzetDeltaPct,
                            modifier = Modifier.weight(1f)
                        )
                        WeeklyHeroKpiCard(
                            label = "Laba (sblm gaji)",
                            amount = data.netProfit,
                            deltaPct = data.profitDeltaPct,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spacing.lg, vertical = spacing.md),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Cup terjual", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                Text(
                                    text = "${data.totalCups} cup (${data.transactionCount} trx)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onSurface
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Hari buka", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                Text(
                                    text = "${data.openDaysCount} hari",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onSurface
                                )
                            }
                        }
                    }

                    if (data.topMenus.isNotEmpty()) {
                        AppCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(spacing.lg),
                                verticalArrangement = Arrangement.spacedBy(spacing.sm)
                            ) {
                                Text(
                                    "Top 3 Menu",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onSurface
                                )
                                data.topMenus.forEachIndexed { idx, m ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            AppBadge(
                                                text = "#${idx + 1}",
                                                containerColor = if (idx == 0) colors.primaryContainer else colors.surfaceAlt,
                                                contentColor = if (idx == 0) colors.onPrimaryContainer else colors.onSurface
                                            )
                                            Text(
                                                text = m.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = colors.onSurface
                                            )
                                        }
                                        Text(
                                            text = "${m.cupsSold} cup • ${formatRupiah(m.omzet)}",
                                            style = AppTheme.moneyTextStyle.copy(fontSize = 13.sp),
                                            color = colors.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (data.promoEnabled && data.topPromo != null) {
                        AppCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(spacing.lg),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    "Promo Paling Dipakai",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onSurface
                                )
                                Text(
                                    text = "${data.topPromo.name} • ${data.topPromo.applications}x (gratis ${data.topPromo.freeUnits} cup, diskon ${formatRupiah(data.topPromo.discountAmount)})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (data.stockEnabled) {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(spacing.lg),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "Stok Saat Ini",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface
                            )
                            if (data.lowOrEmptyStockCount > 0) {
                                Text(
                                    text = "${data.lowOrEmptyStockCount} bahan menipis/habis: ${data.topLowStockNames.joinToString(", ")}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.warning
                                )
                            } else {
                                Text(
                                    "Semua stok bahan aman.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.success
                                )
                            }
                        }
                    }
                }

                if (data.kasEnabled) {
                    AppCard(modifier = Modifier.fillMaxWidth(), isMoneyCard = true) {
                        Column(
                            modifier = Modifier.padding(spacing.lg),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs)
                        ) {
                            Text(
                                "Saldo Kas Saat Ini",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Kas tunai", color = colors.onSurfaceVariant)
                                AppMoneyText(data.kasCashBalance, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Saldo QRIS", color = colors.onSurfaceVariant)
                                AppMoneyText(data.kasQrisBalance, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                            }
                        }
                    }
                }

                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.lg),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Backup cloud terakhir",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant
                        )
                        Text(
                            text = data.lastBackupAtMillis?.let(::formatDateTimeShort) ?: "Belum pernah",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                AppButton(
                    text = "Bagikan Ringkasan",
                    variant = AppButtonVariant.PRIMARY,
                    onClick = {
                        val shareText = WeeklySummaryBuilder.formatWhatsAppShareText(data)
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        context.startActivity(Intent.createChooser(intent, "Bagikan ringkasan mingguan"))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("weekly_share_button")
                )
            }

            Spacer(Modifier.height(spacing.lg))
        }
    }
}

@Composable
private fun WeeklyHeroKpiCard(
    label: String,
    amount: Long,
    deltaPct: Double?,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val deltaText = WeeklySummaryBuilder.formatDeltaPct(deltaPct)
    val deltaContainer = when {
        deltaPct == null -> colors.surfaceAlt
        deltaPct >= 0.0 -> colors.successContainer
        else -> colors.dangerContainer
    }
    val deltaContent = when {
        deltaPct == null -> colors.onSurfaceVariant
        deltaPct >= 0.0 -> colors.success
        else -> colors.danger
    }

    AppCard(modifier = modifier, isMoneyCard = true) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.md),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant
            )
            AppMoneyText(
                amount = amount,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                color = colors.onSurface
            )
            AppBadge(
                text = deltaText,
                containerColor = deltaContainer,
                contentColor = deltaContent
            )
        }
    }
}
