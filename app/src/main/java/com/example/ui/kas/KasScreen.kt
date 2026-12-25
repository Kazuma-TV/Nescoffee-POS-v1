package com.example.ui.kas

import com.example.ui.theme.AppTheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.EditSnapshotCodec
import com.example.data.local.KasPeriodAccountSummary
import com.example.data.local.entity.KasAccount
import com.example.data.local.entity.KasEntryEditEntity
import com.example.data.local.entity.KasEntryEntity
import com.example.data.local.entity.KasEntryType
import com.example.ui.components.InkFilterChip
import com.example.ui.components.PrimaryThumbButton
import com.example.ui.components.ReceiptCard
import com.example.ui.components.ReceiptDivider
import com.example.ui.components.SecondaryInkButton
import com.example.ui.motion.FlipCard
import com.example.util.formatDateTimeShort
import com.example.util.formatRupiah
import kotlin.math.abs

private enum class KasActionDialogMode {
    NONE,
    TAMBAH,
    AMBIL,
    TRANSFER,
    KOREKSI
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KasScreen(
    viewModel: KasViewModel,
    snackbarHostState: SnackbarHostState,
    onOpenOrderSource: (Long) -> Unit,
    onOpenExpenseSource: (Long) -> Unit,
    onOpenPayrollPayoutSource: (Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()

    var actionDialog by remember { mutableStateOf(KasActionDialogMode.NONE) }
    var showDateRangeDialog by remember { mutableStateOf(false) }

    LaunchedEffect(event) {
        val ev = event ?: return@LaunchedEffect
        viewModel.consumeEvent()
        when (ev) {
            is KasEvent.Message -> snackbarHostState.showSnackbar(ev.text, duration = SnackbarDuration.Short)
            is KasEvent.OpenOrderSource -> onOpenOrderSource(ev.orderId)
            is KasEvent.OpenExpenseSource -> onOpenExpenseSource(ev.expenseId)
            is KasEvent.OpenPayrollPayoutSource -> onOpenPayrollPayoutSource(ev.payoutId)
        }
    }

    if (showDateRangeDialog) {
        val pickerState = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { showDateRangeDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val s = pickerState.selectedStartDateMillis
                        val e = pickerState.selectedEndDateMillis ?: s
                        if (s != null && e != null) viewModel.setCustomRange(s, e)
                        showDateRangeDialog = false
                    },
                    enabled = pickerState.selectedStartDateMillis != null
                ) { Text("Pilih", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showDateRangeDialog = false }) { Text("Batal") }
            }
        ) {
            DateRangePicker(state = pickerState, modifier = Modifier.weight(1f))
        }
    }

    when (actionDialog) {
        KasActionDialogMode.TAMBAH, KasActionDialogMode.AMBIL -> {
            val isDeposit = actionDialog == KasActionDialogMode.TAMBAH
            ManualKasAmountDialog(
                title = if (isDeposit) "Tambah Saldo" else "Ambil Saldo",
                confirmLabel = if (isDeposit) "Tambah" else "Ambil",
                isDanger = !isDeposit,
                onConfirm = { acc, amt, note ->
                    viewModel.addManualEntry(acc, amt, isDeposit, note)
                    actionDialog = KasActionDialogMode.NONE
                },
                onDismiss = { actionDialog = KasActionDialogMode.NONE }
            )
        }
        KasActionDialogMode.TRANSFER -> {
            TransferKasDialog(
                onConfirm = { from, to, amt, fee, note ->
                    viewModel.transfer(from, to, amt, fee, note)
                    actionDialog = KasActionDialogMode.NONE
                },
                onDismiss = { actionDialog = KasActionDialogMode.NONE }
            )
        }
        KasActionDialogMode.KOREKSI -> {
            CorrectKasBalanceDialog(
                cashBalance = uiState.cashBalance,
                qrisBalance = uiState.qrisBalance,
                onConfirm = { acc, actual, note ->
                    viewModel.correctBalance(acc, actual, note)
                    actionDialog = KasActionDialogMode.NONE
                },
                onDismiss = { actionDialog = KasActionDialogMode.NONE }
            )
        }
        KasActionDialogMode.NONE -> Unit
    }

    uiState.selectedEntry?.let { entry ->
        EditManualKasEntryDialog(
            entry = entry,
            editHistory = uiState.selectedEntryEdits,
            onSave = { acc, amtAbs, note ->
                viewModel.editManualEntry(entry.id, acc, amtAbs, note)
            },
            onDelete = {
                viewModel.deleteManualEntry(entry.id)
            },
            onDismiss = viewModel::closeEntryDialog
        )
    }

    val typeFilters = buildList {
        add(null to "Semua")
        add(KasEntryType.PENJUALAN to "Penjualan")
        add(KasEntryType.PENGELUARAN to "Pengeluaran")
        add(KasEntryType.BELANJA_BAHAN to "Belanja")
        if (uiState.settings.payrollEnabled) {
            add(KasEntryType.GAJI to "Gaji")
        }
        add(KasEntryType.TAMBAH to "Tambah")
        add(KasEntryType.AMBIL to "Ambil")
        add("TRANSFER" to "Transfer")
        add(KasEntryType.KOREKSI to "Koreksi")
    }

    Column(
        modifier = modifier
            .fillMaxSize()
    ) {
        Text(
            text = "Kas & Saldo",
            style = MaterialTheme.typography.headlineMedium,
            color = AppTheme.colors.onSurface,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Large balance cards (flippable for account detail breakdown)
            item(key = "balance_cards") {
                var cashFlipped by remember { mutableStateOf(false) }
                var qrisFlipped by remember { mutableStateOf(false) }
                val totalPositive = (uiState.cashBalance.coerceAtLeast(0L) + uiState.qrisBalance.coerceAtLeast(0L)).coerceAtLeast(1L)
                val cashPct = ((uiState.cashBalance.coerceAtLeast(0L) * 100L) / totalPositive).toInt()
                val qrisPct = ((uiState.qrisBalance.coerceAtLeast(0L) * 100L) / totalPositive).toInt()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BalanceCard(
                            label = "Kas tunai",
                            amount = uiState.cashBalance,
                            flipped = cashFlipped,
                            onToggleFlip = { cashFlipped = !cashFlipped },
                            backSubtitle = "Porsi saldo: $cashPct% dari total kas positif. Dihitung otomatis dari penjualan tunai & mutasi manual.",
                            modifier = Modifier
                                .weight(1f)
                                .testTag("kas_cash_balance_card")
                        )
                        BalanceCard(
                            label = "Saldo QRIS",
                            amount = uiState.qrisBalance,
                            flipped = qrisFlipped,
                            onToggleFlip = { qrisFlipped = !qrisFlipped },
                            backSubtitle = "Porsi saldo: $qrisPct% dari total kas positif. Dihitung otomatis dari transaksi QRIS & transfer.",
                            modifier = Modifier
                                .weight(1f)
                                .testTag("kas_qris_balance_card")
                        )
                    }
                    ReceiptCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = AppTheme.colors.surfaceAlt
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Total Saldo", style = MaterialTheme.typography.titleSmall, color = AppTheme.colors.onSurface, fontWeight = FontWeight.Bold)
                            Text(
                                text = formatRupiah(uiState.totalBalance),
                                style = AppTheme.moneyTextStyle.copy(fontSize = 20.sp),
                                color = if (uiState.totalBalance < 0L) AppTheme.colors.danger else AppTheme.colors.onSurface,
                                modifier = Modifier.testTag("kas_total_balance")
                            )
                        }
                    }
                }
            }

            // 4 Action buttons
            item(key = "action_buttons") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PrimaryThumbButton(
                            text = "Tambah saldo",
                            minHeight = 48.dp,
                            onClick = { actionDialog = KasActionDialogMode.TAMBAH },
                            modifier = Modifier.weight(1f),
                            testTag = "kas_btn_tambah"
                        )
                        SecondaryInkButton(
                            text = "Ambil saldo",
                            minHeight = 48.dp,
                            onClick = { actionDialog = KasActionDialogMode.AMBIL },
                            modifier = Modifier.weight(1f),
                            testTag = "kas_btn_ambil"
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SecondaryInkButton(
                            text = "Transfer",
                            minHeight = 48.dp,
                            onClick = { actionDialog = KasActionDialogMode.TRANSFER },
                            modifier = Modifier.weight(1f),
                            testTag = "kas_btn_transfer"
                        )
                        SecondaryInkButton(
                            text = "Koreksi saldo",
                            minHeight = 48.dp,
                            onClick = { actionDialog = KasActionDialogMode.KOREKSI },
                            modifier = Modifier.weight(1f),
                            testTag = "kas_btn_koreksi"
                        )
                    }
                }
            }

            // Period chips
            item(key = "period_chips") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(
                            items = KasPeriod.entries,
                            key = { it.name },
                            contentType = { "period_chip" }
                        ) { period ->
                            InkFilterChip(
                                label = period.label,
                                selected = uiState.period == period,
                                onClick = {
                                    if (period == KasPeriod.KUSTOM) showDateRangeDialog = true
                                    else viewModel.selectPeriod(period)
                                },
                                testTag = "kas_period_${period.name.lowercase()}"
                            )
                        }
                    }
                    Text(
                        text = uiState.periodTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppTheme.colors.onSurfaceVariant
                    )
                }
            }

            // Per-account period summary
            item(key = "period_summary") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    KasPeriodSummaryCard(
                        title = "Ringkasan Kas tunai",
                        summary = uiState.cashSummary,
                        showPayrollLine = uiState.settings.payrollEnabled || uiState.cashSummary.payrollOut != 0L
                    )
                    KasPeriodSummaryCard(
                        title = "Ringkasan Saldo QRIS",
                        summary = uiState.qrisSummary,
                        showPayrollLine = uiState.settings.payrollEnabled || uiState.qrisSummary.payrollOut != 0L
                    )
                }
            }

            // Ledger filters
            item(key = "ledger_filters") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Buku Kas (${uiState.filteredEntries.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = AppTheme.colors.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        InkFilterChip(
                            label = "Semua Akun",
                            selected = uiState.accountFilter == null,
                            onClick = { viewModel.setAccountFilter(null) }
                        )
                        InkFilterChip(
                            label = "Tunai",
                            selected = uiState.accountFilter == KasAccount.CASH,
                            onClick = { viewModel.setAccountFilter(KasAccount.CASH) }
                        )
                        InkFilterChip(
                            label = "QRIS",
                            selected = uiState.accountFilter == KasAccount.QRIS,
                            onClick = { viewModel.setAccountFilter(KasAccount.QRIS) }
                        )
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(
                            items = typeFilters,
                            key = { it.first ?: "all" },
                            contentType = { "type_chip" }
                        ) { (key, label) ->
                            InkFilterChip(
                                label = label,
                                selected = uiState.typeFilter == key,
                                onClick = { viewModel.setTypeFilter(key) }
                            )
                        }
                    }
                }
            }

            if (uiState.filteredEntries.isEmpty()) {
                item(key = "ledger_empty") {
                    ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Belum ada mutasi kas pada periode & filter ini.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppTheme.colors.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(uiState.filteredEntries, key = { it.id }) { entry ->
                    KasLedgerRow(
                        entry = entry,
                        onClick = { viewModel.openEntry(entry) }
                    )
                }
            }
        }
    }
}

@Composable
private fun BalanceCard(
    label: String,
    amount: Long,
    flipped: Boolean,
    onToggleFlip: () -> Unit,
    backSubtitle: String,
    modifier: Modifier = Modifier
) {
    FlipCard(
        flipped = flipped,
        onToggleFlip = onToggleFlip,
        flipLabel = if (flipped) "Ringkas" else "Balik",
        modifier = modifier,
        front = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = AppTheme.colors.onSurfaceVariant,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = formatRupiah(amount),
                    style = AppTheme.moneyTextStyle.copy(fontSize = 22.sp),
                    color = if (amount < 0L) AppTheme.colors.danger else AppTheme.colors.onSurface,
                    maxLines = 1
                )
            }
        },
        back = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Rincian $label",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = AppTheme.colors.onSurface
                )
                Text(
                    text = backSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant
                )
            }
        }
    )
}

@Composable
private fun KasPeriodSummaryCard(
    title: String,
    summary: KasPeriodAccountSummary,
    showPayrollLine: Boolean = false
) {
    ReceiptCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = AppTheme.colors.onSurface, fontWeight = FontWeight.Bold)
            ReceiptDivider(modifier = Modifier.padding(vertical = 2.dp))
            KasSummaryLine("Saldo awal periode", summary.openingBalance)
            KasSummaryLine("Masuk penjualan (net)", summary.salesIn)
            KasSummaryLine("Keluar (pengeluaran + belanja)", summary.outflowExpenseAndStock)
            if (showPayrollLine) {
                KasSummaryLine("Gaji", summary.payrollOut)
            }
            KasSummaryLine("Tambah / ambil manual", summary.manualNet)
            KasSummaryLine("Transfer bersih", summary.transferNet)
            ReceiptDivider(modifier = Modifier.padding(vertical = 2.dp))
            KasSummaryLine("Saldo akhir", summary.closingBalance, bold = true)
        }
    }
}

@Composable
private fun KasSummaryLine(label: String, amount: Long, bold: Boolean = false) {
    val color = when {
        amount < 0L -> AppTheme.colors.danger
        bold -> AppTheme.colors.onSurface
        else -> AppTheme.colors.onSurface
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (bold) AppTheme.colors.onSurface else AppTheme.colors.onSurfaceVariant,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal
        )
        Text(
            text = formatRupiah(amount),
            style = AppTheme.moneyTextStyle.copy(
                fontSize = if (bold) 15.sp else 13.sp,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium
            ),
            color = color
        )
    }
}

@Composable
private fun KasLedgerRow(
    entry: KasEntryEntity,
    onClick: () -> Unit
) {
    val isSystem = KasEntryType.isSystem(entry.type)
    val amtColor = if (entry.amount < 0L) AppTheme.colors.danger else AppTheme.colors.success
    val prefix = if (entry.amount > 0L) "+" else ""

    ReceiptCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("kas_entry_row_${entry.id}"),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = KasEntryType.displayLabel(entry.type),
                        style = MaterialTheme.typography.titleSmall,
                        color = AppTheme.colors.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        modifier = Modifier
                            .background(AppTheme.colors.surfaceAlt, AppTheme.shapes.card)
                            .border(1.dp, AppTheme.colors.onSurface, AppTheme.shapes.card)
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = KasAccount.displayLabel(entry.account),
                            style = MaterialTheme.typography.labelSmall,
                            color = AppTheme.colors.onSurface,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (entry.editedAtMillis != null) {
                        Text(
                            text = "Diedit",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppTheme.colors.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (entry.note.isNotBlank()) {
                    Text(
                        text = entry.note,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppTheme.colors.onSurface
                    )
                }
                Text(
                    text = formatDateTimeShort(entry.createdAtMillis) +
                        if (isSystem) " · Ketuk untuk sumber" else " · Ketuk untuk edit",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant
                )
            }
            Text(
                text = "$prefix${formatRupiah(entry.amount)}",
                style = AppTheme.moneyTextStyle.copy(fontSize = 15.sp),
                color = amtColor
            )
        }
    }
}

@Composable
private fun ManualKasAmountDialog(
    title: String,
    confirmLabel: String,
    isDanger: Boolean,
    onConfirm: (account: String, amountAbs: Long, note: String) -> Unit,
    onDismiss: () -> Unit
) {
    var account by remember { mutableStateOf(KasAccount.CASH) }
    var amountStr by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val amount = amountStr.toLongOrNull() ?: 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Akun", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InkFilterChip(
                        label = "Kas tunai",
                        selected = account == KasAccount.CASH,
                        onClick = { account = KasAccount.CASH }
                    )
                    InkFilterChip(
                        label = "Saldo QRIS",
                        selected = account == KasAccount.QRIS,
                        onClick = { account = KasAccount.QRIS }
                    )
                }
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Nominal (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Catatan") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(account, amount, note) },
                enabled = amount > 0L
            ) {
                Text(confirmLabel, color = if (isDanger) AppTheme.colors.danger else AppTheme.colors.primary, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun TransferKasDialog(
    onConfirm: (from: String, to: String, amount: Long, adminFee: Long, note: String) -> Unit,
    onDismiss: () -> Unit
) {
    var depositCashToQris by remember { mutableStateOf(true) }
    var amountStr by remember { mutableStateOf("") }
    var feeStr by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val amount = amountStr.toLongOrNull() ?: 0L
    val fee = feeStr.toLongOrNull() ?: 0L
    val fromAcc = if (depositCashToQris) KasAccount.CASH else KasAccount.QRIS
    val toAcc = if (depositCashToQris) KasAccount.QRIS else KasAccount.CASH

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text("Transfer Saldo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    InkFilterChip(
                        label = "Setor tunai ke QRIS",
                        selected = depositCashToQris,
                        onClick = { depositCashToQris = true },
                        modifier = Modifier.weight(1f)
                    )
                    InkFilterChip(
                        label = "Tarik QRIS ke tunai",
                        selected = !depositCashToQris,
                        onClick = { depositCashToQris = false },
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Nominal transfer (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = feeStr,
                    onValueChange = { feeStr = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Biaya admin (Rp, opsional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (amount > 0L) {
                    Text(
                        text = "${KasAccount.balanceLabel(fromAcc)} -${formatRupiah(amount + fee)} · ${KasAccount.balanceLabel(toAcc)} +${formatRupiah(amount)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.onSurfaceVariant
                    )
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Catatan (opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(fromAcc, toAcc, amount, fee, note) },
                enabled = amount > 0L
            ) { Text("Transfer", fontWeight = FontWeight.Bold, color = AppTheme.colors.primary) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun CorrectKasBalanceDialog(
    cashBalance: Long,
    qrisBalance: Long,
    onConfirm: (account: String, actualAmount: Long, note: String) -> Unit,
    onDismiss: () -> Unit
) {
    var account by remember { mutableStateOf(KasAccount.CASH) }
    val current = if (account == KasAccount.CASH) cashBalance else qrisBalance
    var actualStr by remember(account, current) { mutableStateOf(current.toString()) }
    var note by remember { mutableStateOf("") }
    val actual = actualStr.toLongOrNull()
    val diff = actual?.let { it - current }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text("Koreksi Saldo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InkFilterChip(
                        label = "Kas tunai",
                        selected = account == KasAccount.CASH,
                        onClick = { account = KasAccount.CASH }
                    )
                    InkFilterChip(
                        label = "Saldo QRIS",
                        selected = account == KasAccount.QRIS,
                        onClick = { account = KasAccount.QRIS }
                    )
                }
                Text(
                    text = "Catatan saat ini: ${formatRupiah(current)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTheme.colors.onSurfaceVariant
                )
                OutlinedTextField(
                    value = actualStr,
                    onValueChange = { actualStr = it.filter { ch -> ch.isDigit() || ch == '-' } },
                    label = { Text("Saldo sebenarnya (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (diff != null) {
                    val sign = if (diff > 0L) "+" else ""
                    Text(
                        text = "Selisih dicatat: $sign${formatRupiah(diff)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (diff < 0L) AppTheme.colors.danger else AppTheme.colors.success,
                        fontWeight = FontWeight.Bold
                    )
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Alasan koreksi (opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (actual != null) onConfirm(account, actual, note) },
                enabled = actual != null && diff != 0L
            ) { Text("Simpan", fontWeight = FontWeight.Bold, color = AppTheme.colors.primary) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun EditManualKasEntryDialog(
    entry: KasEntryEntity,
    editHistory: List<KasEntryEditEntity>,
    onSave: (account: String, amountAbs: Long, note: String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    var account by remember(entry.id) { mutableStateOf(entry.account) }
    var amountStr by remember(entry.id) {
        mutableStateOf(
            if (entry.type == KasEntryType.SALDO_AWAL || entry.type == KasEntryType.KOREKSI) {
                entry.amount.toString()
            } else {
                abs(entry.amount).toString()
            }
        )
    }
    var note by remember(entry.id) { mutableStateOf(entry.note) }
    var confirmDelete by remember { mutableStateOf(false) }

    val allowSigned = entry.type == KasEntryType.SALDO_AWAL || entry.type == KasEntryType.KOREKSI
    val parsedAmount = amountStr.toLongOrNull()

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = AppTheme.colors.background,
            title = { Text("Hapus catatan kas?") },
            text = {
                Text(
                    if (KasEntryType.isTransfer(entry.type)) {
                        "Kedua sisi transfer (masuk & keluar) beserta biaya adminnya akan dihapus dari saldo."
                    } else {
                        "Catatan ${KasEntryType.displayLabel(entry.type)} senilai ${formatRupiah(entry.amount)} akan dihapus dari saldo."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text("Ya, Hapus", color = AppTheme.colors.danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Batal") } }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text("Edit • ${KasEntryType.displayLabel(entry.type)}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (KasEntryType.isTransfer(entry.type)) {
                    Text(
                        text = "Mengubah transfer akan memperbarui kedua sisi (masuk & keluar) sekaligus.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.primary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InkFilterChip(
                        label = "Kas tunai",
                        selected = account == KasAccount.CASH,
                        onClick = { account = KasAccount.CASH }
                    )
                    InkFilterChip(
                        label = "Saldo QRIS",
                        selected = account == KasAccount.QRIS,
                        onClick = { account = KasAccount.QRIS }
                    )
                }
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = { txt ->
                        amountStr = txt.filter { ch -> ch.isDigit() || (allowSigned && ch == '-') }
                    },
                    label = { Text("Nominal (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Catatan") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                SecondaryInkButton(
                    text = "Hapus Catatan",
                    minHeight = 48.dp,
                    contentColor = AppTheme.colors.danger,
                    onClick = { confirmDelete = true },
                    modifier = Modifier.fillMaxWidth()
                )
                if (editHistory.isNotEmpty()) {
                    ReceiptDivider()
                    Text("Riwayat perubahan", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    editHistory.forEach { h ->
                        val before = EditSnapshotCodec.decodeKasSnapshot(h.beforeJson)
                        val after = EditSnapshotCodec.decodeKasSnapshot(h.afterJson)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(AppTheme.colors.surface, AppTheme.shapes.card)
                                .border(1.dp, AppTheme.colors.onSurface.copy(alpha = 0.4f), AppTheme.shapes.card)
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(formatDateTimeShort(h.editedAtMillis), style = MaterialTheme.typography.labelSmall, color = AppTheme.colors.onSurfaceVariant)
                            if (before != null && after != null) {
                                Text(
                                    text = "${KasAccount.displayLabel(before.account)} ${formatRupiah(before.amount)} → ${
                                        if (after.deleted) "DIHAPUS" else "${KasAccount.displayLabel(after.account)} ${formatRupiah(after.amount)}"
                                    }",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppTheme.colors.onSurface,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (parsedAmount != null) onSave(account, parsedAmount, note) },
                enabled = parsedAmount != null && (allowSigned || parsedAmount > 0L)
            ) { Text("Simpan", fontWeight = FontWeight.Bold, color = AppTheme.colors.primary) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
