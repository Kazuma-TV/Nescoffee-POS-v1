package com.example.ui.karyawan

import com.example.ui.theme.AppTheme
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.example.data.local.PayrollCalculator
import com.example.data.local.entity.EmployeeEntity
import com.example.data.local.entity.KasAccount
import com.example.data.local.entity.PayrollPayoutWithAdjustments
import com.example.data.local.entity.PayrollPeriodType
import com.example.data.local.entity.PayrollStatus
import com.example.ui.components.AppTopBar
import com.example.ui.components.PrimaryThumbButton
import com.example.ui.components.ReceiptCard
import com.example.ui.components.ReceiptDivider
import com.example.ui.components.SecondaryInkButton
import com.example.ui.motion.appSharedBounds
import com.example.util.BusinessCalendar
import com.example.util.formatDateTimeShort
import com.example.util.formatDayMonth
import com.example.util.formatRupiah

@Composable
fun EmployeeDetailScreen(
    employee: EmployeeEntity,
    uiState: KaryawanUiState,
    onBack: () -> Unit,
    onEditEmployee: () -> Unit,
    onDeleteOrArchive: () -> Unit,
    onUnarchive: () -> Unit,
    onCalculatePayroll: () -> Unit,
    onOpenPayout: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val todayKey = remember(uiState.settings.cutoffHour) {
        BusinessCalendar.businessDayKey(System.currentTimeMillis(), uiState.settings.cutoffHour)
    }
    val (allTime, thisMonth, thisYear) = remember(employee.id, uiState.allPayouts, todayKey) {
        uiState.employeeTotals(employee.id, todayKey)
    }
    val history = remember(employee.id, uiState.allPayouts) {
        uiState.payoutsForEmployee(employee.id)
    }
    var showArchiveConfirm by remember { mutableStateOf(false) }

    if (showArchiveConfirm) {
        AlertDialog(
            onDismissRequest = { showArchiveConfirm = false },
            containerColor = AppTheme.colors.background,
            title = { Text(if (history.isEmpty()) "Hapus Karyawan?" else "Arsipkan Karyawan?") },
            text = {
                Text(
                    if (history.isEmpty()) {
                        "${employee.name} belum punya riwayat gaji dan akan dihapus."
                    } else {
                        "${employee.name} sudah punya ${history.size} riwayat gaji, jadi akan diarsipkan."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showArchiveConfirm = false
                        onDeleteOrArchive()
                    }
                ) {
                    Text(
                        if (history.isEmpty()) "Hapus" else "Arsipkan",
                        color = AppTheme.colors.danger,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showArchiveConfirm = false }) { Text("Batal") }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
    ) {
        AppTopBar(
            title = employee.name + if (employee.archived) " (Arsip)" else "",
            collapseFraction = 1f,
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Kembali", tint = AppTheme.colors.onSurface)
                }
            }
        )
        Text(
            text = "${PayrollCalculator.formatBpPercent(employee.defaultPercentBp)} · ${PayrollPeriodType.displayLabel(employee.defaultPeriodType)}",
            style = MaterialTheme.typography.bodySmall,
            color = AppTheme.colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = AppTheme.spacing.screenPadding, vertical = 4.dp)
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "totals") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReceiptCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .appSharedBounds("karyawan_row_${employee.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Total dibayar (sepanjang waktu)", style = MaterialTheme.typography.labelLarge, color = AppTheme.colors.onSurfaceVariant)
                            Text(
                                text = formatRupiah(allTime),
                                style = AppTheme.moneyTextStyle.copy(fontSize = 24.sp),
                                color = AppTheme.colors.onSurface,
                                modifier = Modifier.testTag("employee_total_all_time")
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ReceiptCard(modifier = Modifier.weight(1f)) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Bulan ini", style = MaterialTheme.typography.labelMedium, color = AppTheme.colors.onSurfaceVariant)
                                Text(formatRupiah(thisMonth), style = AppTheme.moneyTextStyle.copy(fontSize = 17.sp), color = AppTheme.colors.onSurface)
                            }
                        }
                        ReceiptCard(modifier = Modifier.weight(1f)) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Tahun ini", style = MaterialTheme.typography.labelMedium, color = AppTheme.colors.onSurfaceVariant)
                                Text(formatRupiah(thisYear), style = AppTheme.moneyTextStyle.copy(fontSize = 17.sp), color = AppTheme.colors.onSurface)
                            }
                        }
                    }
                }
            }

            item(key = "actions") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!employee.archived) {
                        PrimaryThumbButton(
                            text = "Hitung gaji",
                            minHeight = 52.dp,
                            onClick = onCalculatePayroll,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "btn_hitung_gaji"
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SecondaryInkButton(
                            text = "Edit data",
                            minHeight = 48.dp,
                            onClick = onEditEmployee,
                            modifier = Modifier.weight(1f)
                        )
                        if (employee.archived) {
                            SecondaryInkButton(
                                text = "Aktifkan lagi",
                                minHeight = 48.dp,
                                onClick = onUnarchive,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            SecondaryInkButton(
                                text = if (history.isEmpty()) "Hapus" else "Arsipkan",
                                minHeight = 48.dp,
                                contentColor = AppTheme.colors.danger,
                                onClick = { showArchiveConfirm = true },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (!employee.phone.isNullOrBlank() || !employee.startDate.isNullOrBlank() || !employee.note.isNullOrBlank()) {
                        ReceiptCard(modifier = Modifier.fillMaxWidth(), containerColor = AppTheme.colors.surfaceAlt) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                employee.phone?.let { Text("No. HP: $it", style = MaterialTheme.typography.bodyMedium) }
                                employee.startDate?.let { Text("Mulai kerja: $it", style = MaterialTheme.typography.bodyMedium) }
                                employee.note?.let { Text("Catatan: $it", style = MaterialTheme.typography.bodyMedium) }
                            }
                        }
                    }
                }
            }

            item(key = "history_header") {
                Text(
                    text = "Riwayat Pembayaran Gaji (${history.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = AppTheme.colors.onSurface,
                    fontWeight = FontWeight.Bold
                )
            }

            if (history.isEmpty()) {
                item(key = "history_empty") {
                    ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Belum ada pembayaran gaji untuk karyawan ini.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppTheme.colors.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(history, key = { it.payout.id }) { pwa ->
                    PayoutHistoryRow(
                        pwa = pwa,
                        onClick = { onOpenPayout(pwa.payout.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PayoutHistoryRow(
    pwa: PayrollPayoutWithAdjustments,
    onClick: () -> Unit
) {
    val p = pwa.payout
    val isVoid = p.status == PayrollStatus.VOID
    ReceiptCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("payout_history_row_${p.id}"),
        containerColor = if (isVoid) AppTheme.colors.dangerContainer else AppTheme.colors.surface,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (p.periodStart == p.periodEnd) p.periodStart else "${p.periodStart} s/d ${p.periodEnd}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = AppTheme.colors.onSurface
                )
                Box(
                    modifier = Modifier
                        .background(if (isVoid) AppTheme.colors.dangerContainer else AppTheme.colors.successContainer, AppTheme.shapes.card)
                        .border(1.dp, if (isVoid) AppTheme.colors.danger else AppTheme.colors.success, AppTheme.shapes.card)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = PayrollStatus.displayLabel(p.status),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isVoid) AppTheme.colors.danger else AppTheme.colors.success
                    )
                }
            }
            Text(
                text = "Dibayar: ${formatDateTimeShort(p.paidAtMillis)}" +
                    (p.paidFrom?.let { " · ${KasAccount.displayLabel(it)}" } ?: " · Tanpa kas"),
                style = MaterialTheme.typography.bodySmall,
                color = AppTheme.colors.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = "Laba ${formatRupiah(p.baseProfit)} × ${PayrollCalculator.formatBpPercent(p.percentBp)}" +
                        if (p.adjustmentTotal != 0L) " (${if (p.adjustmentTotal > 0) "+" else ""}${formatRupiah(p.adjustmentTotal)})" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                Text(
                    text = formatRupiah(p.finalAmount),
                    style = AppTheme.moneyTextStyle.copy(fontSize = 16.sp),
                    color = if (isVoid) AppTheme.colors.danger else AppTheme.colors.onSurface
                )
            }
        }
    }
}

@Composable
fun PayoutDetailDialog(
    detail: PayoutDetailState,
    onUpdateNote: (String) -> Unit,
    onVoid: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = detail.payoutWithAdjustments.payout
    val adjustments = detail.payoutWithAdjustments.adjustments
    val isVoid = p.status == PayrollStatus.VOID
    var noteInput by remember(p.id, p.note) { mutableStateOf(p.note.orEmpty()) }
    var showVoidConfirm by remember { mutableStateOf(false) }

    if (showVoidConfirm) {
        AlertDialog(
            onDismissRequest = { showVoidConfirm = false },
            containerColor = AppTheme.colors.background,
            title = { Text("Batalkan Pembayaran Gaji?") },
            text = {
                Text(
                    "Pembayaran ${formatRupiah(p.finalAmount)} untuk ${detail.employeeName} akan ditandai 'Dibatalkan'." +
                        if (p.paidFrom != null) " Saldo ${KasAccount.balanceLabel(p.paidFrom)} akan dikembalikan." else ""
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showVoidConfirm = false
                        onVoid()
                    },
                    modifier = Modifier.testTag("confirm_void_payout_button")
                ) {
                    Text("Ya, Batalkan", color = AppTheme.colors.danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showVoidConfirm = false }) { Text("Tidak") }
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = {
            Text("Detail Gaji · ${detail.employeeName}")
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (detail.profitDiff != 0L) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(AppTheme.colors.warningContainer, AppTheme.shapes.card)
                            .border(1.dp, AppTheme.colors.warning, AppTheme.shapes.card)
                            .padding(10.dp)
                            .testTag("payout_profit_changed_notice")
                    ) {
                        val sign = if (detail.profitDiff > 0L) "+" else ""
                        Text(
                            text = "Laba periode berubah sejak gaji dibayar (selisih $sign${formatRupiah(detail.profitDiff)})",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppTheme.colors.warning,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                DetailRow("Status", PayrollStatus.displayLabel(p.status), highlightColor = if (isVoid) AppTheme.colors.danger else AppTheme.colors.success)
                DetailRow("Periode", if (p.periodStart == p.periodEnd) p.periodStart else "${p.periodStart} s/d ${p.periodEnd}")
                DetailRow("Hari masuk kerja", "${detail.workedDates.size} hari (${detail.workedDates.take(5).joinToString(", ") { formatDayMonth(it) }}${if (detail.workedDates.size > 5) ", ..." else ""})")
                DetailRow("Tanggal bayar", formatDateTimeShort(p.paidAtMillis))
                DetailRow("Sumber saldo", p.paidFrom?.let { KasAccount.balanceLabel(it) } ?: "Tanpa kas")
                p.voidedAtMillis?.let {
                    DetailRow("Dibatalkan pada", formatDateTimeShort(it), highlightColor = AppTheme.colors.danger)
                }
                ReceiptDivider()
                DetailRow("Dasar laba (snapshot)", formatRupiah(p.baseProfit))
                DetailRow("Persentase", PayrollCalculator.formatBpPercent(p.percentBp))
                DetailRow("Hasil persen", formatRupiah(p.computedAmount))
                if (adjustments.isNotEmpty()) {
                    Text("Penyesuaian", style = MaterialTheme.typography.labelMedium, color = AppTheme.colors.onSurfaceVariant)
                    adjustments.forEach { adj ->
                        DetailRow(
                            label = adj.label,
                            value = (if (adj.amount > 0L) "+" else "") + formatRupiah(adj.amount),
                            highlightColor = if (adj.amount < 0L) AppTheme.colors.danger else AppTheme.colors.success
                        )
                    }
                }
                ReceiptDivider()
                DetailRow("Total dibayar", formatRupiah(p.finalAmount), bold = true)
                p.cupsWithoutHpp?.takeIf { it > 0 }?.let {
                    Text(
                        text = "Catatan saat bayar: $it cup belum punya HPP.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.onSurfaceVariant
                    )
                }

                if (!detail.readOnlyMode) {
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedTextField(
                        value = noteInput,
                        onValueChange = { noteInput = it },
                        label = { Text("Catatan") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    SecondaryInkButton(
                        text = "Simpan catatan",
                        minHeight = 48.dp,
                        onClick = { onUpdateNote(noteInput) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!isVoid) {
                        SecondaryInkButton(
                            text = "Batalkan pembayaran",
                            minHeight = 48.dp,
                            contentColor = AppTheme.colors.danger,
                            onClick = { showVoidConfirm = true },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "btn_void_payout"
                        )
                    }
                } else if (!p.note.isNullOrBlank()) {
                    DetailRow("Catatan", p.note)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Tutup", fontWeight = FontWeight.Bold) }
        }
    )
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    bold: Boolean = false,
    highlightColor: androidx.compose.ui.graphics.Color? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (bold) AppTheme.colors.onSurface else AppTheme.colors.onSurfaceVariant,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.weight(0.9f).padding(end = 8.dp)
        )
        Text(
            text = value,
            style = AppTheme.moneyTextStyle.copy(
                fontSize = if (bold) 16.sp else 13.sp,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium
            ),
            color = highlightColor ?: AppTheme.colors.onSurface
        )
    }
}
