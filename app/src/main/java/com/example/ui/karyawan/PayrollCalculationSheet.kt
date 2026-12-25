package com.example.ui.karyawan

import com.example.ui.theme.AppTheme
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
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
import com.example.data.local.AppSettings
import com.example.data.local.PayrollCalculator
import com.example.data.local.PayrollPeriodPreset
import com.example.data.local.entity.KasAccount
import com.example.ui.components.InkFilterChip
import com.example.ui.components.PrimaryThumbButton
import com.example.ui.components.ReceiptCard
import com.example.ui.components.ReceiptDivider
import com.example.ui.components.SecondaryInkButton
import com.example.ui.components.LocalAppOverlayState
import com.example.ui.motion.AppSheet
import com.example.ui.motion.BouncyDialog
import com.example.ui.motion.SheetInitialDetent
import com.example.util.formatDayMonth
import com.example.util.formatRupiah

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GajiPeriodeScreen(
    uiState: KaryawanUiState,
    viewModel: KaryawanViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val preview = uiState.periodPreview
    var showDateRangeDialog by remember { mutableStateOf(false) }

    if (showDateRangeDialog) {
        val pickerState = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { showDateRangeDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val s = pickerState.selectedStartDateMillis?.let { PayrollCalculator.utcMillisToDayKey(it) }
                        val e = pickerState.selectedEndDateMillis?.let { PayrollCalculator.utcMillisToDayKey(it) } ?: s
                        if (s != null && e != null) {
                            viewModel.loadPeriodPreview(PayrollPeriodPreset.KUSTOM, s, e)
                        }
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(if (AppTheme.glass.enabled) androidx.compose.ui.graphics.Color.Transparent else AppTheme.colors.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Kembali", tint = AppTheme.colors.onSurface)
            }
            Text(
                text = "Gaji Periode",
                style = MaterialTheme.typography.headlineSmall,
                color = AppTheme.colors.onSurface,
                fontWeight = FontWeight.Bold
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "presets") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        items = PayrollPeriodPreset.entries,
                        key = { it.name },
                        contentType = { "preset_chip" }
                    ) { preset ->
                        InkFilterChip(
                            label = preset.label,
                            selected = preview.preset == preset,
                            onClick = {
                                if (preset == PayrollPeriodPreset.KUSTOM) showDateRangeDialog = true
                                else viewModel.loadPeriodPreview(preset)
                            }
                        )
                    }
                }
            }

            item(key = "base_profit") {
                ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val rangeLabel = if (preview.periodStart == preview.periodEnd) preview.periodStart
                        else "${preview.periodStart} s/d ${preview.periodEnd}"
                        Text("Periode: $rangeLabel", style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.onSurfaceVariant)
                        if (preview.isLoading) {
                            CircularProgressIndicator(color = AppTheme.colors.primary)
                        } else {
                            Text("Dasar laba bersama (sebelum gaji)", style = MaterialTheme.typography.labelLarge, color = AppTheme.colors.onSurfaceVariant)
                            Text(
                                text = formatRupiah(preview.totalBaseProfit),
                                style = AppTheme.moneyTextStyle.copy(fontSize = 24.sp),
                                color = if (preview.totalBaseProfit <= 0L) AppTheme.colors.danger else AppTheme.colors.onSurface
                            )
                            if (preview.totalBaseProfit <= 0L) {
                                Text("Laba periode tidak positif", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.danger, fontWeight = FontWeight.Bold)
                            }
                            if (preview.hasUnclosedOrToday) {
                                Text("Laba masih bisa berubah (ada hari belum ditutup).", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.warning)
                            }
                            if (uiState.settings.hppEnabled && preview.cupsWithoutHpp > 0) {
                                Text("${preview.cupsWithoutHpp} cup belum punya HPP, laba mungkin tidak akurat.", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.warning)
                            }
                        }
                    }
                }
            }

            if (uiState.activeEmployees.isEmpty()) {
                item(key = "empty") {
                    ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Belum ada karyawan aktif.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppTheme.colors.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(uiState.activeEmployees, key = { it.id }) { emp ->
                    val calc = PayrollCalculator.computePayout(
                        baseProfit = preview.totalBaseProfit,
                        percentBp = emp.defaultPercentBp,
                        rounding = uiState.settings.payrollRounding,
                        adjustments = emptyList()
                    )
                    ReceiptCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (preview.periodStart.isNotBlank()) {
                                viewModel.openCalculationForEmployee(
                                    employee = emp,
                                    fixedPreset = preview.preset,
                                    fixedStart = preview.periodStart,
                                    fixedEnd = preview.periodEnd
                                )
                            }
                        }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 60.dp)
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(emp.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "${PayrollCalculator.formatBpPercent(emp.defaultPercentBp)} · Ketuk untuk hitung & bayar",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppTheme.colors.onSurfaceVariant
                                )
                            }
                            Text(
                                text = formatRupiah(calc.computedAmount),
                                style = AppTheme.moneyTextStyle.copy(fontSize = 18.sp),
                                color = if (calc.computedAmount <= 0L) AppTheme.colors.onSurfaceVariant else AppTheme.colors.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PayrollCalculationSheet(
    draft: CalculationDraftState,
    settings: AppSettings,
    cashBalance: Long,
    qrisBalance: Long,
    kasActive: Boolean,
    onChangePeriod: (PayrollPeriodPreset, String?, String?) -> Unit,
    onToggleDate: (String) -> Unit,
    onSetAllDates: (Boolean) -> Unit,
    onAddAdjustment: (String, Long) -> Unit,
    onRemoveAdjustment: (Long) -> Unit,
    onSelectPaidFrom: (String) -> Unit,
    onChangeNote: (String) -> Unit,
    onConfirmPay: () -> Unit,
    onDismiss: () -> Unit
) {
    val overlayState = LocalAppOverlayState.current
    val computed = draft.compute(settings.payrollRounding)
    var showCustomDates by remember { mutableStateOf(false) }
    var showAddAdjDialog by remember { mutableStateOf(false) }
    var showConfirmWarnings by remember { mutableStateOf(false) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { overlayState.updateSheetLargeProgress(0f) }
    }

    val selectedBalance = if (draft.paidFrom == KasAccount.QRIS) qrisBalance else cashBalance
    val balanceInsufficient = kasActive && computed.finalAmount > 0L && selectedBalance < computed.finalAmount

    val warnings = remember(draft, settings.hppEnabled, balanceInsufficient, selectedBalance, computed.finalAmount) {
        buildList {
            if (draft.hasUnclosedDay) {
                add("Laba masih bisa berubah karena periode mencakup hari ini atau hari belum ditutup.")
            }
            if (settings.hppEnabled && draft.cupsWithoutHpp > 0) {
                add("${draft.cupsWithoutHpp} cup belum punya HPP, laba mungkin tidak akurat.")
            }
            if (draft.overlappingPaidDates.isNotEmpty()) {
                add("Periode ini sudah dibayar pada ${draft.overlappingPaidDates.size} tanggal yang dipilih.")
            }
            if (balanceInsufficient) {
                add("Saldo ${KasAccount.balanceLabel(draft.paidFrom)} (${formatRupiah(selectedBalance)}) lebih kecil dari gaji (${formatRupiah(computed.finalAmount)}). Saldo akan menjadi minus.")
            }
        }
    }

    if (showCustomDates) {
        val pickerState = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { showCustomDates = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val s = pickerState.selectedStartDateMillis?.let { PayrollCalculator.utcMillisToDayKey(it) }
                        val e = pickerState.selectedEndDateMillis?.let { PayrollCalculator.utcMillisToDayKey(it) } ?: s
                        if (s != null && e != null) {
                            onChangePeriod(PayrollPeriodPreset.KUSTOM, s, e)
                        }
                        showCustomDates = false
                    },
                    enabled = pickerState.selectedStartDateMillis != null
                ) { Text("Pilih", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDates = false }) { Text("Batal") }
            }
        ) {
            DateRangePicker(state = pickerState, modifier = Modifier.weight(1f))
        }
    }

    if (showAddAdjDialog) {
        AddAdjustmentDialog(
            onAdd = { label, signedAmt ->
                onAddAdjustment(label, signedAmt)
                showAddAdjDialog = false
            },
            onDismiss = { showAddAdjDialog = false }
        )
    }

    if (showConfirmWarnings) {
        BouncyDialog(
            visible = true,
            onDismissRequest = { showConfirmWarnings = false }
        ) {
            Text(
                text = "Konfirmasi Pembayaran",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = AppTheme.colors.onSurface
            )
            Spacer(modifier = Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                warnings.forEach { w ->
                    Text("• $w", style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.warning)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Lanjutkan bayar ${formatRupiah(computed.finalAmount)} ke ${draft.employee.name}?",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = AppTheme.colors.onSurface
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = { showConfirmWarnings = false }) { Text("Batal") }
                TextButton(
                    onClick = {
                        showConfirmWarnings = false
                        onConfirmPay()
                    },
                    modifier = Modifier.testTag("confirm_pay_with_warnings")
                ) {
                    Text("Ya, Bayar", color = AppTheme.colors.primary, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    AppSheet(
        visible = true,
        twoDetents = false,
        initialDetent = SheetInitialDetent.LARGE,
        allowMediumDetent = false,
        forceLargeOnly = true,
        onLargeDetentProgress = { overlayState.updateSheetLargeProgress(it) },
        onDismiss = {
            overlayState.updateSheetLargeProgress(0f)
            onDismiss()
        }
    ) { _ ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            Text(
                text = "Hitung Gaji · ${draft.employee.name}",
                style = MaterialTheme.typography.headlineSmall,
                color = AppTheme.colors.onSurface,
                fontWeight = FontWeight.Bold
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(
                    items = PayrollPeriodPreset.entries,
                    key = { it.name },
                    contentType = { "preset_chip" }
                ) { preset ->
                    InkFilterChip(
                        label = preset.label,
                        selected = draft.preset == preset,
                        onClick = {
                            if (preset == PayrollPeriodPreset.KUSTOM) showCustomDates = true
                            else onChangePeriod(preset, null, null)
                        }
                    )
                }
            }

            Text(
                text = "Periode: " + if (draft.periodStart == draft.periodEnd) draft.periodStart else "${draft.periodStart} s/d ${draft.periodEnd}",
                style = MaterialTheme.typography.bodyMedium,
                color = AppTheme.colors.onSurfaceVariant
            )

            // Hari masuk kerja checklist
            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Hari masuk kerja (${draft.checkedDates.size}/${draft.allDatesInRange.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Row {
                            TextButton(onClick = { onSetAllDates(true) }) { Text("Semua") }
                            TextButton(onClick = { onSetAllDates(false) }) { Text("Kosong") }
                        }
                    }
                    if (draft.isLoading) {
                        CircularProgressIndicator(color = AppTheme.colors.primary)
                    } else {
                        draft.dailySnapshots.forEach { snap ->
                            val isChecked = snap.businessDate in draft.checkedDates
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable { onToggleDate(snap.businessDate) }
                                    .testTag("worked_day_${snap.businessDate}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = isChecked, onCheckedChange = { onToggleDate(snap.businessDate) })
                                    Text(
                                        text = formatDayMonth(snap.businessDate) + if (!snap.isClosed) " (belum tutup)" else "",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = AppTheme.colors.onSurface
                                    )
                                }
                                Text(
                                    text = formatRupiah(snap.baseProfit),
                                    style = AppTheme.moneyTextStyle.copy(fontSize = 13.sp),
                                    color = if (snap.baseProfit < 0L) AppTheme.colors.danger else AppTheme.colors.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // Summary calculation
            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Dasar laba", style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.onSurfaceVariant)
                        Text(formatRupiah(computed.baseProfit), style = AppTheme.moneyTextStyle.copy(fontSize = 14.sp), color = if (computed.baseProfit < 0L) AppTheme.colors.danger else AppTheme.colors.onSurface)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Persentase (${PayrollCalculator.formatBpPercent(computed.percentBp)})", style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.onSurfaceVariant)
                        Text(formatRupiah(computed.computedAmount), style = AppTheme.moneyTextStyle.copy(fontSize = 14.sp))
                    }
                    draft.adjustments.forEach { adj ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(adj.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Text(
                                text = (if (adj.amount > 0L) "+" else "") + formatRupiah(adj.amount),
                                style = AppTheme.moneyTextStyle.copy(fontSize = 14.sp),
                                color = if (adj.amount < 0L) AppTheme.colors.danger else AppTheme.colors.success
                            )
                            IconButton(onClick = { onRemoveAdjustment(adj.id) }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Hapus penyesuaian", tint = AppTheme.colors.danger)
                            }
                        }
                    }
                    SecondaryInkButton(
                        text = "+ Tambah Bonus / Potongan",
                        minHeight = 48.dp,
                        onClick = { showAddAdjDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "btn_add_adjustment"
                    )
                    ReceiptDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Total Gaji", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = formatRupiah(maxOf(0L, computed.finalAmount)),
                            style = AppTheme.moneyTextStyle.copy(fontSize = 20.sp),
                            color = if (computed.finalAmount <= 0L) AppTheme.colors.danger else AppTheme.colors.onSurface,
                            modifier = Modifier.testTag("computed_final_salary")
                        )
                    }
                    if (computed.isBaseNonPositive) {
                        Text("Laba periode tidak positif", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.danger, fontWeight = FontWeight.Bold)
                    }
                    if (!computed.canSave) {
                        Text("Gaji Rp0, tidak ada yang dibayar", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.danger, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Account picker when Kas is ON
            if (kasActive) {
                ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Bayar dari akun", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            InkFilterChip(
                                label = "Tunai (${formatRupiah(cashBalance)})",
                                selected = draft.paidFrom == KasAccount.CASH,
                                onClick = { onSelectPaidFrom(KasAccount.CASH) },
                                testTag = "pay_account_cash"
                            )
                            InkFilterChip(
                                label = "QRIS (${formatRupiah(qrisBalance)})",
                                selected = draft.paidFrom == KasAccount.QRIS,
                                onClick = { onSelectPaidFrom(KasAccount.QRIS) },
                                testTag = "pay_account_qris"
                            )
                        }
                    }
                }
            }

            if (warnings.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AppTheme.colors.warningContainer, AppTheme.shapes.card)
                        .border(1.5.dp, AppTheme.colors.warning, AppTheme.shapes.card)
                        .padding(10.dp)
                        .testTag("payroll_warnings_box")
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        warnings.forEach { w ->
                            Text("• $w", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.warning, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            OutlinedTextField(
                value = draft.note,
                onValueChange = onChangeNote,
                label = { Text("Catatan (opsional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AppTheme.colors.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                PrimaryThumbButton(
                    text = if (draft.isSaving) "Menyimpan..." else "Bayar ${formatRupiah(maxOf(0L, computed.finalAmount))}",
                    enabled = computed.canSave && !draft.isLoading && !draft.isSaving,
                    onClick = {
                        if (warnings.isNotEmpty()) showConfirmWarnings = true
                        else onConfirmPay()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "btn_confirm_pay_salary"
                )
            }
        }
    }
}

@Composable
private fun AddAdjustmentDialog(
    onAdd: (String, Long) -> Unit,
    onDismiss: () -> Unit
) {
    var isBonus by remember { mutableStateOf(true) }
    var label by remember { mutableStateOf("") }
    var amountStr by remember { mutableStateOf("") }
    val amount = amountStr.toLongOrNull() ?: 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text("Tambah Penyesuaian") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InkFilterChip(label = "Bonus (+)", selected = isBonus, onClick = { isBonus = true })
                    InkFilterChip(label = "Potongan (-)", selected = !isBonus, onClick = { isBonus = false })
                }
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Keterangan") },
                    placeholder = { Text(if (isBonus) "Contoh: Bonus ramai" else "Contoh: Kasbon") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Nominal (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val signed = if (isBonus) amount else -amount
                    onAdd(label.ifBlank { if (isBonus) "Bonus" else "Potongan" }, signed)
                },
                enabled = amount > 0L
            ) {
                Text("Tambah", color = AppTheme.colors.primary, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
