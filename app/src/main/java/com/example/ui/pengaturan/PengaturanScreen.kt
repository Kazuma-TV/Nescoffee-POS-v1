package com.example.ui.pengaturan

import com.example.ui.theme.AppTheme
import androidx.compose.material.icons.outlined.Palette
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.dao.KasConsistencyIssue
import com.example.data.local.dao.StockRecomputeDiff
import com.example.data.local.entity.IngredientEntity
import com.example.util.formatRupiah
import com.example.ui.components.InkFilterChip
import com.example.ui.components.PrimaryThumbButton
import com.example.ui.components.ReceiptCard
import com.example.ui.components.SecondaryInkButton
import com.example.util.BusinessCalendar
import com.example.util.formatDateTimeShort
import com.example.util.formatMilliUnits
import com.example.util.parseMilliUnits
import java.io.File

private enum class SettingsSectionTab(val label: String) {
    UMUM("Umum & QRIS"),
    FITUR("Fitur"),
    BAHAN_RESEP("Bahan & Resep"),
    MENU("Kelola Menu"),
    VARIAN("Varian"),
    DATA("Backup & Data")
}

@Composable
fun PengaturanScreen(
    viewModel: PengaturanViewModel,
    snackbarHostState: SnackbarHostState,
    onOpenBackupScreen: () -> Unit,
    onOpenKaryawanScreen: () -> Unit = {},
    onOpenQrisScreen: () -> Unit = {},
    onOpenSuaraQrisScreen: () -> Unit = {},
    onOpenSalinanLokalScreen: () -> Unit = {},
    onOpenPromoScreen: () -> Unit = {},
    onOpenPengingatScreen: () -> Unit = {},
    onOpenTampilanScreen: () -> Unit = {},
    openBahanResepTick: Int = 0,
    initialSectionKey: String? = null,
    hideHeaderAndTabs: Boolean = false,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var activeSection by remember(initialSectionKey) {
        mutableStateOf(
            when (initialSectionKey) {
                "fitur" -> SettingsSectionTab.FITUR
                "bahan_resep" -> SettingsSectionTab.BAHAN_RESEP
                "menu" -> SettingsSectionTab.MENU
                "varian" -> SettingsSectionTab.VARIAN
                "data" -> SettingsSectionTab.DATA
                else -> SettingsSectionTab.UMUM
            }
        )
    }
    var boothNameInput by remember(uiState.settings.boothName) { mutableStateOf(uiState.settings.boothName) }
    var cutoffHourInput by remember(uiState.settings.cutoffHour) { mutableIntStateOf(uiState.settings.cutoffHour) }

    val showBahanResepTab = uiState.settings.stockEnabled || uiState.settings.hppEnabled
    val visibleTabs = remember(showBahanResepTab) {
        if (showBahanResepTab) {
            SettingsSectionTab.entries
        } else {
            SettingsSectionTab.entries.filter { it != SettingsSectionTab.BAHAN_RESEP }
        }
    }

    LaunchedEffect(showBahanResepTab) {
        if (!showBahanResepTab && activeSection == SettingsSectionTab.BAHAN_RESEP) {
            activeSection = SettingsSectionTab.FITUR
        }
    }

    LaunchedEffect(openBahanResepTick) {
        if (openBahanResepTick > 0 && showBahanResepTab) {
            activeSection = SettingsSectionTab.BAHAN_RESEP
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.importQrisImage(uri)
        }
    }

    val createJsonDoc = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportJsonToUri(uri)
        }
    }

    val openJsonDoc = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.stageJsonImportFromUri(uri)
        }
    }

    LaunchedEffect(event) {
        val ev = event ?: return@LaunchedEffect
        viewModel.consumeEvent()
        when (ev) {
            is PengaturanEvent.Message -> {
                snackbarHostState.showSnackbar(ev.text, duration = SnackbarDuration.Short)
            }
            is PengaturanEvent.ShareJsonUri -> {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, ev.uri)
                    putExtra(Intent.EXTRA_SUBJECT, "Backup Nescaffee (${ev.fileName})")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Bagikan File Backup"))
            }
            is PengaturanEvent.QrisPayloadDecoded -> Unit
        }
    }

    uiState.pendingImportPayload?.let { payload ->
        AlertDialog(
            onDismissRequest = viewModel::dismissImportConfirmation,
            containerColor = AppTheme.colors.background,
            title = { Text("Pulihkan Data JSON?") },
            text = {
                Text(
                    "Data di HP ini akan diganti dengan data backup dari ${formatDateTimeShort(payload.createdAtMillis)} " +
                        "(${payload.orders.size} transaksi, ${payload.menuItems.size} menu)."
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::confirmImportPayload) {
                    Text("Ganti Data", color = AppTheme.colors.danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissImportConfirmation) { Text("Batal") }
            }
        )
    }

    if (uiState.showGuidedSetup) {
        GuidedStockSetupDialog(
            ingredients = uiState.ingredients.filter { !it.archived },
            onAddIngredient = { name, unit ->
                viewModel.saveIngredient(
                    existing = null,
                    name = name,
                    unitLabel = unit,
                    unitCostX100 = null,
                    minStockMilli = null,
                    initialStockMilli = null
                )
            },
            onFinishInitialStock = viewModel::saveInitialStocksFromGuidedSetup,
            onDismiss = viewModel::dismissGuidedSetup
        )
    }

    uiState.recomputeReport?.let { diffs ->
        RecomputeReportDialog(
            diffs = diffs,
            onDismiss = viewModel::dismissRecomputeReport
        )
    }

    if (uiState.showGuidedKasSetup) {
        GuidedKasSetupDialog(
            onConfirm = viewModel::confirmOpeningKasBalances,
            onDismiss = viewModel::dismissGuidedKasSetup
        )
    }

    uiState.kasConsistencyReport?.let { issues ->
        KasConsistencyReportDialog(
            issues = issues,
            onDismiss = viewModel::dismissKasConsistencyReport
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
    ) {
        if (!hideHeaderAndTabs) {
            Text(
                text = "Pengaturan",
            style = MaterialTheme.typography.headlineMedium,
            color = com.example.ui.theme.AppTheme.colors.onBackground,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )

        ReceiptCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("open_tampilan_screen_card"),
            onClick = onOpenTampilanScreen
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = androidx.compose.material.icons.Icons.Outlined.Palette,
                        contentDescription = null,
                        tint = com.example.ui.theme.AppTheme.colors.primary
                    )
                    Column {
                        Text(
                            text = "Tampilan",
                            style = MaterialTheme.typography.titleMedium,
                            color = com.example.ui.theme.AppTheme.colors.onSurface,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Gaya, mode terang/gelap, palet & animasi",
                            style = MaterialTheme.typography.bodySmall,
                            color = com.example.ui.theme.AppTheme.colors.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = "Buka Tampilan",
                    tint = com.example.ui.theme.AppTheme.colors.onSurface
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))

        if (uiState.settings.payrollEnabled) {
            ReceiptCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("open_karyawan_screen_card"),
                borderStroke = BorderStroke(2.dp, AppTheme.colors.onSurface),
                onClick = onOpenKaryawanScreen
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Groups, contentDescription = null, tint = AppTheme.colors.primary)
                        Column {
                            Text(
                                text = "Karyawan & Gaji",
                                style = MaterialTheme.typography.titleMedium,
                                color = AppTheme.colors.onSurface,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Bagi hasil, hitung & bayar gaji karyawan",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppTheme.colors.onSurfaceVariant
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = "Buka Karyawan & Gaji",
                        tint = AppTheme.colors.onSurface
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        // Sub-navigation chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            visibleTabs.forEach { tab ->
                InkFilterChip(
                    label = tab.label,
                    selected = activeSection == tab,
                    onClick = { activeSection = tab },
                    modifier = Modifier.testTag("settings_tab_${tab.name.lowercase()}")
                )
            }
        }

            Spacer(modifier = Modifier.height(12.dp))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (activeSection) {
                SettingsSectionTab.UMUM -> {
                    // Booth identity & business day cutoff
                    ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("Identitas Kedai & Jam Operasional", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(
                                value = boothNameInput,
                                onValueChange = { boothNameInput = it },
                                label = { Text("Nama kedai") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("booth_name_input")
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Jam pergantian hari", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Transaksi dini hari sebelum jam ini masuk hari sebelumnya.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = AppTheme.colors.onSurfaceVariant
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    SecondaryInkButton(
                                        text = "-",
                                        minHeight = 48.dp,
                                        onClick = { cutoffHourInput = (cutoffHourInput + 23) % 24 }
                                    )
                                    Text(
                                        text = BusinessCalendar.formatCutoffHour(cutoffHourInput),
                                        style = AppTheme.moneyTextStyle.copy(fontSize = 18.sp),
                                        modifier = Modifier.padding(horizontal = 12.dp)
                                    )
                                    SecondaryInkButton(
                                        text = "+",
                                        minHeight = 48.dp,
                                        onClick = { cutoffHourInput = (cutoffHourInput + 1) % 24 }
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text(
                                        "Jaga layar tetap nyala saat kasir buka",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "Layar tetap aktif selama shift buka dan belum tutup hari.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = AppTheme.colors.onSurfaceVariant
                                    )
                                }
                                com.example.ui.components.AppSwitch(
                                    checked = uiState.settings.keepScreenOnWhenOpen,
                                    onCheckedChange = viewModel::setKeepScreenOnWhenOpen,
                                    modifier = Modifier.testTag("toggle_keep_screen_on")
                                )
                            }
                            PrimaryThumbButton(
                                text = "Simpan Pengaturan Kedai",
                                onClick = { viewModel.saveBoothSettings(boothNameInput, cutoffHourInput) },
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "save_booth_settings_button"
                            )
                        }
                    }

                    // QRIS entry (opens Pengaturan > QRIS)
                    ReceiptCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenQrisScreen)
                            .testTag("open_qris_settings_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Outlined.QrCode2, contentDescription = null, tint = AppTheme.colors.onSurface)
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("QRIS", style = MaterialTheme.typography.titleMedium)
                                val modeLabel = if (uiState.settings.qrisMode == com.example.data.local.QrisMode.DINAMIS) {
                                    "Mode: Dinamis (payload nominal otomatis)"
                                } else {
                                    "Mode: Statis (gambar)"
                                }
                                Text(modeLabel, style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.onSurfaceVariant)
                                val statusText = if (uiState.settings.qrisMode == com.example.data.local.QrisMode.DINAMIS) {
                                    val ok = !uiState.settings.qrisPayload.isNullOrBlank() &&
                                        com.example.data.local.QrisPayloadProcessor.parse(uiState.settings.qrisPayload!!).isValid
                                    if (ok) "Payload valid • aktif" else "Payload belum valid • fallback statis"
                                } else {
                                    val hasImg = !uiState.settings.qrisImagePath.isNullOrBlank() &&
                                        File(uiState.settings.qrisImagePath!!).exists()
                                    if (hasImg) "Gambar siap digunakan" else "Belum ada gambar QRIS"
                                }
                                Text(statusText, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.primary, fontWeight = FontWeight.SemiBold)
                            }
                            Text("Atur ›", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.primary, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                SettingsSectionTab.FITUR -> {
                    ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text("Fitur Tambahan (Opsional)", style = MaterialTheme.typography.titleMedium)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text("Stok bahan", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        "Catat pemakaian bahan saat penjualan & tampilkan tab Stok di bawah.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = AppTheme.colors.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = uiState.settings.stockEnabled,
                                    onCheckedChange = viewModel::setStockEnabled,
                                    modifier = Modifier.testTag("toggle_stock_enabled")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text("HPP & laba", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        "Hitung modal per cup, laba kotor, dan margin di Laporan.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = AppTheme.colors.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = uiState.settings.hppEnabled,
                                    onCheckedChange = viewModel::setHppEnabled,
                                    modifier = Modifier.testTag("toggle_hpp_enabled")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text("Kas & saldo", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        "Catat saldo Tunai & QRIS, transfer, dan koreksi kas. Tampilkan tab Kas.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = AppTheme.colors.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = uiState.settings.kasEnabled,
                                    onCheckedChange = viewModel::setKasEnabled,
                                    modifier = Modifier.testTag("toggle_kas_enabled")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text("Karyawan & gaji", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        "Bagi hasil karyawan berdasarkan laba, tidak mengubah Pengeluaran.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = AppTheme.colors.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = uiState.settings.payrollEnabled,
                                    onCheckedChange = viewModel::setPayrollEnabled,
                                    modifier = Modifier.testTag("toggle_payroll_enabled")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text("Suara QRIS", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        "Umumkan pembayaran QRIS masuk dari notifikasi aplikasi merchant/bank.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = AppTheme.colors.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = uiState.settings.qrisSoundEnabled,
                                    onCheckedChange = viewModel::setQrisSoundEnabled,
                                    modifier = Modifier.testTag("toggle_qris_sound_enabled")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text("Promo", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        "Aktifkan promo otomatis 'Beli X gratis Y' berdasarkan kelompok menu.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = AppTheme.colors.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = uiState.settings.promoEnabled,
                                    onCheckedChange = viewModel::setPromoEnabled,
                                    modifier = Modifier.testTag("toggle_promo_enabled")
                                )
                            }
                        }
                    }

                    ReceiptCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenPengingatScreen)
                            .testTag("open_pengingat_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Pengingat Lokal", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Atur notifikasi buka/tutup kasir, backup, salinan lokal, dan stok menipis.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppTheme.colors.onSurfaceVariant
                                )
                            }
                            Text("Atur ›", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.primary, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (uiState.settings.promoEnabled) {
                        ReceiptCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenPromoScreen)
                                .testTag("open_promo_settings_card")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Atur Promo & Kelompok", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Kelola aturan Beli X Gratis Y, jadwal, dan kelompok menu.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AppTheme.colors.onSurfaceVariant
                                    )
                                }
                                Text("Atur ›", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.primary, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    if (uiState.settings.qrisSoundEnabled) {
                        ReceiptCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenSuaraQrisScreen)
                                .testTag("open_suara_qris_settings_card")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Pengaturan Suara QRIS", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Izin, aplikasi sumber, aturan kata kunci, tes suara, simulasi & riwayat.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AppTheme.colors.onSurfaceVariant
                                    )
                                }
                                Text("Atur ›", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.primary, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    if (uiState.settings.kasEnabled) {
                        ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Pengaturan Kas & Saldo", style = MaterialTheme.typography.titleMedium)
                                uiState.settings.kasStartAtMillis?.let { startAt ->
                                    Text(
                                        text = "Pencatatan kas dimulai: ${formatDateTimeShort(startAt)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AppTheme.colors.onSurfaceVariant
                                    )
                                }
                                SecondaryInkButton(
                                    text = "Hitung ulang saldo",
                                    minHeight = 48.dp,
                                    onClick = viewModel::verifyKasBalances,
                                    modifier = Modifier.fillMaxWidth(),
                                    testTag = "recompute_kas_button"
                                )
                            }
                        }
                    }

                    if (uiState.settings.stockEnabled) {
                        ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text("Pengaturan Stok", style = MaterialTheme.typography.titleMedium)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Ambang sisa cup di Kasir", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "Tampilkan badge 'Sisa N' jika perkiraan cup <= angka ini.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = AppTheme.colors.onSurfaceVariant
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        SecondaryInkButton(
                                            text = "-",
                                            minHeight = 48.dp,
                                            onClick = {
                                                viewModel.setLowStockCupThreshold(uiState.settings.lowStockCupThreshold - 1)
                                            }
                                        )
                                        Text(
                                            text = uiState.settings.lowStockCupThreshold.toString(),
                                            style = AppTheme.moneyTextStyle.copy(fontSize = 18.sp),
                                            modifier = Modifier.padding(horizontal = 12.dp)
                                        )
                                        SecondaryInkButton(
                                            text = "+",
                                            minHeight = 48.dp,
                                            onClick = {
                                                viewModel.setLowStockCupThreshold(uiState.settings.lowStockCupThreshold + 1)
                                            }
                                        )
                                    }
                                }

                                SecondaryInkButton(
                                    text = "Panduan Isi Bahan & Stok Awal",
                                    minHeight = 48.dp,
                                    onClick = viewModel::openGuidedSetup,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                SecondaryInkButton(
                                    text = "Hitung ulang stok dari riwayat",
                                    minHeight = 48.dp,
                                    onClick = viewModel::recomputeStockFromHistory,
                                    modifier = Modifier.fillMaxWidth(),
                                    testTag = "recompute_stock_button"
                                )
                            }
                        }
                    }
                }

                SettingsSectionTab.BAHAN_RESEP -> {
                    BahanResepSection(
                        stockEnabled = uiState.settings.stockEnabled,
                        hppEnabled = uiState.settings.hppEnabled,
                        priceUpdateMode = uiState.settings.priceUpdateMode,
                        priceUpdateThresholdPct = uiState.settings.priceUpdateThresholdPct,
                        costBasis = uiState.settings.costBasis,
                        onSetPriceUpdateMode = viewModel::setPriceUpdateMode,
                        onSetPriceUpdateThresholdPct = viewModel::setPriceUpdateThresholdPct,
                        onSetCostBasis = viewModel::setCostBasis,
                        ingredients = uiState.ingredients,
                        defaultCupIngredients = uiState.defaultCupIngredients,
                        onSaveIngredient = viewModel::saveIngredient,
                        onDeleteOrArchiveIngredient = viewModel::deleteOrArchiveIngredient,
                        onUnarchiveIngredient = viewModel::unarchiveIngredient,
                        onUpsertDefaultCupIngredient = viewModel::upsertDefaultCupIngredient,
                        onRemoveDefaultCupIngredient = viewModel::removeDefaultCupIngredient
                    )
                }

                SettingsSectionTab.MENU -> {
                    MenuManagerSection(
                        categories = uiState.categories,
                        menuItems = uiState.menuItems,
                        variantGroups = uiState.variantGroups,
                        stockEnabled = uiState.settings.stockEnabled,
                        hppEnabled = uiState.settings.hppEnabled,
                        ingredients = uiState.ingredients,
                        recipeLines = uiState.recipeLines,
                        defaultCupIngredients = uiState.defaultCupIngredients,
                        onSaveCategory = viewModel::saveCategory,
                        onToggleCategoryVisible = viewModel::toggleCategoryVisible,
                        onMoveCategory = viewModel::moveCategory,
                        onDeleteCategory = viewModel::deleteCategory,
                        onSaveMenuItem = viewModel::saveMenuItem,
                        onToggleMenuHidden = viewModel::toggleMenuItemHidden,
                        onMoveMenuItem = viewModel::moveMenuItem,
                        onDeleteMenuItem = viewModel::deleteMenuItem
                    )
                }

                SettingsSectionTab.VARIAN -> {
                    VariantManagerSection(
                        variantGroups = uiState.variantGroups,
                        stockEnabled = uiState.settings.stockEnabled,
                        hppEnabled = uiState.settings.hppEnabled,
                        ingredients = uiState.ingredients,
                        variantOptionIngredients = uiState.variantOptionIngredients,
                        onSaveGroup = viewModel::saveVariantGroup,
                        onDeleteGroup = viewModel::deleteVariantGroup,
                        onSaveOption = viewModel::saveVariantOption,
                        onSetDefaultOption = viewModel::setDefaultOption,
                        onDeleteOption = viewModel::deleteVariantOption
                    )
                }

                SettingsSectionTab.DATA -> {
                    // Firebase Cloud Backup & Pulihkan card
                    ReceiptCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderStroke = BorderStroke(2.dp, AppTheme.colors.onSurface)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.CloudUpload, contentDescription = null, tint = AppTheme.colors.primary)
                                Text("Backup & Pulihkan Cloud", style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                text = uiState.settings.googleAccountEmail?.let { "Akun: $it" }
                                    ?: "Belum masuk akun Google",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AppTheme.colors.onSurface
                            )
                            Text(
                                text = uiState.settings.lastBackupAtMillis?.let {
                                    "Terakhir backup: ${formatDateTimeShort(it)}"
                                } ?: "Backup cloud belum aktif",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AppTheme.colors.onSurfaceVariant
                            )
                            PrimaryThumbButton(
                                text = "Buka Backup & Pulihkan",
                                onClick = onOpenBackupScreen,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "open_backup_screen_button"
                            )
                        }
                    }

                    // Local automatic ZIP snapshots ("Salinan lokal")
                    ReceiptCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderStroke = BorderStroke(1.5.dp, AppTheme.colors.onSurface)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Salinan lokal", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = uiState.settings.lastSnapshotAtMillis?.let {
                                    "Terakhir: ${formatDateTimeShort(it)}"
                                } ?: "Belum ada salinan lokal dibuat",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AppTheme.colors.onSurface
                            )
                            Text(
                                text = if (uiState.settings.snapshotFolderUri.isNullOrBlank()) {
                                    "Salinan hilang jika aplikasi dihapus; pilih folder"
                                } else {
                                    "Tersimpan di aplikasi & folder pilihan"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (uiState.settings.snapshotFolderUri.isNullOrBlank()) {
                                    AppTheme.colors.warning
                                } else {
                                    AppTheme.colors.onSurfaceVariant
                                }
                            )
                            SecondaryInkButton(
                                text = "Buka Salinan Lokal",
                                onClick = onOpenSalinanLokalScreen,
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "open_salinan_lokal_button"
                            )
                        }
                    }

                    // Local JSON Export / Import (offline fallback)
                    ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Ekspor & Impor JSON Lokal (Offline)", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Simpan atau pulihkan seluruh data penjualan, menu, dan QRIS secara offline.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AppTheme.colors.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SecondaryInkButton(
                                    text = "Simpan JSON",
                                    onClick = {
                                        createJsonDoc.launch("nescaffee_backup_${System.currentTimeMillis()}.json")
                                    },
                                    modifier = Modifier.weight(1f),
                                    testTag = "export_json_file_button"
                                )
                                SecondaryInkButton(
                                    text = "Bagikan JSON",
                                    onClick = viewModel::shareJsonFile,
                                    modifier = Modifier.weight(1f),
                                    testTag = "share_json_file_button"
                                )
                            }
                            PrimaryThumbButton(
                                text = "Impor File Backup JSON",
                                containerColor = AppTheme.colors.onSurface,
                                onClick = {
                                    openJsonDoc.launch(arrayOf("application/json", "*/*"))
                                },
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "import_json_file_button"
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GuidedStockSetupDialog(
    ingredients: List<IngredientEntity>,
    onAddIngredient: (String, String) -> Unit,
    onFinishInitialStock: (Map<Long, Long>) -> Unit,
    onDismiss: () -> Unit
) {
    var step by remember { mutableIntStateOf(1) }
    var ingName by remember { mutableStateOf("") }
    var ingUnit by remember { mutableStateOf("sachet") }
    val stockInputs = remember { mutableStateMapOf<Long, String>() }
    val unitSuggestions = listOf("sachet", "gram", "ml", "pcs")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = {
            Text(if (step == 1) "Langkah 1/2: Tambah Bahan" else "Langkah 2/2: Stok Awal")
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (step == 1) {
                    Text(
                        "Masukkan bahan utama kedai (misal: Sachet Kopi, Susu UHT, Cup 14oz).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppTheme.colors.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = ingName,
                        onValueChange = { ingName = it },
                        label = { Text("Nama bahan") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = ingUnit,
                        onValueChange = { ingUnit = it },
                        label = { Text("Satuan") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        unitSuggestions.forEach { s ->
                            InkFilterChip(
                                label = s,
                                selected = ingUnit.equals(s, ignoreCase = true),
                                onClick = { ingUnit = s }
                            )
                        }
                    }
                    SecondaryInkButton(
                        text = "+ Tambah ke Daftar",
                        minHeight = 48.dp,
                        enabled = ingName.isNotBlank(),
                        onClick = {
                            onAddIngredient(ingName.trim(), ingUnit.trim().ifEmpty { "sachet" })
                            ingName = ""
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (ingredients.isNotEmpty()) {
                        Text("Bahan (${ingredients.size}): ${ingredients.joinToString(", ") { "${it.name} (${it.unitLabel})" }}", style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    if (ingredients.isEmpty()) {
                        Text("Belum ada bahan ditambahkan. Kamu bisa menambahkannya kapan saja di tab Bahan & Resep.")
                    } else {
                        Text(
                            "Isi jumlah stok awal yang ada di kedai saat ini (boleh dikosongkan).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppTheme.colors.onSurfaceVariant
                        )
                        ingredients.forEach { ing ->
                            OutlinedTextField(
                                value = stockInputs[ing.id] ?: "",
                                onValueChange = { stockInputs[ing.id] = it },
                                label = { Text("${ing.name} (${ing.unitLabel})") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (step == 1) {
                TextButton(onClick = { step = 2 }) {
                    Text("Lanjut", fontWeight = FontWeight.Bold)
                }
            } else {
                TextButton(onClick = {
                    val parsed = stockInputs.entries.mapNotNull { (id, txt) ->
                        val milli = parseMilliUnits(txt)
                        if (milli != null && milli > 0L) id to milli else null
                    }.toMap()
                    onFinishInitialStock(parsed)
                }) {
                    Text("Selesai", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Lewati") }
        }
    )
}

@Composable
private fun RecomputeReportDialog(
    diffs: List<StockRecomputeDiff>,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text("Hasil Hitung Ulang Stok") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (diffs.isEmpty()) {
                    Text("Semua stok bahan sudah cocok dengan riwayat mutasi.")
                } else {
                    Text("Ditemukan dan diperbaiki ${diffs.size} perbedaan:")
                    diffs.forEach { d ->
                        Text(
                            text = "• ${d.name}: ${formatMilliUnits(d.cachedBeforeMilli)} -> ${formatMilliUnits(d.recomputedMilli)} ${d.unitLabel}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun GuidedKasSetupDialog(
    onConfirm: (Long, Long) -> Unit,
    onDismiss: () -> Unit
) {
    var cashStr by remember { mutableStateOf("") }
    var qrisStr by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text("Atur Saldo Awal Kas") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Masukkan uang fisik di laci dan saldo QRIS saat ini. Transaksi sebelum waktu ini tidak dihitung ke saldo.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTheme.colors.onSurfaceVariant
                )
                OutlinedTextField(
                    value = cashStr,
                    onValueChange = { cashStr = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Kas tunai awal (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("kas_initial_cash_input")
                )
                OutlinedTextField(
                    value = qrisStr,
                    onValueChange = { qrisStr = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Saldo QRIS awal (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("kas_initial_qris_input")
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cash = cashStr.toLongOrNull() ?: 0L
                    val qris = qrisStr.toLongOrNull() ?: 0L
                    onConfirm(cash, qris)
                },
                modifier = Modifier.testTag("kas_initial_confirm_button")
            ) {
                Text("Aktifkan", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}

@Composable
private fun KasConsistencyReportDialog(
    issues: List<KasConsistencyIssue>,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text("Hasil Cek Saldo Kas") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (issues.isEmpty()) {
                    Text("Semua catatan kas cocok dengan pesanan, pengeluaran, dan belanja stok.")
                } else {
                    Text(
                        text = "Ditemukan ${issues.size} ketidaksesuaian:",
                        color = AppTheme.colors.danger,
                        fontWeight = FontWeight.Bold
                    )
                    issues.forEach { issue ->
                        Text(
                            text = "• ${issue.label}: tercatat ${formatRupiah(issue.recordedAmount)}, seharusnya ${formatRupiah(issue.expectedAmount)}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup", fontWeight = FontWeight.Bold)
            }
        }
    )
}
