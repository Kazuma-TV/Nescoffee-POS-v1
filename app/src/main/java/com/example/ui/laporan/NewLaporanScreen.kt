package com.example.ui.laporan

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.LockClock
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import com.example.ui.motion.SheetInitialDetent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.KasAccount
import com.example.ui.components.AppBadge
import com.example.ui.components.AppBannerData
import com.example.ui.components.AppButton
import com.example.ui.components.AppButtonVariant
import com.example.ui.components.AppCard
import com.example.ui.components.AppChip
import com.example.ui.components.AppEmptyState
import com.example.ui.components.AppGlassBox
import com.example.ui.components.AppMoneyText
import com.example.ui.components.AppSegmented
import com.example.ui.components.AppTextField
import com.example.ui.components.AppTopBar
import com.example.ui.components.LocalAppOverlayState
import com.example.ui.motion.ExpandableSection
import com.example.ui.motion.FlipCard
import com.example.ui.motion.MorphingIcon
import com.example.ui.motion.MotionTokens
import com.example.ui.motion.parallax
import com.example.ui.motion.rememberScrollTracker
import com.example.ui.theme.AppTheme
import com.example.ui.theme.ResolvedMotionLevel
import com.example.util.formatMilliUnits
import com.example.util.formatRupiah
import com.example.util.formatTimeShort
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NewLaporanScreen(
    viewModel: LaporanViewModel,
    @Suppress("UNUSED_PARAMETER") snackbarHostState: SnackbarHostState,
    onOpenMonthlyReport: () -> Unit,
    onOpenWeeklySummary: () -> Unit,
    onOpenPengeluaran: () -> Unit = {},
    openExpenseSourceId: Long? = null,
    onExpenseSourceOpened: () -> Unit = {},
    headerTrailingSpace: androidx.compose.ui.unit.Dp = 0.dp,
    reselectCounter: Int = 0,
    isPageSettled: Boolean = true,
    modifier: Modifier = Modifier
) {
    var chartsReady by remember { mutableStateOf(isPageSettled) }
    LaunchedEffect(isPageSettled) {
        if (isPageSettled) chartsReady = true
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()
    val overlayState = LocalAppOverlayState.current
    val context = LocalContext.current
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val shapes = AppTheme.shapes

    val listState = rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(reselectCounter) {
        if (reselectCounter > 0) listState.animateScrollToItem(0)
    }
    val collapseFraction by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / 120f).coerceIn(0f, 1f)
        }
    }

    var showCustomRangePicker by remember { mutableStateOf(false) }
    var expandedMenuIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var heroFlipped by remember { mutableStateOf(false) }
    var flippedKpiKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var usageExpanded by remember { mutableStateOf(true) }
    val scrollTracker = rememberScrollTracker()
    val motion = AppTheme.motion
    val drawerIconProgress by animateFloatAsState(
        targetValue = if (overlayState.activeDrawerVisible) 1f else 0f,
        animationSpec = when (motion.level) {
            ResolvedMotionLevel.MATI -> tween(0)
            ResolvedMotionLevel.HEMAT -> tween(MotionTokens.HematFadeMs)
            ResolvedMotionLevel.PENUH -> MotionTokens.PrimarySpring
        },
        label = "laporan_drawer_morph"
    )

    // Deep-link from Kas ledger to an Expense item
    LaunchedEffect(openExpenseSourceId) {
        val targetId = openExpenseSourceId ?: return@LaunchedEffect
        val expense = viewModel.getExpenseById(targetId)
        onExpenseSourceOpened()
        if (expense != null) {
            overlayState.showSheet(
                twoDetents = false,
                initialDetent = SheetInitialDetent.LARGE,
                allowMediumDetent = false,
                forceLargeOnly = true,
                autoExpandOnIme = true
            ) { dismiss ->
                ExpenseQuickEditSheetContent(
                    expense = expense,
                    onSave = { updated ->
                        viewModel.updateExpense(updated)
                        dismiss()
                    },
                    onDelete = {
                        viewModel.deleteExpense(expense.id)
                        dismiss()
                    },
                    onDismiss = dismiss
                )
            }
        }
    }

    LaunchedEffect(event) {
        val ev = event ?: return@LaunchedEffect
        viewModel.consumeEvent()
        when (ev) {
            is LaporanEvent.Message -> {
                overlayState.showBanner(AppBannerData(message = ev.text))
            }
            is LaporanEvent.ShareText -> {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, ev.text)
                }
                context.startActivity(Intent.createChooser(intent, "Bagikan Laporan"))
            }
            is LaporanEvent.ShareCsvUri -> {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_STREAM, ev.uri)
                    putExtra(Intent.EXTRA_SUBJECT, ev.fileName)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "Ekspor CSV Laporan"))
            }
        }
    }

    if (showCustomRangePicker) {
        val pickerState = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { showCustomRangePicker = false },
            confirmButton = {
                TextButton(
                    enabled = pickerState.selectedStartDateMillis != null && pickerState.selectedEndDateMillis != null,
                    onClick = {
                        val s = pickerState.selectedStartDateMillis
                        val e = pickerState.selectedEndDateMillis
                        if (s != null && e != null) {
                            viewModel.setCustomRange(s, e)
                        }
                        showCustomRangePicker = false
                    }
                ) {
                    Text("Terapkan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomRangePicker = false }) { Text("Batal") }
            }
        ) {
            DateRangePicker(state = pickerState, modifier = Modifier.weight(1f))
        }
    }

    val (tunaiShare, qrisShare) = remember(uiState.tunaiTotal, uiState.qrisTotal) {
        computePaymentShare(uiState.tunaiTotal, uiState.qrisTotal)
    }
    val peakHour = remember(uiState.jamRamaiBars) {
        computePeakHourLabel(uiState.jamRamaiBars)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(156.dp)
                .parallax(scrollProvider = { scrollTracker.scrollY }, factor = MotionTokens.ParallaxFactor)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            colors.primary.copy(alpha = 0.09f),
                            Color.Transparent
                        )
                    )
                )
        )
        Column(modifier = Modifier.fillMaxSize()) {
        AppTopBar(
            title = "Laporan",
            collapseFraction = collapseFraction,
            actions = {
                IconButton(
                    onClick = {
                        overlayState.showDrawer(fromEnd = true) { dismiss ->
                            Text(
                                text = "Opsi Ekspor & Laporan",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface
                            )
                            Spacer(Modifier.height(16.dp))
                            AppButton(
                                text = "Ekspor CSV",
                                onClick = {
                                    dismiss()
                                    viewModel.exportCsvReport()
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            AppButton(
                                text = "Bagikan ke WhatsApp",
                                variant = AppButtonVariant.SECONDARY,
                                onClick = {
                                    dismiss()
                                    viewModel.shareWhatsAppReport()
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            AppButton(
                                text = "Ringkasan Mingguan",
                                variant = AppButtonVariant.SECONDARY,
                                onClick = {
                                    dismiss()
                                    onOpenWeeklySummary()
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            AppButton(
                                text = "Laporan Bulanan",
                                variant = AppButtonVariant.SECONDARY,
                                onClick = {
                                    dismiss()
                                    onOpenMonthlyReport()
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            AppButton(
                                text = "Tutup",
                                variant = AppButtonVariant.TEXT,
                                onClick = dismiss,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    },
                    modifier = Modifier.testTag("laporan_export_drawer_button")
                ) {
                    MorphingIcon(
                        progress = drawerIconProgress,
                        color = colors.onSurface,
                        size = 22.dp
                    )
                }
                IconButton(
                    onClick = viewModel::shareWhatsAppReport,
                    modifier = Modifier.testTag("laporan_share_wa_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = "Bagikan WhatsApp",
                        tint = colors.primary
                    )
                }
                if (headerTrailingSpace > 0.dp) {
                    Spacer(Modifier.width(headerTrailingSpace))
                }
            }
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .nestedScroll(scrollTracker.connection)
                .testTag("laporan_list"),
            contentPadding = PaddingValues(
                start = spacing.screenPadding,
                end = spacing.screenPadding,
                top = spacing.xs,
                bottom = 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            // Period Chips
            item(key = "period_chips") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    items(
                        items = ReportPeriod.entries,
                        key = { it.name },
                        contentType = { "period_chip" }
                    ) { period ->
                        AppChip(
                            label = period.label,
                            selected = uiState.period == period,
                            onClick = {
                                if (period == ReportPeriod.KUSTOM) {
                                    showCustomRangePicker = true
                                } else {
                                    viewModel.selectPeriod(period)
                                }
                            },
                            testTag = "laporan_period_${period.name.lowercase()}"
                        )
                    }
                }
            }

            // Period Navigator
            item(key = "period_nav") {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = { viewModel.shiftPeriod(-1) },
                            modifier = Modifier.testTag("laporan_prev_period_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                                contentDescription = "Periode sebelumnya",
                                tint = colors.onSurface
                            )
                        }
                        TextButton(
                            onClick = {
                                if (uiState.period == ReportPeriod.KUSTOM) showCustomRangePicker = true
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(
                                text = uiState.periodTitle.ifBlank { "Memuat..." },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { viewModel.shiftPeriod(1) },
                            enabled = uiState.periodOffset < 0 || uiState.period == ReportPeriod.KUSTOM,
                            modifier = Modifier.testTag("laporan_next_period_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = "Periode berikutnya",
                                tint = if (uiState.periodOffset < 0 || uiState.period == ReportPeriod.KUSTOM) {
                                    colors.onSurface
                                } else {
                                    colors.onSurfaceVariant.copy(alpha = 0.4f)
                                }
                            )
                        }
                    }
                }
            }

            // Hero Omzet Card (flippable for formula/ratio breakdown)
            item(key = "hero_omzet") {
                FlipCard(
                    flipped = heroFlipped,
                    onToggleFlip = { heroFlipped = !heroFlipped },
                    flipLabel = if (heroFlipped) "Ringkas" else "Balik",
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("laporan_hero_flip_card"),
                    front = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = spacing.lg, end = spacing.lg, bottom = spacing.lg),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Total Omzet",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold
                                )
                                AppBadge(
                                    text = "${uiState.totalCups} cup • ${uiState.transactionCount} trx",
                                    containerColor = colors.primaryContainer,
                                    contentColor = colors.onPrimaryContainer
                                )
                            }

                            AppMoneyText(
                                amount = uiState.totalOmzet,
                                style = MaterialTheme.typography.displaySmall.copy(fontSize = 32.sp),
                                color = colors.onSurface,
                                modifier = Modifier.testTag("laporan_hero_omzet")
                            )

                            if (uiState.promoDiscount > 0L) {
                                Text(
                                    text = "Kotor ${formatRupiah(uiState.grossSales)} • Diskon promo -${formatRupiah(uiState.promoDiscount)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.success
                                )
                            }

                            Spacer(Modifier.height(2.dp))

                            // Tunai vs QRIS Split Bar
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(shapes.pill)
                                    .background(colors.surfaceAlt)
                            ) {
                                if (tunaiShare > 0f) {
                                    Box(
                                        modifier = Modifier
                                            .weight(tunaiShare.coerceAtLeast(0.01f))
                                            .fillMaxHeight()
                                            .background(colors.primary)
                                    )
                                }
                                if (qrisShare > 0f) {
                                    Box(
                                        modifier = Modifier
                                            .weight(qrisShare.coerceAtLeast(0.01f))
                                            .fillMaxHeight()
                                            .background(colors.success)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Tunai", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                    AppMoneyText(
                                        amount = uiState.tunaiTotal,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colors.onSurface
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("QRIS", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                    AppMoneyText(
                                        amount = uiState.qrisTotal,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colors.onSurface
                                    )
                                }
                            }
                        }
                    },
                    back = {
                        val avgPerTrx = if (uiState.transactionCount > 0) uiState.totalOmzet / uiState.transactionCount else 0L
                        val avgPerCup = if (uiState.totalCups > 0) uiState.totalOmzet / uiState.totalCups else 0L
                        val tunaiPct = String.format(Locale.US, "%.0f%%", tunaiShare * 100f)
                        val qrisPct = String.format(Locale.US, "%.0f%%", qrisShare * 100f)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = spacing.lg, end = spacing.lg, bottom = spacing.lg),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Rincian Omzet",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface
                            )
                            Text(
                                text = "Rata-rata per transaksi: ${formatRupiah(avgPerTrx)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface
                            )
                            Text(
                                text = "Rata-rata per cup: ${formatRupiah(avgPerCup)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface
                            )
                            Text(
                                text = "Porsi bayar: Tunai $tunaiPct • QRIS $qrisPct",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                            if (uiState.promoDiscount > 0L) {
                                Text(
                                    text = "Total diskon promo: -${formatRupiah(uiState.promoDiscount)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.success
                                )
                            }
                            if (!peakHour.isNullOrBlank()) {
                                Text(
                                    text = "Jam tersibuk: $peakHour",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.primary
                                )
                            }
                        }
                    }
                )
            }

            // KPI Bento Grid
            item(key = "kpi_bento") {
                fun toggleKpi(key: String) {
                    flippedKpiKeys = if (key in flippedKpiKeys) flippedKpiKeys - key else flippedKpiKeys + key
                }
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        val profitLabel = if (uiState.hppEnabled) "Laba bersih" else "Estimasi untung"
                        val profitValue = if (uiState.hppEnabled) uiState.netProfit else uiState.estimatedProfit
                        val profitBack = if (uiState.hppEnabled) {
                            "Omzet - HPP (${formatRupiah(uiState.totalHpp)}) - Pengeluaran (${formatRupiah(uiState.totalExpense)})"
                        } else {
                            "Omzet (${formatRupiah(uiState.totalOmzet)}) - Pengeluaran (${formatRupiah(uiState.totalExpense)})"
                        }
                        KpiBentoCard(
                            label = profitLabel,
                            amount = profitValue,
                            accentColor = if (profitValue >= 0L) colors.success else colors.danger,
                            flipped = "profit" in flippedKpiKeys,
                            onToggleFlip = { toggleKpi("profit") },
                            backDetail = profitBack,
                            modifier = Modifier.weight(1f)
                        )
                        KpiBentoCard(
                            label = "Pengeluaran",
                            amount = uiState.totalExpense,
                            subtitle = if (uiState.expenses.isNotEmpty()) "${uiState.expenses.size} catatan" else null,
                            accentColor = colors.warning,
                            onClick = onOpenPengeluaran,
                            flipped = "expense" in flippedKpiKeys,
                            onToggleFlip = { toggleKpi("expense") },
                            backDetail = "${uiState.expenses.size} catatan. Ketuk kartu untuk kelola pengeluaran.",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (uiState.hppEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            val marginStr = String.format(Locale.US, "%.1f%%", uiState.marginPct)
                            KpiBentoCard(
                                label = "Laba kotor",
                                amount = uiState.grossProfit,
                                subtitle = "Margin $marginStr",
                                accentColor = if (uiState.grossProfit >= 0L) colors.success else colors.danger,
                                flipped = "gross_profit" in flippedKpiKeys,
                                onToggleFlip = { toggleKpi("gross_profit") },
                                backDetail = "Margin kotor $marginStr dari ${uiState.coveredCups} cup tercatat.",
                                modifier = Modifier.weight(1f)
                            )
                            KpiBentoCard(
                                label = "Total HPP",
                                amount = uiState.totalHpp,
                                subtitle = if (uiState.missingHppCups > 0) "${uiState.missingHppCups} cup tanpa HPP" else "${uiState.coveredCups} cup tercatat",
                                accentColor = if (uiState.missingHppCups > 0) colors.warning else colors.onSurface,
                                flipped = "hpp" in flippedKpiKeys,
                                onToggleFlip = { toggleKpi("hpp") },
                                backDetail = if (uiState.missingHppCups > 0) {
                                    "Ada ${uiState.missingHppCups} cup belum punya resep/HPP."
                                } else {
                                    "Semua ${uiState.coveredCups} cup sudah memiliki data HPP."
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (uiState.payrollEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            KpiBentoCard(
                                label = "Gaji dibayar",
                                amount = uiState.payrollPaidTotal,
                                accentColor = colors.onSurface,
                                flipped = "payroll_paid" in flippedKpiKeys,
                                onToggleFlip = { toggleKpi("payroll_paid") },
                                backDetail = "Total pembayaran gaji karyawan pada periode ini.",
                                modifier = Modifier.weight(1f)
                            )
                            KpiBentoCard(
                                label = "Laba setelah gaji",
                                amount = uiState.profitAfterPayroll,
                                accentColor = if (uiState.profitAfterPayroll >= 0L) colors.success else colors.danger,
                                flipped = "profit_after_payroll" in flippedKpiKeys,
                                onToggleFlip = { toggleKpi("profit_after_payroll") },
                                backDetail = "Laba bersih dikurangi gaji dibayar (${formatRupiah(uiState.payrollPaidTotal)}).",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if (uiState.kasEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            KpiBentoCard(
                                label = "Saldo kas tunai",
                                amount = uiState.kasCashBalance,
                                accentColor = colors.primary,
                                modifier = Modifier.weight(1f)
                            )
                            KpiBentoCard(
                                label = "Saldo QRIS",
                                amount = uiState.kasQrisBalance,
                                accentColor = colors.success,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    if ((uiState.stockEnabled || uiState.hppEnabled) && uiState.stockPurchaseTotal > 0L) {
                        AppCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = spacing.lg, vertical = spacing.md),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Belanja bahan (info)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurfaceVariant
                                )
                                AppMoneyText(
                                    amount = uiState.stockPurchaseTotal,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // Quick Report Sub-screens
            item(key = "quick_reports") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    AppCard(
                        modifier = Modifier
                            .weight(1f)
                            .testTag("open_monthly_report_button"),
                        onClick = onOpenMonthlyReport
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 60.dp)
                                .padding(spacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            Icon(
                                Icons.Outlined.Description,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Bulanan",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "PDF & CSV",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                    }
                    AppCard(
                        modifier = Modifier
                            .weight(1f)
                            .testTag("open_weekly_summary_button"),
                        onClick = onOpenWeeklySummary
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 60.dp)
                                .padding(spacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            Icon(
                                Icons.Outlined.CalendarMonth,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Mingguan",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Senin–Minggu",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Tutup Kasir Card (only on current Today view)
            if (uiState.isCurrentTodayView) {
                item(key = "tutup_kasir") {
                    val closed = uiState.dailyCloseRecord
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(spacing.lg),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.LockClock,
                                        contentDescription = null,
                                        tint = if (closed != null) colors.success else colors.primary
                                    )
                                    Text(
                                        text = if (closed != null) {
                                            "Kasir ditutup (${formatTimeShort(closed.closedAtMillis)})"
                                        } else {
                                            "Tutup Kasir Hari Ini"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.onSurface
                                    )
                                }
                                if (closed?.editedAfterClose == true) {
                                    AppBadge(
                                        text = "Diedit",
                                        containerColor = colors.warningContainer,
                                        contentColor = colors.warning
                                    )
                                }
                            }
                            if (closed?.editedAfterClose == true) {
                                Text(
                                    text = "Ada pesanan yang diedit setelah tutup kasir. Tutup ulang untuk memperbarui ringkasan.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.warning
                                )
                            } else if (closed == null) {
                                Text(
                                    text = "Simpan ringkasan hari ini dan jadwalkan backup otomatis.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                            AppButton(
                                text = if (closed != null) "Tutup kasir ulang" else "Tutup kasir",
                                onClick = {
                                    overlayState.showSheet(
                                        twoDetents = false,
                                        initialDetent = SheetInitialDetent.LARGE,
                                        allowMediumDetent = false,
                                        forceLargeOnly = true,
                                        autoExpandOnIme = true
                                    ) { dismiss ->
                                        TutupKasirSheetContent(
                                            uiState = uiState,
                                            onConfirm = { countedCash ->
                                                viewModel.performDailyClose(countedCash)
                                                dismiss()
                                            },
                                            onDismiss = dismiss
                                        )
                                    }
                                },
                                variant = if (closed != null) AppButtonVariant.SECONDARY else AppButtonVariant.PRIMARY,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("tutup_kasir_button")
                            )
                        }
                    }
                }
            }

            // Chart Metric Selector (only when HPP enabled)
            if (uiState.hppEnabled) {
                item(key = "chart_metric") {
                    AppSegmented(
                        options = ChartMetric.entries,
                        selected = uiState.chartMetric,
                        labelProvider = { it.label },
                        onSelect = viewModel::setChartMetric,
                        modifier = Modifier.testTag("laporan_chart_metric_segmented")
                    )
                }
            }

            // Period Trend Chart (deferred until tab settles once to avoid swipe jank)
            if (uiState.showPeriodChart) {
                item(key = "period_chart", contentType = "chart") {
                    if (chartsReady) {
                        FlatBarChartCard(
                            title = "Tren Penjualan",
                            subtitle = uiState.periodChartSubtitle,
                            bars = uiState.periodChartBars,
                            valueFormatter = { formatCompactChartValue(it, uiState.chartMetric) }
                        )
                    } else {
                        Spacer(Modifier.fillMaxWidth().height(180.dp))
                    }
                }
            }

            // Jam Ramai Chart
            item(key = "jam_ramai_chart", contentType = "chart") {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    if (peakHour != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            AppBadge(
                                text = "Jam puncak $peakHour",
                                containerColor = colors.primaryContainer,
                                contentColor = colors.onPrimaryContainer
                            )
                        }
                    }
                    if (chartsReady) {
                        FlatBarChartCard(
                            title = "Jam Ramai",
                            subtitle = uiState.jamRamaiSubtitle,
                            bars = uiState.jamRamaiBars,
                            barColor = colors.success,
                            valueFormatter = { formatCompactChartValue(it, uiState.chartMetric) }
                        )
                    } else {
                        Spacer(Modifier.fillMaxWidth().height(180.dp))
                    }
                }
            }

            // Per-Menu Breakdown
            item(key = "per_menu_header") {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    Text(
                        text = "Per Menu",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    val sortOptions = if (uiState.hppEnabled) {
                        MenuSortBy.entries
                    } else {
                        listOf(MenuSortBy.CUPS, MenuSortBy.OMZET)
                    }
                    AppSegmented(
                        options = sortOptions,
                        selected = if (!uiState.hppEnabled && uiState.sortBy == MenuSortBy.LABA) MenuSortBy.CUPS else uiState.sortBy,
                        labelProvider = { it.label },
                        onSelect = viewModel::setSortBy,
                        modifier = Modifier.testTag("laporan_menu_sort_segmented")
                    )
                }
            }

            if (uiState.menuRows.isEmpty()) {
                item(key = "per_menu_empty") {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = spacing.xl),
                            contentAlignment = Alignment.Center
                        ) {
                            AppEmptyState(
                                icon = Icons.Outlined.Assessment,
                                message = "Belum ada penjualan menu di periode ini."
                            )
                        }
                    }
                }
            } else {
                items(uiState.menuRows, key = { "menu_${it.menuItemId}" }) { row ->
                    val isExpanded = row.menuItemId in expandedMenuIds
                    MenuReportCard(
                        row = row,
                        hppEnabled = uiState.hppEnabled,
                        expanded = isExpanded,
                        onToggle = {
                            expandedMenuIds = if (isExpanded) {
                                expandedMenuIds - row.menuItemId
                            } else {
                                expandedMenuIds + row.menuItemId
                            }
                        }
                    )
                }
            }

            // Promo Terpakai
            if (uiState.promoRows.isNotEmpty()) {
                item(key = "promo_summary") {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(spacing.lg),
                            verticalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            Text(
                                text = "Promo Terpakai",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface
                            )
                            uiState.promoRows.forEach { p ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = p.promoName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = colors.onSurface
                                        )
                                        Text(
                                            text = "${p.applications}x pakai • ${p.freeUnits} gratis",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant
                                        )
                                    }
                                    AppMoneyText(
                                        amount = p.discountAmount,
                                        prefix = "-",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colors.success
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Pemakaian Bahan (ExpandableSection accordion — deferred until page settles)
            if (chartsReady && uiState.stockEnabled && uiState.ingredientUsageRows.isNotEmpty()) {
                item(key = "ingredient_usage", contentType = "ingredient_usage") {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        ExpandableSection(
                            title = "Pemakaian Bahan",
                            subtitle = "${uiState.ingredientUsageRows.size} bahan tercatat",
                            expanded = usageExpanded,
                            onToggle = { usageExpanded = !usageExpanded },
                            isLargeContent = uiState.ingredientUsageRows.size > 5,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = spacing.md, vertical = spacing.xs),
                                verticalArrangement = Arrangement.spacedBy(spacing.sm)
                            ) {
                                uiState.ingredientUsageRows.forEach { u ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = u.ingredientName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        val parts = buildList {
                                            if (u.netUsedMilli != 0L) {
                                                add("pakai ${formatMilliUnits(u.netUsedMilli)} ${u.unitLabel}")
                                            }
                                            if (u.boughtQtyMilli > 0L) {
                                                add("beli +${formatMilliUnits(u.boughtQtyMilli)} ${u.unitLabel}")
                                            }
                                        }
                                        Text(
                                            text = parts.joinToString(" • ").ifBlank { "-" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(Modifier.height(spacing.sm))
                            }
                        }
                    }
                }
            }

            // Quick link to Pengeluaran screen
            item(key = "expense_shortcut") {
                AppCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("laporan_open_pengeluaran_button"),
                    onClick = onOpenPengeluaran
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .padding(horizontal = spacing.lg, vertical = spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            Icon(
                                Icons.Outlined.Receipt,
                                contentDescription = null,
                                tint = colors.warning
                            )
                            Column {
                                Text(
                                    text = "Catat & kelola pengeluaran",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface
                                )
                                Text(
                                    text = "${uiState.expenses.size} catatan • ${formatRupiah(uiState.totalExpense)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant
                        )
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun KpiBentoCard(
    label: String,
    amount: Long,
    accentColor: Color,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    flipped: Boolean = false,
    onToggleFlip: (() -> Unit)? = null,
    backDetail: String? = null
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    if (onToggleFlip != null && !backDetail.isNullOrBlank()) {
        FlipCard(
            flipped = flipped,
            onToggleFlip = onToggleFlip,
            flipLabel = if (flipped) "Ringkas" else "Balik",
            modifier = modifier,
            front = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = spacing.md, end = spacing.md, bottom = spacing.md),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    AppMoneyText(
                        amount = amount,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                        color = accentColor
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            back = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = spacing.md, end = spacing.md, bottom = spacing.md),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    Text(
                        text = backDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    if (onClick != null) {
                        TextButton(
                            onClick = onClick,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Buka detail", color = colors.primary)
                        }
                    }
                }
            }
        )
    } else {
        AppCard(
            modifier = modifier,
            isMoneyCard = true,
            onClick = onClick
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(spacing.md),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                AppMoneyText(
                    amount = amount,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                    color = accentColor
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MenuReportCard(
    row: MenuRowUi,
    hppEnabled: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val shapes = AppTheme.shapes
    val shareFraction = (row.percentageOfTotal / 100f).coerceIn(0f, 1f)

    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("laporan_menu_row_${row.menuItemId}"),
        onClick = onToggle
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.xs)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = row.itemName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (row.freeUnits > 0) {
                            AppBadge(
                                text = "Gratis ${row.freeUnits}",
                                containerColor = colors.successContainer,
                                contentColor = colors.success
                            )
                        }
                    }
                    Text(
                        text = "${row.cupsSold} cup • ${String.format(Locale.US, "%.1f%%", row.percentageOfTotal)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Column(horizontalAlignment = Alignment.End) {
                        AppMoneyText(
                            amount = row.omzet,
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onSurface
                        )
                        if (hppEnabled) {
                            val gp = row.grossProfit
                            if (gp != null) {
                                val mStr = row.marginPct?.let { String.format(Locale.US, "%.0f%%", it) } ?: "-"
                                Text(
                                    text = "Laba ${formatRupiah(gp)} ($mStr)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (gp >= 0L) colors.success else colors.danger
                                )
                            } else {
                                Text(
                                    text = "Belum ada HPP",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.warning
                                )
                            }
                        }
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (expanded) "Tutup detail" else "Lihat detail",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Share bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(shapes.pill)
                    .background(colors.surfaceAlt)
            ) {
                if (shareFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(shareFraction.coerceAtLeast(0.02f))
                            .fillMaxHeight()
                            .clip(shapes.pill)
                            .background(colors.primary)
                    )
                }
            }

            val motionLevel = AppTheme.motion.level
            AnimatedVisibility(
                visible = expanded,
                enter = when (motionLevel) {
                    ResolvedMotionLevel.MATI -> fadeIn(tween(0))
                    ResolvedMotionLevel.HEMAT -> fadeIn(tween(MotionTokens.HematFadeMs))
                    ResolvedMotionLevel.PENUH -> fadeIn(tween(MotionTokens.FadeThroughInMs)) + expandVertically()
                },
                exit = when (motionLevel) {
                    ResolvedMotionLevel.MATI -> fadeOut(tween(0))
                    ResolvedMotionLevel.HEMAT -> fadeOut(tween(MotionTokens.HematFadeMs))
                    ResolvedMotionLevel.PENUH -> fadeOut(tween(MotionTokens.FadeThroughOutMs)) + shrinkVertically()
                }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (row.variantBreakdown.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            row.variantBreakdown.forEach { vb ->
                                AppBadge(
                                    text = "${vb.optionName}: ${vb.cupsSold}",
                                    containerColor = colors.surfaceAlt,
                                    contentColor = colors.onSurface
                                )
                            }
                        }
                    }
                    if (row.discountAmount > 0L) {
                        Text(
                            text = "Diskon promo: -${formatRupiah(row.discountAmount)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.success
                        )
                    }
                    if (hppEnabled && row.missingHppCups > 0) {
                        Text(
                            text = "${row.missingHppCups} cup belum punya data HPP.",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.warning
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TutupKasirSheetContent(
    uiState: LaporanUiState,
    onConfirm: (Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    var countedCashText by remember { mutableStateOf("") }
    val countedCash = countedCashText.filter { it.isDigit() }.toLongOrNull()
    val diffCash = if (countedCash != null) countedCash - uiState.kasCashBalance else null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.md)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Tutup Kasir",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Outlined.Close, contentDescription = "Tutup", tint = colors.onSurface)
            }
        }

        AppCard(modifier = Modifier.fillMaxWidth(), containerColor = colors.surfaceAlt) {
            Column(
                modifier = Modifier.padding(spacing.md),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SummaryLine("Total Cup", "${uiState.totalCups} cup (${uiState.transactionCount} trx)")
                SummaryLine("Omzet Bersih", formatRupiah(uiState.totalOmzet))
                SummaryLine("Tunai / QRIS", "${formatRupiah(uiState.tunaiTotal)} / ${formatRupiah(uiState.qrisTotal)}")
                SummaryLine("Pengeluaran", formatRupiah(uiState.totalExpense))
                val profit = if (uiState.hppEnabled) uiState.netProfit else uiState.estimatedProfit
                SummaryLine(if (uiState.hppEnabled) "Laba Bersih" else "Estimasi Untung", formatRupiah(profit))
            }
        }

        if (uiState.kasEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Text(
                    text = "Hitung kas fisik (opsional)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Text(
                    text = "Saldo kas tunai tercatat: ${formatRupiah(uiState.kasCashBalance)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
                OutlinedTextField(
                    value = countedCashText,
                    onValueChange = { countedCashText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Uang fisik di laci (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = AppTheme.shapes.input,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.outline,
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        focusedTextColor = colors.onSurface,
                        unfocusedTextColor = colors.onSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tutup_kasir_cash_input")
                )
                if (diffCash != null && diffCash != 0L) {
                    val sign = if (diffCash > 0L) "+" else "-"
                    Text(
                        text = "Selisih kas: $sign${formatRupiah(kotlin.math.abs(diffCash))} (koreksi otomatis dicatat)",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (diffCash > 0L) colors.success else colors.danger
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            AppButton(
                text = "Batal",
                onClick = onDismiss,
                variant = AppButtonVariant.SECONDARY,
                modifier = Modifier.weight(1f)
            )
            AppButton(
                text = "Konfirmasi tutup",
                onClick = { onConfirm(if (uiState.kasEnabled) countedCash else null) },
                variant = AppButtonVariant.PRIMARY,
                modifier = Modifier
                    .weight(1f)
                    .testTag("confirm_tutup_kasir_button")
            )
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Text(
            text = value,
            style = AppTheme.moneyTextStyle.copy(fontSize = 14.sp),
            color = colors.onSurface,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun ExpenseQuickEditSheetContent(
    expense: ExpenseEntity,
    onSave: (ExpenseEntity) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    var note by remember { mutableStateOf(expense.note) }
    var amountText by remember { mutableStateOf(expense.amount.toString()) }
    var paidFrom by remember { mutableStateOf(expense.paidFrom) }
    val amountVal = amountText.filter { it.isDigit() }.toLongOrNull() ?: 0L

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.md)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Edit Pengeluaran",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Outlined.Close, contentDescription = "Tutup", tint = colors.onSurface)
            }
        }

        AppTextField(
            value = note,
            onValueChange = { note = it },
            label = "Catatan",
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = amountText,
            onValueChange = { amountText = it.filter { ch -> ch.isDigit() } },
            label = { Text("Nominal (Rp)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            shape = AppTheme.shapes.input,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.primary,
                unfocusedBorderColor = colors.outline,
                focusedContainerColor = colors.surface,
                unfocusedContainerColor = colors.surface,
                focusedTextColor = colors.onSurface,
                unfocusedTextColor = colors.onSurface
            ),
            modifier = Modifier.fillMaxWidth()
        )
        AppSegmented(
            options = listOf(KasAccount.CASH, KasAccount.QRIS),
            selected = paidFrom,
            labelProvider = { if (it == KasAccount.CASH) "Kas Tunai" else "Saldo QRIS" },
            onSelect = { paidFrom = it }
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            AppButton(
                text = "Hapus",
                onClick = onDelete,
                variant = AppButtonVariant.SECONDARY,
                modifier = Modifier.weight(1f)
            )
            AppButton(
                text = "Simpan",
                onClick = { onSave(expense.copy(note = note.trim(), amount = amountVal, paidFrom = paidFrom)) },
                enabled = amountVal > 0L && note.isNotBlank(),
                variant = AppButtonVariant.PRIMARY,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
