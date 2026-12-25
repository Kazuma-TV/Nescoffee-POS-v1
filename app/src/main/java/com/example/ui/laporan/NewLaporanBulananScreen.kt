package com.example.ui.laporan

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AppSettings
import com.example.data.local.SettingsRepository
import com.example.data.report.MonthlyPdfGenerator
import com.example.data.report.MonthlyReportData
import com.example.data.report.MonthlyReportDataBuilder
import com.example.data.report.YearMonthKey
import com.example.data.repository.PosRepository
import com.example.ui.components.AppBadge
import com.example.ui.components.AppBannerData
import com.example.ui.components.AppButton
import com.example.ui.components.AppButtonVariant
import com.example.ui.components.AppCard
import com.example.ui.components.AppMoneyText
import com.example.ui.components.AppSwitch
import com.example.ui.components.AppTopBar
import com.example.ui.components.LocalAppOverlayState
import com.example.ui.theme.AppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

@Composable
fun NewLaporanBulananScreen(
    posRepository: PosRepository,
    settingsRepository: SettingsRepository,
    @Suppress("UNUSED_PARAMETER") snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val overlayState = LocalAppOverlayState.current
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val settings by settingsRepository.settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())

    val currentMonth = remember(settings.cutoffHour) {
        YearMonthKey.fromMillis(System.currentTimeMillis(), settings.cutoffHour)
    }
    var selectedMonth by remember { mutableStateOf(YearMonthKey.defaultLastMonth(cutoffHour = settings.cutoffHour)) }
    var includeEmployeeDetails by remember { mutableStateOf(false) }
    var isWorking by remember { mutableStateOf(false) }
    var lastReportData by remember { mutableStateOf<MonthlyReportData?>(null) }
    var generatedPdfFile by remember { mutableStateOf<File?>(null) }
    var generatedFileName by remember { mutableStateOf<String?>(null) }

    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        val src = generatedPdfFile ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(src).use { inp -> inp.copyTo(out) }
                    } ?: error("Tidak dapat membuka file tujuan")
                }
            }
            if (res.isSuccess) {
                overlayState.showBanner(AppBannerData(message = "PDF berhasil disimpan"))
            } else {
                overlayState.showBanner(
                    AppBannerData(
                        message = "Gagal menyimpan PDF: ${res.exceptionOrNull()?.message ?: "tidak diketahui"}",
                        isWarning = true
                    )
                )
            }
        }
    }

    val isCurrentMonthSelected = selectedMonth == currentMonth

    Column(
        modifier = modifier
            .fillMaxSize()
    ) {
        AppTopBar(
            title = "Laporan Bulanan",
            collapseFraction = 1f,
            navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("laporan_bulanan_back_button")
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
                .padding(horizontal = spacing.screenPadding, vertical = spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            // Month picker card
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm)
                ) {
                    Text(
                        text = "Pilih Bulan",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                selectedMonth = selectedMonth.shiftMonths(-1)
                                generatedPdfFile = null
                                lastReportData = null
                            },
                            modifier = Modifier.testTag("monthly_prev_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                                contentDescription = "Bulan sebelumnya",
                                tint = colors.onSurface
                            )
                        }
                        Text(
                            text = selectedMonth.formatIndonesianTitle(),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(
                            onClick = {
                                val next = selectedMonth.shiftMonths(1)
                                if (next.formatIso() <= currentMonth.formatIso()) {
                                    selectedMonth = next
                                    generatedPdfFile = null
                                    lastReportData = null
                                }
                            },
                            enabled = selectedMonth.formatIso() < currentMonth.formatIso(),
                            modifier = Modifier.testTag("monthly_next_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = "Bulan berikutnya",
                                tint = if (selectedMonth.formatIso() < currentMonth.formatIso()) {
                                    colors.onSurface
                                } else {
                                    colors.onSurfaceVariant.copy(alpha = 0.4f)
                                }
                            )
                        }
                    }

                    if (isCurrentMonthSelected) {
                        AppBadge(
                            text = "Bulan berjalan, belum final",
                            containerColor = colors.warningContainer,
                            contentColor = colors.warning
                        )
                    }
                }
            }

            if (settings.payrollEnabled) {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.lg, vertical = spacing.md),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = spacing.sm)) {
                            Text(
                                text = "Sertakan rincian gaji per karyawan",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onSurface,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Hanya menampilkan nama dan total dibayar (tanpa nomor telepon).",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        AppSwitch(
                            checked = includeEmployeeDetails,
                            onCheckedChange = {
                                includeEmployeeDetails = it
                                generatedPdfFile = null
                            },
                            modifier = Modifier.testTag("monthly_include_employee_switch")
                        )
                    }
                }
            }

            AppButton(
                text = if (isWorking) "Menyusun PDF..." else "Buat PDF",
                enabled = !isWorking,
                variant = AppButtonVariant.PRIMARY,
                onClick = {
                    scope.launch {
                        isWorking = true
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                val data = posRepository.loadMonthlyReportData(
                                    period = selectedMonth,
                                    includeEmployeeDetails = includeEmployeeDetails
                                )
                                val fileName = MonthlyReportDataBuilder.buildPdfFileName(data.boothName, selectedMonth)
                                val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
                                val outFile = File(exportDir, fileName)
                                MonthlyPdfGenerator.generateToFile(data, outFile)
                                Triple(data, outFile, fileName)
                            }
                        }
                        isWorking = false
                        result.onSuccess { (data, file, name) ->
                            lastReportData = data
                            generatedPdfFile = file
                            generatedFileName = name
                            overlayState.showBanner(AppBannerData(message = "PDF siap: $name"))
                        }.onFailure { err ->
                            overlayState.showBanner(
                                AppBannerData(message = "Gagal membuat PDF: ${err.message ?: "tidak diketahui"}", isWarning = true)
                            )
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("monthly_generate_pdf_button")
            )

            if (isWorking) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(color = colors.primary)
                    Spacer(Modifier.padding(spacing.xs))
                    Text("Menyiapkan laporan...", color = colors.onSurfaceVariant)
                }
            }

            lastReportData?.let { data ->
                AppCard(modifier = Modifier.fillMaxWidth(), isMoneyCard = true) {
                    Column(
                        modifier = Modifier.padding(spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            Icon(Icons.Outlined.Description, contentDescription = null, tint = colors.success)
                            Text(
                                text = generatedFileName ?: "Laporan siap",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onSurface,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (data.isEmptyPeriod) {
                            Text(
                                text = "Tidak ada penjualan pada periode ini",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Omzet bersih", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                                AppMoneyText(data.totalOmzet, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Laba (sebelum gaji)", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                                AppMoneyText(
                                    data.netProfitBeforeSalary,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (data.netProfitBeforeSalary >= 0L) colors.success else colors.danger
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Cup terjual", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                                Text(
                                    text = "${data.totalCups} cup (${data.transactionCount} transaksi)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
                        ) {
                            AppButton(
                                text = "Bagikan",
                                variant = AppButtonVariant.SECONDARY,
                                onClick = {
                                    val file = generatedPdfFile ?: return@AppButton
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        file
                                    )
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/pdf"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        putExtra(Intent.EXTRA_SUBJECT, generatedFileName ?: file.name)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Bagikan Laporan PDF"))
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("monthly_share_pdf_button")
                            )
                            AppButton(
                                text = "Simpan",
                                variant = AppButtonVariant.SECONDARY,
                                onClick = {
                                    val file = generatedPdfFile ?: return@AppButton
                                    val name = generatedFileName ?: file.name
                                    val folderUriStr = settings.snapshotFolderUri
                                    if (!folderUriStr.isNullOrBlank()) {
                                        scope.launch {
                                            val savedToFolder = withContext(Dispatchers.IO) {
                                                runCatching {
                                                    val treeUri = Uri.parse(folderUriStr)
                                                    val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
                                                    val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                                                    val newDocUri = DocumentsContract.createDocument(
                                                        context.contentResolver,
                                                        parentDocUri,
                                                        "application/pdf",
                                                        name
                                                    ) ?: error("Folder tidak dapat ditulis")
                                                    context.contentResolver.openOutputStream(newDocUri)?.use { out ->
                                                        FileInputStream(file).use { inp -> inp.copyTo(out) }
                                                    } ?: error("Gagal membuka file tujuan")
                                                }
                                            }
                                            if (savedToFolder.isSuccess) {
                                                overlayState.showBanner(AppBannerData(message = "PDF disimpan ke folder cadangan"))
                                            } else {
                                                savePdfLauncher.launch(name)
                                            }
                                        }
                                    } else {
                                        savePdfLauncher.launch(name)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("monthly_save_pdf_button")
                            )
                        }
                    }
                }
            }

            AppButton(
                text = "Ekspor CSV transaksi",
                enabled = !isWorking,
                variant = AppButtonVariant.SECONDARY,
                onClick = {
                    scope.launch {
                        isWorking = true
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                val orders = posRepository.loadOrdersForTransactionCsv(selectedMonth)
                                val csv = MonthlyReportDataBuilder.buildTransactionCsv(orders)
                                val name = MonthlyReportDataBuilder.buildCsvFileName(settings.boothName, selectedMonth)
                                val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
                                val file = File(exportDir, name)
                                file.writeText(csv, Charsets.UTF_8)
                                file to name
                            }
                        }
                        isWorking = false
                        result.onSuccess { (file, name) ->
                            val uri = FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                file
                            )
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/csv"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                putExtra(Intent.EXTRA_SUBJECT, name)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, "Ekspor CSV transaksi"))
                        }.onFailure { err ->
                            overlayState.showBanner(
                                AppBannerData(message = "Gagal membuat CSV: ${err.message ?: "tidak diketahui"}", isWarning = true)
                            )
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("monthly_export_csv_button")
            )

            Spacer(Modifier.height(spacing.lg))
        }
    }
}
