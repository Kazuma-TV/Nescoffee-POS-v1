package com.example.ui.karyawan

import com.example.ui.theme.AppTheme
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.background
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.data.local.PayrollCalculator
import com.example.data.local.entity.EmployeeEntity
import com.example.data.local.entity.PayrollPeriodType
import com.example.data.local.entity.PayrollRounding
import com.example.ui.components.InkFilterChip
import com.example.ui.components.AppTopBar
import com.example.ui.motion.LocalAppAnimatedVisibilityScope
import com.example.ui.motion.LocalAppSharedTransitionScope
import com.example.ui.motion.SharedAxis
import com.example.ui.motion.TransitionSpecs
import com.example.ui.motion.appSharedBounds
import com.example.ui.components.PrimaryThumbButton
import com.example.ui.components.ReceiptCard
import com.example.ui.components.SecondaryInkButton
import com.example.util.formatRupiah

private enum class KaryawanSubRoute {
    LIST,
    DETAIL,
    GAJI_PERIODE
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalSharedTransitionApi::class)
@Composable
fun KaryawanRootScreen(
    viewModel: KaryawanViewModel,
    snackbarHostState: SnackbarHostState,
    onBackToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()

    var route by remember { mutableStateOf(KaryawanSubRoute.LIST) }
    var selectedEmployeeId by remember { mutableStateOf<Long?>(null) }
    var showEmployeeForm by remember { mutableStateOf(false) }
    var editingEmployee by remember { mutableStateOf<EmployeeEntity?>(null) }
    var showArchived by remember { mutableStateOf(false) }

    LaunchedEffect(event) {
        val ev = event ?: return@LaunchedEffect
        viewModel.consumeEvent()
        when (ev) {
            is KaryawanEvent.Message -> {
                snackbarHostState.showSnackbar(ev.text, duration = SnackbarDuration.Short)
            }
            is KaryawanEvent.PayoutSaved -> Unit
        }
    }

    if (showEmployeeForm) {
        EmployeeFormDialog(
            existing = editingEmployee,
            otherActivePercentBp = uiState.activeEmployees
                .filter { it.id != editingEmployee?.id }
                .sumOf { it.defaultPercentBp },
            onSave = { name, phone, percentBp, periodType, startDate, note ->
                viewModel.saveEmployee(editingEmployee, name, phone, percentBp, periodType, startDate, note)
                showEmployeeForm = false
                editingEmployee = null
            },
            onDismiss = {
                showEmployeeForm = false
                editingEmployee = null
            }
        )
    }

    val motionLevel = AppTheme.motion.level
    val renderKaryawanContent: @Composable () -> Unit = {
        AnimatedContent(
            targetState = route,
            transitionSpec = {
                val forward = targetState != KaryawanSubRoute.LIST
                TransitionSpecs.sharedAxisContentTransform(
                    axis = SharedAxis.X,
                    forward = forward,
                    level = motionLevel
                )
            },
            label = "karyawan_route_transition"
        ) { targetRoute ->
            CompositionLocalProvider(LocalAppAnimatedVisibilityScope provides this) {
                when (targetRoute) {
                    KaryawanSubRoute.DETAIL -> {
                            val emp = uiState.employees.firstOrNull { it.id == selectedEmployeeId }
                            if (emp == null) {
                                route = KaryawanSubRoute.LIST
                            } else {
                EmployeeDetailScreen(
                    employee = emp,
                    uiState = uiState,
                    onBack = { route = KaryawanSubRoute.LIST },
                    onEditEmployee = {
                        editingEmployee = emp
                        showEmployeeForm = true
                    },
                    onDeleteOrArchive = {
                        viewModel.deleteOrArchiveEmployee(emp)
                        route = KaryawanSubRoute.LIST
                    },
                    onUnarchive = {
                        viewModel.unarchiveEmployee(emp.id)
                    },
                    onCalculatePayroll = { viewModel.openCalculationForEmployee(emp) },
                    onOpenPayout = { payoutId -> viewModel.openPayoutDetail(payoutId, readOnly = false) },
                    modifier = modifier
                )
            }
        }
        KaryawanSubRoute.GAJI_PERIODE -> {
            GajiPeriodeScreen(
                uiState = uiState,
                viewModel = viewModel,
                onBack = { route = KaryawanSubRoute.LIST },
                modifier = modifier
            )
        }
        KaryawanSubRoute.LIST -> {
            BackHandler { onBackToSettings() }

            Column(
                modifier = modifier
                    .fillMaxSize()
            ) {
                AppTopBar(
                    title = "Karyawan & Gaji",
                    collapseFraction = 1f,
                    navigationIcon = {
                        IconButton(
                            onClick = onBackToSettings,
                            modifier = Modifier.testTag("karyawan_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Kembali",
                                tint = AppTheme.colors.onSurface
                            )
                        }
                    }
                )

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "actions") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PrimaryThumbButton(
                                text = "Tambah karyawan",
                                minHeight = 48.dp,
                                onClick = {
                                    editingEmployee = null
                                    showEmployeeForm = true
                                },
                                modifier = Modifier.weight(1f),
                                testTag = "btn_add_employee"
                            )
                            SecondaryInkButton(
                                text = "Gaji periode",
                                minHeight = 48.dp,
                                onClick = {
                                    viewModel.loadPeriodPreview(uiState.periodPreview.preset)
                                    route = KaryawanSubRoute.GAJI_PERIODE
                                },
                                modifier = Modifier.weight(0.85f),
                                testTag = "btn_gaji_periode"
                            )
                        }
                    }

                    if (uiState.totalActivePercentBp > 10_000L) {
                        item(key = "percent_warning") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(AppTheme.colors.warningContainer, AppTheme.shapes.card)
                                    .border(1.5.dp, AppTheme.colors.warning, AppTheme.shapes.card)
                                    .padding(12.dp)
                                    .testTag("payroll_over_100_warning")
                            ) {
                                Text(
                                    text = "Total persentase karyawan aktif melebihi 100% (${PayrollCalculator.formatBpPercent(uiState.totalActivePercentBp)}).",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AppTheme.colors.warning,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    item(key = "rounding_card") {
                        ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Pembulatan gaji", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    PayrollRounding.ALL.forEach { option ->
                                        InkFilterChip(
                                            label = PayrollRounding.displayLabel(option),
                                            selected = uiState.settings.payrollRounding == option,
                                            onClick = { viewModel.setPayrollRounding(option) },
                                            testTag = "rounding_chip_${option.lowercase()}"
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item(key = "active_header") {
                        Text(
                            text = "Karyawan Aktif (${uiState.activeEmployees.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = AppTheme.colors.onSurface,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (uiState.activeEmployees.isEmpty()) {
                        item(key = "active_empty") {
                            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Belum ada karyawan. Ketuk 'Tambah karyawan' untuk mulai.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AppTheme.colors.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        items(uiState.activeEmployees, key = { it.id }) { emp ->
                            val totalPaid = uiState.totalPaidByEmployee[emp.id] ?: 0L
                            EmployeeListCard(
                                employee = emp,
                                totalPaid = totalPaid,
                                onClick = {
                                    selectedEmployeeId = emp.id
                                    route = KaryawanSubRoute.DETAIL
                                }
                            )
                        }
                    }

                    if (uiState.archivedEmployees.isNotEmpty()) {
                        item(key = "archived_toggle") {
                            SecondaryInkButton(
                                text = if (showArchived) {
                                    "Sembunyikan Arsip (${uiState.archivedEmployees.size})"
                                } else {
                                    "Karyawan Diarsipkan (${uiState.archivedEmployees.size})"
                                },
                                minHeight = 48.dp,
                                onClick = { showArchived = !showArchived },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (showArchived) {
                            items(uiState.archivedEmployees, key = { "arch_${it.id}" }) { emp ->
                                val totalPaid = uiState.totalPaidByEmployee[emp.id] ?: 0L
                                EmployeeListCard(
                                    employee = emp,
                                    totalPaid = totalPaid,
                                    isArchived = true,
                                    onClick = {
                                        selectedEmployeeId = emp.id
                                        route = KaryawanSubRoute.DETAIL
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    }
    }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        if (motionLevel == com.example.ui.theme.ResolvedMotionLevel.PENUH) {
            SharedTransitionLayout {
                CompositionLocalProvider(LocalAppSharedTransitionScope provides this) {
                    renderKaryawanContent()
                }
            }
        } else {
            CompositionLocalProvider(LocalAppSharedTransitionScope provides null) {
                renderKaryawanContent()
            }
        }
        uiState.payoutDetail?.let { detail ->
            PayoutDetailDialog(
                detail = detail,
                onUpdateNote = { note -> viewModel.updatePayoutNote(detail.payoutWithAdjustments.payout.id, note) },
                onVoid = { viewModel.voidPayout(detail.payoutWithAdjustments.payout.id) },
                onDismiss = viewModel::dismissPayoutDetail
            )
        }
        uiState.calculationDraft?.let { draft ->
            PayrollCalculationSheet(
                draft = draft,
                settings = uiState.settings,
                cashBalance = uiState.cashBalance,
                qrisBalance = uiState.qrisBalance,
                kasActive = uiState.kasActive,
                onChangePeriod = viewModel::updateCalculationPeriod,
                onToggleDate = viewModel::toggleWorkedDate,
                onSetAllDates = viewModel::setAllWorkedDates,
                onAddAdjustment = viewModel::addAdjustment,
                onRemoveAdjustment = viewModel::removeAdjustment,
                onSelectPaidFrom = viewModel::setDraftPaidFrom,
                onChangeNote = viewModel::setDraftNote,
                onConfirmPay = viewModel::savePayoutFromDraft,
                onDismiss = viewModel::dismissCalculationSheet
            )
        }
    }
}

@Composable
private fun EmployeeListCard(
    employee: EmployeeEntity,
    totalPaid: Long,
    isArchived: Boolean = false,
    onClick: () -> Unit
) {
    ReceiptCard(
        modifier = Modifier
            .fillMaxWidth()
            .appSharedBounds("karyawan_row_${employee.id}")
            .testTag("employee_card_${employee.id}"),
        containerColor = if (isArchived) AppTheme.colors.surfaceAlt else AppTheme.colors.surface,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 64.dp)
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = employee.name + if (isArchived) " (Arsip)" else "",
                    style = MaterialTheme.typography.titleMedium,
                    color = AppTheme.colors.onSurface,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${PayrollCalculator.formatBpPercent(employee.defaultPercentBp)} · ${PayrollPeriodType.displayLabel(employee.defaultPeriodType)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTheme.colors.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Total dibayar", style = MaterialTheme.typography.labelSmall, color = AppTheme.colors.onSurfaceVariant)
                Text(
                    text = formatRupiah(totalPaid),
                    style = AppTheme.moneyTextStyle.copy(fontSize = 15.sp),
                    color = AppTheme.colors.onSurface
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmployeeFormDialog(
    existing: EmployeeEntity?,
    otherActivePercentBp: Long,
    onSave: (name: String, phone: String?, percentBp: Long, defaultPeriodType: String, startDate: String?, note: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var phone by remember(existing) { mutableStateOf(existing?.phone.orEmpty()) }
    var percentStr by remember(existing) {
        mutableStateOf(existing?.let { PayrollCalculator.formatBpInput(it.defaultPercentBp) }.orEmpty())
    }
    var periodType by remember(existing) {
        mutableStateOf(existing?.defaultPeriodType ?: PayrollPeriodType.MINGGUAN)
    }
    var startDate by remember(existing) { mutableStateOf(existing?.startDate.orEmpty()) }
    var note by remember(existing) { mutableStateOf(existing?.note.orEmpty()) }

    val parsedBp = PayrollCalculator.parsePercentToBp(percentStr)
    val projectedTotalBp = otherActivePercentBp + (parsedBp ?: 0L)
    val canSave = name.isNotBlank() && parsedBp != null && parsedBp in 0L..10_000L

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text(if (existing == null) "Tambah Karyawan" else "Edit Karyawan") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama karyawan") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("employee_name_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("No. HP (opsional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = percentStr,
                    onValueChange = { percentStr = it },
                    label = { Text("Persentase bagi hasil (%)") },
                    placeholder = { Text("Contoh: 10 atau 12,5") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    isError = percentStr.isNotBlank() && parsedBp == null,
                    modifier = Modifier.fillMaxWidth().testTag("employee_percent_input")
                )
                if (projectedTotalBp > 10_000L && parsedBp != null) {
                    Text(
                        text = "Perhatian: total persentase aktif menjadi ${PayrollCalculator.formatBpPercent(projectedTotalBp)} (> 100%).",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.warning,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text("Periode default", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PayrollPeriodType.ALL.forEach { type ->
                        InkFilterChip(
                            label = PayrollPeriodType.displayLabel(type),
                            selected = periodType == type,
                            onClick = { periodType = type }
                        )
                    }
                }
                OutlinedTextField(
                    value = startDate,
                    onValueChange = { startDate = it },
                    label = { Text("Tanggal mulai (YYYY-MM-DD, opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Catatan (opsional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (parsedBp != null) {
                        onSave(name, phone, parsedBp, periodType, startDate, note)
                    }
                },
                enabled = canSave,
                modifier = Modifier.testTag("save_employee_button")
            ) {
                Text("Simpan", color = AppTheme.colors.primary, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}
