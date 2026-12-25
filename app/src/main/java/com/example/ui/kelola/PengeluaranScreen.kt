package com.example.ui.kelola

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MoneyOff
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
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
import com.example.ui.motion.SheetInitialDetent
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
import com.example.ui.laporan.LaporanEvent
import com.example.ui.laporan.LaporanViewModel
import com.example.ui.laporan.ReportPeriod
import com.example.ui.theme.AppTheme
import com.example.util.formatDateTimeShort
import com.example.util.formatRupiah

data class ExpenseSplitSummary(
    val total: Long,
    val cashTotal: Long,
    val qrisTotal: Long,
    val count: Int
) {
    val cashShare: Float
        get() = if (total > 0L) cashTotal.toFloat() / total.toFloat() else 0f
    val qrisShare: Float
        get() = if (total > 0L) qrisTotal.toFloat() / total.toFloat() else 0f
}

/**
 * Pure helper computing total/Tunai/QRIS breakdown for a list of expenses.
 */
fun computeExpenseSplit(expenses: List<ExpenseEntity>): ExpenseSplitSummary {
    var cash = 0L
    var qris = 0L
    expenses.forEach { e ->
        if (e.paidFrom == KasAccount.QRIS) {
            qris += e.amount.coerceAtLeast(0L)
        } else {
            cash += e.amount.coerceAtLeast(0L)
        }
    }
    return ExpenseSplitSummary(
        total = cash + qris,
        cashTotal = cash,
        qrisTotal = qris,
        count = expenses.size
    )
}

@Composable
fun PengeluaranScreen(
    viewModel: LaporanViewModel,
    @Suppress("UNUSED_PARAMETER") snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()
    val overlayState = LocalAppOverlayState.current
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val shapes = AppTheme.shapes

    val listState = rememberLazyListState()
    val collapseFraction by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / 120f).coerceIn(0f, 1f)
        }
    }

    val split = remember(uiState.expenses) { computeExpenseSplit(uiState.expenses) }
    val periods = remember {
        listOf(ReportPeriod.HARI_INI, ReportPeriod.TUJUH_HARI, ReportPeriod.BULAN_INI, ReportPeriod.TAHUN_INI)
    }

    LaunchedEffect(event) {
        val ev = event ?: return@LaunchedEffect
        if (ev is LaporanEvent.Message) {
            viewModel.consumeEvent()
            overlayState.showBanner(AppBannerData(message = ev.text))
        }
    }

    fun openAddSheet() {
        overlayState.showSheet(
            twoDetents = false,
            initialDetent = SheetInitialDetent.LARGE,
            allowMediumDetent = false,
            forceLargeOnly = true,
            autoExpandOnIme = true
        ) { dismiss ->
            ExpenseEditorSheetContent(
                title = "Tambah Pengeluaran",
                initialNote = "",
                initialAmount = "",
                initialPaidFrom = KasAccount.CASH,
                showDelete = false,
                kasEnabled = uiState.kasEnabled,
                onSave = { note, amount, paidFrom ->
                    viewModel.addExpense(amount, note, paidFrom)
                    dismiss()
                },
                onDelete = {},
                onDismiss = dismiss
            )
        }
    }

    fun openEditSheet(expense: ExpenseEntity) {
        overlayState.showSheet(
            twoDetents = false,
            initialDetent = SheetInitialDetent.LARGE,
            allowMediumDetent = false,
            forceLargeOnly = true,
            autoExpandOnIme = true
        ) { dismiss ->
            ExpenseEditorSheetContent(
                title = "Edit Pengeluaran",
                initialNote = expense.note,
                initialAmount = expense.amount.toString(),
                initialPaidFrom = expense.paidFrom,
                showDelete = true,
                kasEnabled = uiState.kasEnabled,
                onSave = { note, amount, paidFrom ->
                    viewModel.updateExpense(expense.copy(note = note, amount = amount, paidFrom = paidFrom))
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

    Box(
        modifier = modifier
            .fillMaxSize()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            AppTopBar(
                title = "Pengeluaran",
                collapseFraction = collapseFraction,
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("pengeluaran_back_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Kembali",
                            tint = colors.onSurface
                        )
                    }
                }
            )

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("pengeluaran_list"),
                contentPadding = PaddingValues(
                    start = spacing.screenPadding,
                    end = spacing.screenPadding,
                    top = spacing.xs,
                    bottom = 104.dp
                ),
                verticalArrangement = Arrangement.spacedBy(spacing.md)
            ) {
                item(key = "period_chips") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        items(
                            items = periods,
                            key = { it.name },
                            contentType = { "period_chip" }
                        ) { p ->
                            AppChip(
                                label = p.label,
                                selected = uiState.period == p,
                                onClick = { viewModel.selectPeriod(p) },
                                testTag = "pengeluaran_period_${p.name.lowercase()}"
                            )
                        }
                    }
                }

                item(key = "period_nav") {
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            IconButton(onClick = { viewModel.shiftPeriod(-1) }) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                                    contentDescription = "Periode sebelumnya",
                                    tint = colors.onSurface
                                )
                            }
                            TextButton(onClick = {}) {
                                Text(
                                    text = uiState.periodTitle.ifBlank { "Hari ini" },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { viewModel.shiftPeriod(1) },
                                enabled = uiState.periodOffset < 0
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                    contentDescription = "Periode berikutnya",
                                    tint = if (uiState.periodOffset < 0) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.4f)
                                )
                            }
                        }
                    }
                }

                item(key = "hero_total") {
                    AppGlassBox(
                        shape = shapes.card,
                        isMoneyCard = true,
                        modifier = Modifier.fillMaxWidth()
                    ) {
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
                                Text(
                                    text = "Total Pengeluaran",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold
                                )
                                AppBadge(
                                    text = "${split.count} catatan",
                                    containerColor = colors.warningContainer,
                                    contentColor = colors.warning
                                )
                            }
                            AppMoneyText(
                                amount = split.total,
                                style = MaterialTheme.typography.displaySmall.copy(fontSize = 30.sp),
                                color = colors.onSurface,
                                modifier = Modifier.testTag("pengeluaran_hero_total")
                            )
                            if (split.total > 0L) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(shapes.pill)
                                        .background(colors.surfaceAlt)
                                ) {
                                    if (split.cashShare > 0f) {
                                        Box(
                                            modifier = Modifier
                                                .weight(split.cashShare.coerceAtLeast(0.01f))
                                                .fillMaxHeight()
                                                .background(colors.primary)
                                        )
                                    }
                                    if (split.qrisShare > 0f) {
                                        Box(
                                            modifier = Modifier
                                                .weight(split.qrisShare.coerceAtLeast(0.01f))
                                                .fillMaxHeight()
                                                .background(colors.success)
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Tunai ${formatRupiah(split.cashTotal)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant
                                    )
                                    Text(
                                        text = "QRIS ${formatRupiah(split.qrisTotal)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                if (uiState.expenses.isEmpty()) {
                    item(key = "empty") {
                        AppCard(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = spacing.xl),
                                contentAlignment = Alignment.Center
                            ) {
                                AppEmptyState(
                                    icon = Icons.Outlined.MoneyOff,
                                    message = "Belum ada pengeluaran di periode ini.",
                                    actionLabel = "Catat pengeluaran",
                                    onAction = ::openAddSheet
                                )
                            }
                        }
                    }
                } else {
                    items(uiState.expenses, key = { it.id }) { expense ->
                        AppCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    fadeInSpec = null,
                                    placementSpec = AppTheme.motion.smoothSpring.let {
                                        spring(dampingRatio = it.dampingRatio, stiffness = it.stiffness)
                                    },
                                    fadeOutSpec = null
                                )
                                .testTag("pengeluaran_item_${expense.id}"),
                            onClick = { openEditSheet(expense) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(spacing.lg),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f).padding(end = spacing.sm),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = expense.note,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = formatDateTimeShort(expense.createdAtMillis),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.onSurfaceVariant
                                        )
                                        AppBadge(
                                            text = if (expense.paidFrom == KasAccount.QRIS) "QRIS" else "Tunai",
                                            containerColor = if (expense.paidFrom == KasAccount.QRIS) colors.successContainer else colors.surfaceAlt,
                                            contentColor = if (expense.paidFrom == KasAccount.QRIS) colors.success else colors.onSurface
                                        )
                                    }
                                }
                                AppMoneyText(
                                    amount = expense.amount,
                                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                                    color = colors.warning
                                )
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = ::openAddSheet,
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
            shape = shapes.button,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = spacing.screenPadding, bottom = spacing.lg)
                .testTag("pengeluaran_add_fab")
        ) {
            Icon(Icons.Outlined.Add, contentDescription = "Tambah pengeluaran")
        }
    }
}

@Composable
private fun ExpenseEditorSheetContent(
    title: String,
    initialNote: String,
    initialAmount: String,
    initialPaidFrom: String,
    showDelete: Boolean,
    kasEnabled: Boolean,
    onSave: (String, Long, String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    var note by remember { mutableStateOf(initialNote) }
    var amountText by remember { mutableStateOf(initialAmount) }
    var paidFrom by remember { mutableStateOf(initialPaidFrom) }
    val amount = amountText.filter { it.isDigit() }.toLongOrNull() ?: 0L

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
                text = title,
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
            label = "Catatan (misal: Es batu, Cup)",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pengeluaran_note_input")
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
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pengeluaran_amount_input")
        )

        if (kasEnabled) {
            AppSegmented(
                options = listOf(KasAccount.CASH, KasAccount.QRIS),
                selected = paidFrom,
                labelProvider = { if (it == KasAccount.CASH) "Kas Tunai" else "Saldo QRIS" },
                onSelect = { paidFrom = it }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            if (showDelete) {
                AppButton(
                    text = "Hapus",
                    onClick = onDelete,
                    variant = AppButtonVariant.SECONDARY,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pengeluaran_delete_button")
                )
            } else {
                AppButton(
                    text = "Batal",
                    onClick = onDismiss,
                    variant = AppButtonVariant.SECONDARY,
                    modifier = Modifier.weight(1f)
                )
            }
            AppButton(
                text = "Simpan",
                onClick = { onSave(note.trim(), amount, paidFrom) },
                enabled = note.isNotBlank() && amount > 0L,
                variant = AppButtonVariant.PRIMARY,
                modifier = Modifier
                    .weight(1f)
                    .testTag("pengeluaran_save_button")
            )
        }
        Spacer(Modifier.height(spacing.xs))
    }
}
