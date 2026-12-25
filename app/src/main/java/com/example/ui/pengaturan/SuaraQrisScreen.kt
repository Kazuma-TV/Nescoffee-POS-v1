package com.example.ui.pengaturan

import com.example.ui.theme.AppTheme
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AppSettings
import com.example.data.local.QrisNotificationParser
import com.example.data.local.QrisParseRules
import com.example.data.local.SettingsRepository
import com.example.data.local.entity.QrisNotificationEntity
import com.example.data.local.entity.QrisNotificationStatus
import com.example.ui.components.AppBannerData
import com.example.ui.components.LocalAppOverlayState
import com.example.ui.motion.SwipeableCardStack
import com.example.data.qris.AppNotificationStats
import com.example.data.qris.LaunchableAppEntry
import com.example.data.qris.LauncherAppsHelper
import com.example.data.qris.QrisDayReconciliationSummary
import com.example.data.qris.QrisDiagnosaEntry
import com.example.data.qris.QrisKeepAliveService
import com.example.data.qris.QrisNotificationPipeline
import com.example.data.qris.TtsVoiceStatus
import com.example.data.repository.PosRepository
import com.example.ui.components.InkFilterChip
import com.example.ui.components.AppTopBar
import com.example.ui.components.PrimaryThumbButton
import com.example.ui.components.ReceiptCard
import com.example.ui.components.ReceiptDivider
import com.example.ui.components.SecondaryInkButton
import com.example.util.BusinessCalendar
import com.example.util.formatDateTimeShort
import com.example.util.formatOrderNumber
import com.example.util.formatRupiah
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class RiwayatFilter {
    SEMUA,
    BELUM_TERHUBUNG
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SuaraQrisScreen(
    settingsRepository: SettingsRepository,
    posRepository: PosRepository,
    pipeline: QrisNotificationPipeline,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val settings by settingsRepository.settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())
    val isListenerConnected by pipeline.isListenerConnected.collectAsStateWithLifecycle()
    val appStats by pipeline.appStats.collectAsStateWithLifecycle()
    val diagnosaEntries by pipeline.diagnosaEntries.collectAsStateWithLifecycle()
    val ttsStatus by pipeline.ttsManager.voiceStatus.collectAsStateWithLifecycle()
    val notificationLogs by posRepository.observeQrisNotifications().collectAsStateWithLifecycle(initialValue = emptyList())
    LaunchedEffect(pipeline) {
        pipeline.ttsManager.ensureInitialized()
    }

    var permissionGranted by remember { mutableStateOf(pipeline.isNotificationAccessGranted()) }
    var launchableApps by remember { mutableStateOf<List<LaunchableAppEntry>>(emptyList()) }
    var appSearchQuery by remember { mutableStateOf("") }
    var showAllApps by remember { mutableStateOf(false) }

    var prefixInput by remember(settings.qrisSoundPrefix) { mutableStateOf(settings.qrisSoundPrefix) }
    var repeatCount by remember(settings.qrisSoundRepeatCount) { mutableIntStateOf(settings.qrisSoundRepeatCount) }
    var paymentKwInput by remember(settings.qrisPaymentKeywords) {
        mutableStateOf(QrisNotificationParser.formatKeywordsCsv(settings.qrisPaymentKeywords))
    }
    var ignoreKwInput by remember(settings.qrisIgnoreKeywords) {
        mutableStateOf(QrisNotificationParser.formatKeywordsCsv(settings.qrisIgnoreKeywords))
    }
    var balanceKwInput by remember(settings.qrisBalanceMarkers) {
        mutableStateOf(QrisNotificationParser.formatKeywordsCsv(settings.qrisBalanceMarkers))
    }
    var testParseInput by remember { mutableStateOf("Pembayaran QRIS diterima Rp 15.000 dari Budi") }
    var simulationAmountInput by remember { mutableStateOf("15000") }
    var showDiagnosaList by remember { mutableStateOf(false) }

    var editingStartTime by remember { mutableStateOf(false) }
    var editingEndTime by remember { mutableStateOf(false) }

    val todayKey = remember(settings.cutoffHour) {
        BusinessCalendar.businessDayKey(System.currentTimeMillis(), settings.cutoffHour)
    }
    var selectedReconDate by remember(todayKey) { mutableStateOf(todayKey) }
    var reconSummary by remember { mutableStateOf<QrisDayReconciliationSummary?>(null) }
    var riwayatFilter by remember { mutableStateOf(RiwayatFilter.SEMUA) }
    var expandedLogId by remember { mutableStateOf<Long?>(null) }
    var nonSaleDialogTarget by remember { mutableStateOf<QrisNotificationEntity?>(null) }
    var orderNumbersById by remember { mutableStateOf<Map<Long, Int>>(emptyMap()) }
    var showUnmatchedReviewStack by remember { mutableStateOf(false) }
    var skippedReconIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    val overlayState = LocalAppOverlayState.current

    BackHandler { onBack() }

    LaunchedEffect(settings.qrisSoundPackages) {
        launchableApps = withContext(Dispatchers.IO) {
            LauncherAppsHelper.loadLaunchableApps(context, settings.qrisSoundPackages)
        }
    }

    LaunchedEffect(selectedReconDate, settings.cutoffHour, notificationLogs) {
        reconSummary = withContext(Dispatchers.IO) {
            posRepository.getQrisDayReconciliationSummary(selectedReconDate, settings.cutoffHour)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionGranted = pipeline.isNotificationAccessGranted()
                if (permissionGranted) {
                    pipeline.requestRebindIfGranted()
                }
                pipeline.ttsManager.recheckIndonesianVoice()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(notificationLogs) {
        val missingIds = notificationLogs.mapNotNull { it.matchedOrderId }
            .distinct()
            .filter { it !in orderNumbersById }
        if (missingIds.isNotEmpty()) {
            val resolved = mutableMapOf<Long, Int>()
            for (oid in missingIds) {
                posRepository.getOrderNumberById(oid)?.let { num ->
                    resolved[oid] = num
                }
            }
            if (resolved.isNotEmpty()) {
                orderNumbersById = orderNumbersById + resolved
            }
        }
    }

    if (editingStartTime) {
        ActiveHourPickerDialog(
            title = "Jam Mulai Aktif",
            initialMinute = settings.qrisActiveStartMinute,
            onDismiss = { editingStartTime = false },
            onConfirm = { newStart ->
                editingStartTime = false
                scope.launch {
                    settingsRepository.setQrisActiveHours(
                        enabled = settings.qrisActiveHoursEnabled,
                        startMinute = newStart,
                        endMinute = settings.qrisActiveEndMinute
                    )
                }
            }
        )
    }

    if (editingEndTime) {
        ActiveHourPickerDialog(
            title = "Jam Selesai Aktif",
            initialMinute = settings.qrisActiveEndMinute,
            onDismiss = { editingEndTime = false },
            onConfirm = { newEnd ->
                editingEndTime = false
                scope.launch {
                    settingsRepository.setQrisActiveHours(
                        enabled = settings.qrisActiveHoursEnabled,
                        startMinute = settings.qrisActiveStartMinute,
                        endMinute = newEnd
                    )
                }
            }
        )
    }

    nonSaleDialogTarget?.let { targetLog ->
        var noteText by remember(targetLog.id) { mutableStateOf(targetLog.nonSaleNote.orEmpty()) }
        AlertDialog(
            onDismissRequest = { nonSaleDialogTarget = null },
            containerColor = AppTheme.colors.background,
            title = {
                Text(
                    if (targetLog.nonSale) "Batalkan Tanda Bukan Penjualan?" else "Tandai Bukan Penjualan"
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (targetLog.nonSale) {
                            "Notifikasi ini akan dihitung kembali sebagai pembayaran penjualan QRIS."
                        } else {
                            "Misalnya transfer pribadi, refund masuk, atau uji coba. Tidak akan dihitung dalam rekonsiliasi penjualan harian."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppTheme.colors.onSurface
                    )
                    if (!targetLog.nonSale) {
                        OutlinedTextField(
                            value = noteText,
                            onValueChange = { noteText = it },
                            label = { Text("Catatan (opsional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("nonsale_note_input")
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val nextNonSale = !targetLog.nonSale
                        nonSaleDialogTarget = null
                        scope.launch {
                            posRepository.setQrisNotificationNonSale(
                                notificationId = targetLog.id,
                                nonSale = nextNonSale,
                                note = noteText
                            )
                            reconSummary = withContext(Dispatchers.IO) {
                                posRepository.getQrisDayReconciliationSummary(selectedReconDate, settings.cutoffHour)
                            }
                            snackbarHostState.showSnackbar(
                                if (nextNonSale) "Ditandai bukan penjualan" else "Dikembalikan ke penjualan",
                                duration = SnackbarDuration.Short
                            )
                        }
                    }
                ) {
                    Text(
                        if (targetLog.nonSale) "Kembalikan" else "Simpan",
                        color = AppTheme.colors.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { nonSaleDialogTarget = null }) {
                    Text("Batal")
                }
            }
        )
    }

    val currentRules = remember(paymentKwInput, ignoreKwInput, balanceKwInput, prefixInput) {
        QrisParseRules(
            paymentKeywords = QrisNotificationParser.parseCsvKeywords(paymentKwInput),
            ignoreKeywords = QrisNotificationParser.parseCsvKeywords(ignoreKwInput),
            balanceMarkers = QrisNotificationParser.parseCsvKeywords(balanceKwInput),
            prefix = prefixInput
        )
    }
    val testParseResult = remember(testParseInput, currentRules) {
        QrisNotificationParser.parse(testParseInput, currentRules)
    }

    val filteredDayLogs = remember(notificationLogs, selectedReconDate, settings.cutoffHour, riwayatFilter) {
        val (dayStart, dayEnd) = BusinessCalendar.businessDayRangeMillis(selectedReconDate, settings.cutoffHour)
        val inDay = notificationLogs.filter { it.receivedAt in dayStart until dayEnd }
        when (riwayatFilter) {
            RiwayatFilter.SEMUA -> inDay
            RiwayatFilter.BELUM_TERHUBUNG -> inDay.filter {
                !it.isSimulation &&
                    !it.nonSale &&
                    it.status == QrisNotificationStatus.DIUMUMKAN &&
                    it.matchedOrderId == null
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
    ) {
        AppTopBar(
            title = "Suara QRIS",
            collapseFraction = 1f,
            navigationIcon = {
                IconButton(onClick = onBack, modifier = Modifier.testTag("suara_qris_back_button")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Kembali", tint = AppTheme.colors.onSurface)
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // SECTION 1: Status & izin
            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("1. Status & Izin", style = MaterialTheme.typography.titleMedium)

                    StatusRow(
                        label = "Akses notifikasi",
                        value = if (permissionGranted) "Diizinkan" else "Belum diizinkan",
                        isGood = permissionGranted
                    )
                    StatusRow(
                        label = "Status pendengar",
                        value = if (isListenerConnected) "Pendengar aktif" else "Pendengar tidak aktif",
                        isGood = isListenerConnected
                    )

                    SecondaryInkButton(
                        text = "Buka Pengaturan Akses Notifikasi",
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "open_notification_access_button"
                    )

                    SecondaryInkButton(
                        text = "Pengecualian Optimasi Baterai",
                        onClick = {
                            val opened = runCatching {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                    context.startActivity(
                                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                            data = Uri.parse("package:${context.packageName}")
                                        }
                                    )
                                } else {
                                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                }
                            }.isSuccess
                            if (!opened) {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "open_battery_settings_button"
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                text = "Mode andal (layanan siaga)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Menampilkan notifikasi hening agar Android tidak mematikan pendengar suara saat layar mati.",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppTheme.colors.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.qrisReliableModeEnabled,
                            onCheckedChange = { checked ->
                                scope.launch {
                                    settingsRepository.setQrisReliableModeEnabled(checked)
                                    QrisKeepAliveService.syncState(
                                        context,
                                        qrisSoundEnabled = settings.qrisSoundEnabled,
                                        reliableModeEnabled = checked
                                    )
                                }
                            },
                            modifier = Modifier.testTag("toggle_qris_reliable_mode")
                        )
                    }

                    Surface(
                        shape = AppTheme.shapes.card,
                        color = AppTheme.colors.surfaceAlt,
                        border = BorderStroke(1.dp, AppTheme.colors.onSurface)
                    ) {
                        Text(
                            text = "Panduan keandalan: matikan optimasi baterai untuk aplikasi ini dan izinkan jalan di latar belakang / autostart pada pengaturan merek HP (Xiaomi/MIUI, Oppo, Vivo, Realme, Samsung) agar suara tetap aktif saat layar mati.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppTheme.colors.onSurface,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }

            // SECTION 2: Aplikasi sumber (Manual launcher app picker)
            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.Apps, contentDescription = null, tint = AppTheme.colors.onSurface)
                        Text("2. Aplikasi Sumber", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "Pilih secara manual aplikasi bank, dompet digital, atau merchant QRIS. Hanya notifikasi dari aplikasi terpilih yang dibaca.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.onSurfaceVariant
                    )

                    val selectedApps = remember(launchableApps, settings.qrisSoundPackages) {
                        launchableApps.filter { it.packageName in settings.qrisSoundPackages }
                    }
                    if (selectedApps.isNotEmpty()) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            selectedApps.forEach { entry ->
                                Surface(
                                    onClick = {
                                        val next = settings.qrisSoundPackages - entry.packageName
                                        scope.launch { settingsRepository.setQrisSoundPackages(next) }
                                    },
                                    shape = AppTheme.shapes.card,
                                    color = AppTheme.colors.successContainer,
                                    border = BorderStroke(1.dp, AppTheme.colors.success),
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = entry.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = AppTheme.colors.success,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Icon(
                                            Icons.Outlined.Close,
                                            contentDescription = "Hapus ${entry.label}",
                                            tint = AppTheme.colors.success,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = appSearchQuery,
                        onValueChange = { appSearchQuery = it },
                        label = { Text("Cari nama atau paket aplikasi") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("qris_app_search_input")
                    )

                    val filteredApps = remember(launchableApps, appSearchQuery) {
                        val q = appSearchQuery.trim().lowercase()
                        if (q.isEmpty()) launchableApps
                        else launchableApps.filter {
                            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
                        }
                    }
                    val recommendedList = remember(filteredApps) { filteredApps.filter { it.isRecommended } }
                    val otherList = remember(filteredApps) { filteredApps.filter { !it.isRecommended } }

                    if (recommendedList.isNotEmpty()) {
                        Text(
                            text = "Disarankan (${recommendedList.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = AppTheme.colors.primary
                        )
                        recommendedList.forEach { appEntry ->
                            SourceAppPickerRow(
                                entry = appEntry,
                                checked = appEntry.packageName in settings.qrisSoundPackages,
                                stats = appStats[appEntry.packageName],
                                onToggle = { checked ->
                                    val next = if (checked) {
                                        settings.qrisSoundPackages + appEntry.packageName
                                    } else {
                                        settings.qrisSoundPackages - appEntry.packageName
                                    }
                                    scope.launch { settingsRepository.setQrisSoundPackages(next) }
                                }
                            )
                        }
                    }

                    val displayedOthers = if (showAllApps || appSearchQuery.isNotBlank() || recommendedList.isEmpty()) {
                        otherList
                    } else {
                        otherList.take(5)
                    }

                    if (displayedOthers.isNotEmpty()) {
                        Text(
                            text = "Aplikasi lainnya (${otherList.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = AppTheme.colors.onSurface
                        )
                        displayedOthers.forEach { appEntry ->
                            SourceAppPickerRow(
                                entry = appEntry,
                                checked = appEntry.packageName in settings.qrisSoundPackages,
                                stats = appStats[appEntry.packageName],
                                onToggle = { checked ->
                                    val next = if (checked) {
                                        settings.qrisSoundPackages + appEntry.packageName
                                    } else {
                                        settings.qrisSoundPackages - appEntry.packageName
                                    }
                                    scope.launch { settingsRepository.setQrisSoundPackages(next) }
                                }
                            )
                        }
                        if (otherList.size > 5 && appSearchQuery.isBlank() && recommendedList.isNotEmpty()) {
                            SecondaryInkButton(
                                text = if (showAllApps) "Ringkas daftar" else "Lihat semua (${otherList.size} aplikasi)",
                                onClick = { showAllApps = !showAllApps },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    if (filteredApps.isEmpty()) {
                        Text(
                            text = "Tidak ada aplikasi cocok dengan pencarian.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppTheme.colors.onSurfaceVariant
                        )
                    }

                    if (settings.qrisSoundPackages.isNotEmpty()) {
                        val firstSelectedPkg = settings.qrisSoundPackages.sorted().first()
                        SecondaryInkButton(
                            text = "Buka pengaturan notifikasi aplikasi",
                            onClick = {
                                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, firstSelectedPkg)
                                }
                                val ok = runCatching { context.startActivity(intent) }.isSuccess
                                if (!ok) {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.parse("package:$firstSelectedPkg")
                                            }
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "open_selected_app_notif_settings"
                        )
                    }
                }
            }

            // SECTION 3: Aturan pembacaan
            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("3. Aturan Pembacaan", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = paymentKwInput,
                        onValueChange = { paymentKwInput = it },
                        label = { Text("Kata kunci pembayaran (pisahkan koma)") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = ignoreKwInput,
                        onValueChange = { ignoreKwInput = it },
                        label = { Text("Kata diabaikan (pisahkan koma)") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = balanceKwInput,
                        onValueChange = { balanceKwInput = it },
                        label = { Text("Penanda saldo (pisahkan koma)") },
                        minLines = 1,
                        modifier = Modifier.fillMaxWidth()
                    )
                    PrimaryThumbButton(
                        text = "Simpan Aturan Pembacaan",
                        onClick = {
                            scope.launch {
                                settingsRepository.setQrisPaymentKeywords(QrisNotificationParser.parseCsvKeywords(paymentKwInput))
                                settingsRepository.setQrisIgnoreKeywords(QrisNotificationParser.parseCsvKeywords(ignoreKwInput))
                                settingsRepository.setQrisBalanceMarkers(QrisNotificationParser.parseCsvKeywords(balanceKwInput))
                                snackbarHostState.showSnackbar("Aturan pembacaan disimpan", duration = SnackbarDuration.Short)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "save_qris_rules_button"
                    )

                    ReceiptDivider()
                    Text("Tes Parsing", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = testParseInput,
                        onValueChange = { testParseInput = it },
                        label = { Text("Tempel contoh teks notifikasi") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("tes_parsing_input")
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth().testTag("tes_parsing_result"),
                        shape = AppTheme.shapes.card,
                        color = if (testParseResult.status == QrisNotificationStatus.DIUMUMKAN) AppTheme.colors.successContainer else AppTheme.colors.surfaceAlt,
                        border = BorderStroke(1.5.dp, if (testParseResult.status == QrisNotificationStatus.DIUMUMKAN) AppTheme.colors.success else AppTheme.colors.onSurface)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "Keputusan: ${testParseResult.status} (${testParseResult.reasonCode ?: "-"})",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (testParseResult.status == QrisNotificationStatus.DIUMUMKAN) AppTheme.colors.success else AppTheme.colors.onSurface
                            )
                            Text(
                                text = "Nominal: ${testParseResult.parsedAmount?.let { formatRupiah(it) } ?: "-"}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AppTheme.colors.onSurface
                            )
                            if (!testParseResult.reason.isNullOrBlank()) {
                                Text(
                                    text = "Alasan: ${testParseResult.reason}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppTheme.colors.onSurfaceVariant
                                )
                            }
                            if (!testParseResult.speechText.isNullOrBlank()) {
                                Text(
                                    text = "Kalimat: \"${testParseResult.speechText}\"",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppTheme.colors.onSurface,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            // SECTION 4: Suara (Sistem TTS & Paket Suara Offline)
            VoiceVariantSection(
                settings = settings,
                prefixInput = prefixInput,
                onPrefixInputChange = { prefixInput = it },
                repeatCount = repeatCount,
                onRepeatCountChange = { repeatCount = it },
                settingsRepository = settingsRepository,
                pipeline = pipeline,
                snackbarHostState = snackbarHostState,
                ttsStatus = ttsStatus
            )

            // SECTION 5: Jam aktif & pengaturan lain
            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("5. Jam Aktif & Pengaturan Lain", style = MaterialTheme.typography.titleMedium)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("Batasi jam aktif suara", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (settings.qrisActiveHoursEnabled) {
                                    "Aktif pukul ${QrisNotificationParser.formatMinuteOfDay(settings.qrisActiveStartMinute)} – ${QrisNotificationParser.formatMinuteOfDay(settings.qrisActiveEndMinute)}"
                                } else {
                                    "Aktif 24 jam (nonaktif batasan waktu)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = AppTheme.colors.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.qrisActiveHoursEnabled,
                            onCheckedChange = { checked ->
                                scope.launch {
                                    settingsRepository.setQrisActiveHours(
                                        enabled = checked,
                                        startMinute = settings.qrisActiveStartMinute,
                                        endMinute = settings.qrisActiveEndMinute
                                    )
                                }
                            },
                            modifier = Modifier.testTag("toggle_qris_active_hours")
                        )
                    }

                    if (settings.qrisActiveHoursEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SecondaryInkButton(
                                text = "Mulai: ${QrisNotificationParser.formatMinuteOfDay(settings.qrisActiveStartMinute)}",
                                onClick = { editingStartTime = true },
                                modifier = Modifier.weight(1f),
                                testTag = "active_hour_start_button"
                            )
                            SecondaryInkButton(
                                text = "Selesai: ${QrisNotificationParser.formatMinuteOfDay(settings.qrisActiveEndMinute)}",
                                onClick = { editingEndTime = true },
                                modifier = Modifier.weight(1f),
                                testTag = "active_hour_end_button"
                            )
                        }
                    }

                    ReceiptDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                text = "Konfirmasi otomatis jika nominal cocok",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Peringatan: jika dua pelanggan membayar nominal sama berdekatan, sistem bisa mengonfirmasi pesanan yang sedang terbuka lebih cepat. Tersedia hitung mundur 3 detik dengan tombol Batal.",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppTheme.colors.danger
                            )
                        }
                        Switch(
                            checked = settings.qrisAutoConfirmEnabled,
                            onCheckedChange = { checked ->
                                scope.launch { settingsRepository.setQrisAutoConfirmEnabled(checked) }
                            },
                            modifier = Modifier.testTag("toggle_qris_auto_confirm")
                        )
                    }
                }
            }

            // SECTION 6: Alat uji (Simulasi + Diagnosa last-30)
            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("6. Alat Uji & Diagnosa", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Jalankan suara, getar, banner, dan log bertanda SIMULASI. Simulasi TIDAK PERNAH mencocokkan atau mengonfirmasi pesanan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = simulationAmountInput,
                            onValueChange = { s -> simulationAmountInput = s.filter { it.isDigit() } },
                            label = { Text("Nominal (Rp)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f).testTag("simulasi_amount_input")
                        )
                        PrimaryThumbButton(
                            text = "Simulasi",
                            onClick = {
                                val amount = simulationAmountInput.toLongOrNull() ?: 0L
                                if (amount <= 0L) {
                                    scope.launch { snackbarHostState.showSnackbar("Masukkan nominal > 0") }
                                } else {
                                    scope.launch {
                                        pipeline.simulateNotification(amount)
                                        snackbarHostState.showSnackbar(
                                            "Simulasi ${formatRupiah(amount)} dijalankan",
                                            duration = SnackbarDuration.Short
                                        )
                                    }
                                }
                            },
                            testTag = "run_simulasi_button"
                        )
                    }

                    ReceiptDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable { showDiagnosaList = !showDiagnosaList },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Diagnosa Sesi (${diagnosaEntries.size}/30)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Icon(
                            imageVector = if (showDiagnosaList) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = "Buka diagnosa",
                            tint = AppTheme.colors.onSurface
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SecondaryInkButton(
                            text = "Salin diagnosa",
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(
                                    ClipData.newPlainText("Diagnosa Suara QRIS", pipeline.formatDiagnosaReport())
                                )
                                scope.launch {
                                    snackbarHostState.showSnackbar("Diagnosa disalin ke papan klip", duration = SnackbarDuration.Short)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "copy_diagnosa_button"
                        )
                    }

                    if (showDiagnosaList) {
                        if (diagnosaEntries.isEmpty()) {
                            Text(
                                text = "Belum ada catatan diagnosa pada sesi ini.",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppTheme.colors.onSurfaceVariant
                            )
                        } else {
                            diagnosaEntries.forEach { d ->
                                DiagnosaEntryRow(entry = d)
                            }
                        }
                    }
                }
            }

            // SECTION 7: Riwayat & rekonsiliasi
            ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "7. Riwayat & Rekonsiliasi",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        if (notificationLogs.isNotEmpty()) {
                            SecondaryInkButton(
                                text = "Hapus riwayat",
                                contentColor = AppTheme.colors.danger,
                                onClick = {
                                    scope.launch {
                                        posRepository.clearQrisNotifications()
                                        snackbarHostState.showSnackbar("Riwayat notifikasi dihapus")
                                    }
                                },
                                testTag = "clear_qris_logs_button"
                            )
                        }
                    }
                    Text(
                        "Tersimpan lokal saja (tidak ikut backup cloud / ekspor JSON). Otomatis dihapus setelah 30 hari.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.onSurfaceVariant
                    )

                    // Business date switcher (last 7 days)
                    val dateOptions = remember(todayKey) {
                        (0..6).map { offset -> BusinessCalendar.shiftBusinessDayKey(todayKey, -offset) }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        dateOptions.forEachIndexed { idx, dayKey ->
                            InkFilterChip(
                                label = when (idx) {
                                    0 -> "Hari ini ($dayKey)"
                                    1 -> "Kemarin"
                                    else -> dayKey.takeLast(5)
                                },
                                selected = selectedReconDate == dayKey,
                                onClick = { selectedReconDate = dayKey }
                            )
                        }
                    }

                    reconSummary?.let { summary ->
                        val diff = summary.differenceAmount
                        Surface(
                            modifier = Modifier.fillMaxWidth().testTag("qris_reconciliation_card"),
                            shape = AppTheme.shapes.card,
                            color = if (diff == 0L) AppTheme.colors.successContainer else AppTheme.colors.warningContainer,
                            border = BorderStroke(1.5.dp, if (diff == 0L) AppTheme.colors.success else AppTheme.colors.onSurface)
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Rekonsiliasi $selectedReconDate",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = AppTheme.colors.onSurface
                                )
                                Text(
                                    text = "Notifikasi diumumkan (${summary.announcedCount}x): ${formatRupiah(summary.announcedTotalAmount)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AppTheme.colors.onSurface
                                )
                                Text(
                                    text = "QRIS di POS (${summary.posQrisOrderCount} pesanan): ${formatRupiah(summary.posQrisTotalAmount)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AppTheme.colors.onSurface
                                )
                                Text(
                                    text = when {
                                        diff == 0L -> "Selisih: Rp 0 (Cocok)"
                                        diff > 0L -> "Selisih: +${formatRupiah(diff)} (Notifikasi lebih besar — cek pembayaran belum dicatat / non-penjualan)"
                                        else -> "Selisih: -${formatRupiah(-diff)} (POS lebih besar — cek notifikasi yang terlewat)"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (diff == 0L) AppTheme.colors.success else AppTheme.colors.warning
                                )
                                if (summary.unmatchedAnnouncedCount > 0 || summary.lateLinkedCount > 0 || summary.nonSaleExcludedCount > 0) {
                                    Text(
                                        text = "Belum terhubung: ${summary.unmatchedAnnouncedCount} • Terlambat: ${summary.lateLinkedCount} • Bukan penjualan: ${summary.nonSaleExcludedCount}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AppTheme.colors.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    val unmatchedDayLogs = remember(filteredDayLogs, skippedReconIds) {
                        val range = BusinessCalendar.businessDayRangeMillis(selectedReconDate, settings.cutoffHour)
                        val candidates = notificationLogs.filter {
                            it.receivedAt in range.first until range.second &&
                                !it.isSimulation &&
                                it.status == QrisNotificationStatus.DIUMUMKAN &&
                                it.matchedOrderId == null &&
                                !it.nonSale
                        }
                        val skippedSet = skippedReconIds.toSet()
                        candidates.filter { it.id !in skippedSet } +
                            skippedReconIds.mapNotNull { id -> candidates.firstOrNull { it.id == id } }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InkFilterChip(
                            label = "Semua (${notificationLogs.count { val r = BusinessCalendar.businessDayRangeMillis(selectedReconDate, settings.cutoffHour); it.receivedAt in r.first until r.second }})",
                            selected = riwayatFilter == RiwayatFilter.SEMUA,
                            onClick = { riwayatFilter = RiwayatFilter.SEMUA },
                            testTag = "filter_riwayat_semua"
                        )
                        InkFilterChip(
                            label = "Belum terhubung",
                            selected = riwayatFilter == RiwayatFilter.BELUM_TERHUBUNG,
                            onClick = { riwayatFilter = RiwayatFilter.BELUM_TERHUBUNG },
                            testTag = "filter_riwayat_belum_terhubung"
                        )
                    }

                    if (riwayatFilter == RiwayatFilter.BELUM_TERHUBUNG && unmatchedDayLogs.isNotEmpty()) {
                        SecondaryInkButton(
                            text = if (showUnmatchedReviewStack) "Kembali ke daftar" else "Tinjau belum terhubung (${unmatchedDayLogs.size})",
                            onClick = { showUnmatchedReviewStack = !showUnmatchedReviewStack },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "qris_review_unmatched_toggle"
                        )
                    }

                    if (riwayatFilter == RiwayatFilter.BELUM_TERHUBUNG && showUnmatchedReviewStack && unmatchedDayLogs.isNotEmpty()) {
                        Text(
                            text = "Geser kanan untuk tandai bukan penjualan, kiri untuk lewati sementara.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppTheme.colors.onSurfaceVariant
                        )
                        SwipeableCardStack(
                            items = unmatchedDayLogs,
                            itemKey = { it.id },
                            onSwipeRight = { log ->
                                scope.launch {
                                    posRepository.setQrisNotificationNonSale(
                                        notificationId = log.id,
                                        nonSale = true,
                                        note = "Ditandai bukan penjualan dari tinjau cepat"
                                    )
                                    reconSummary = withContext(Dispatchers.IO) {
                                        posRepository.getQrisDayReconciliationSummary(selectedReconDate, settings.cutoffHour)
                                    }
                                    overlayState.showBanner(
                                        AppBannerData(
                                            message = "Ditandai bukan penjualan (${log.parsedAmount?.let { formatRupiah(it) } ?: "-"})",
                                            actionLabel = "Urungkan",
                                            onAction = {
                                                scope.launch {
                                                    posRepository.setQrisNotificationNonSale(
                                                        notificationId = log.id,
                                                        nonSale = false,
                                                        note = ""
                                                    )
                                                    reconSummary = withContext(Dispatchers.IO) {
                                                        posRepository.getQrisDayReconciliationSummary(selectedReconDate, settings.cutoffHour)
                                                    }
                                                }
                                            }
                                        )
                                    )
                                }
                            },
                            onSwipeLeft = { log ->
                                val previous = skippedReconIds
                                skippedReconIds = previous.filterNot { it == log.id } + log.id
                                overlayState.showBanner(
                                    AppBannerData(
                                        message = "Notifikasi dilewati sementara",
                                        actionLabel = "Urungkan",
                                        onAction = { skippedReconIds = previous }
                                    )
                                )
                            },
                            rightActionLabel = "Bukan jual",
                            leftActionLabel = "Lewati",
                            rightHintLabel = "NON-JUAL",
                            leftHintLabel = "LEWATI"
                        ) { log ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = log.appLabel ?: log.packageName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = AppTheme.colors.onSurface
                                )
                                Text(
                                    text = log.parsedAmount?.let { formatRupiah(it) } ?: "-",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = AppTheme.colors.primary
                                )
                                Text(
                                    text = formatDateTimeShort(log.receivedAt),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppTheme.colors.onSurfaceVariant
                                )
                                Text(
                                    text = log.rawText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppTheme.colors.onSurface,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else if (filteredDayLogs.isEmpty()) {
                        Text(
                            text = if (riwayatFilter == RiwayatFilter.BELUM_TERHUBUNG) {
                                "Tidak ada notifikasi QRIS yang belum terhubung pada tanggal ini."
                            } else {
                                "Belum ada riwayat notifikasi QRIS pada tanggal $selectedReconDate."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppTheme.colors.onSurfaceVariant
                        )
                    } else {
                        filteredDayLogs.forEach { log ->
                            val isExpanded = expandedLogId == log.id
                            val matchedNum = log.matchedOrderId?.let { orderNumbersById[it] }
                            NotificationLogRow(
                                log = log,
                                matchedOrderNumber = matchedNum,
                                expanded = isExpanded,
                                onClick = { expandedLogId = if (isExpanded) null else log.id },
                                onToggleNonSale = { nonSaleDialogTarget = log }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SourceAppPickerRow(
    entry: LaunchableAppEntry,
    checked: Boolean,
    stats: AppNotificationStats?,
    onToggle: (Boolean) -> Unit
) {
    val iconBitmap = remember(entry.packageName, entry.icon) {
        entry.icon?.let { runCatching { it.toBitmap(72, 72).asImageBitmap() }.getOrNull() }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .border(1.dp, AppTheme.colors.onSurface, AppTheme.shapes.card)
            .background(if (checked) AppTheme.colors.successContainer else AppTheme.colors.surface, AppTheme.shapes.card)
            .clickable { onToggle(!checked) }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onToggle
        )
        if (iconBitmap != null) {
            Image(
                bitmap = iconBitmap,
                contentDescription = entry.label,
                modifier = Modifier.size(32.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = entry.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = AppTheme.colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!entry.isInstalled) {
                    Text(
                        text = "(Tidak terpasang)",
                        style = MaterialTheme.typography.labelSmall,
                        color = AppTheme.colors.danger
                    )
                }
            }
            Text(
                text = entry.packageName,
                style = MaterialTheme.typography.bodySmall,
                color = AppTheme.colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (stats != null) {
                Text(
                    text = "Terakhir terdeteksi: ${formatDateTimeShort(stats.lastSeenAtMillis)} (${stats.count}x)",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.success
                )
            }
        }
    }
}

@Composable
private fun ActiveHourPickerDialog(
    title: String,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var selectedHour by remember { mutableIntStateOf((initialMinute / 60).coerceIn(0, 23)) }
    var selectedMin by remember { mutableIntStateOf(((initialMinute % 60) / 15) * 15) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Waktu terpilih: ${selectedHour.toString().padStart(2, '0')}:${selectedMin.toString().padStart(2, '0')}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = AppTheme.colors.primary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SecondaryInkButton(
                        text = "-1 Jam",
                        onClick = { selectedHour = (selectedHour + 23) % 24 },
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryInkButton(
                        text = "+1 Jam",
                        onClick = { selectedHour = (selectedHour + 1) % 24 },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(0, 15, 30, 45).forEach { m ->
                        InkFilterChip(
                            label = ":${m.toString().padStart(2, '0')}",
                            selected = selectedMin == m,
                            onClick = { selectedMin = m }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selectedHour * 60 + selectedMin) }) {
                Text("Simpan", color = AppTheme.colors.primary, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}

@Composable
private fun DiagnosaEntryRow(entry: QrisDiagnosaEntry) {
    val bg = when (entry.status) {
        QrisNotificationStatus.DIUMUMKAN -> AppTheme.colors.successContainer
        "SUARA_GAGAL" -> AppTheme.colors.dangerContainer
        else -> AppTheme.colors.surfaceAlt
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppTheme.shapes.card,
        color = bg,
        border = BorderStroke(1.dp, AppTheme.colors.onSurface)
    ) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${entry.reasonCode} • ${entry.appLabel ?: entry.packageName}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = AppTheme.colors.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (entry.amount != null) {
                    Text(
                        text = formatRupiah(entry.amount),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = AppTheme.colors.onSurface
                    )
                }
            }
            Text(
                text = "${formatDateTimeShort(entry.timestampMillis)} — ${entry.detail}",
                style = MaterialTheme.typography.bodySmall,
                color = AppTheme.colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StatusRow(label: String, value: String, isGood: Boolean) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppTheme.shapes.card,
        color = if (isGood) AppTheme.colors.successContainer else AppTheme.colors.dangerContainer,
        border = BorderStroke(1.dp, if (isGood) AppTheme.colors.success else AppTheme.colors.danger)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (isGood) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = if (isGood) AppTheme.colors.success else AppTheme.colors.danger
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.onSurfaceVariant)
                Text(
                    value,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (isGood) AppTheme.colors.success else AppTheme.colors.danger
                )
            }
        }
    }
}

@Composable
private fun NotificationLogRow(
    log: QrisNotificationEntity,
    matchedOrderNumber: Int?,
    expanded: Boolean,
    onClick: () -> Unit,
    onToggleNonSale: () -> Unit
) {
    val bgColor = when {
        log.isSimulation -> AppTheme.colors.warningContainer
        log.nonSale -> AppTheme.colors.surfaceAlt
        log.status == QrisNotificationStatus.DIUMUMKAN -> AppTheme.colors.successContainer
        else -> AppTheme.colors.surfaceAlt
    }
    val statusColor = when {
        log.isSimulation -> AppTheme.colors.warning
        log.nonSale -> AppTheme.colors.onSurfaceVariant
        log.status == QrisNotificationStatus.DIUMUMKAN -> AppTheme.colors.success
        log.status == QrisNotificationStatus.DUPLIKAT -> AppTheme.colors.primary
        else -> AppTheme.colors.onSurfaceVariant
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = AppTheme.shapes.card,
        color = bgColor,
        border = BorderStroke(1.dp, AppTheme.colors.onSurface)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (log.isSimulation) "SIMULASI" else (log.appLabel ?: log.packageName),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = AppTheme.colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = log.parsedAmount?.let { formatRupiah(it) } ?: "-",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = AppTheme.colors.onSurface
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${formatDateTimeShort(log.receivedAt)} • ${log.status}",
                    style = MaterialTheme.typography.bodySmall,
                    color = statusColor,
                    fontWeight = FontWeight.SemiBold
                )
                if (matchedOrderNumber != null) {
                    Text(
                        text = if (log.lateLinked) {
                            "Pesanan ${formatOrderNumber(matchedOrderNumber)} (Terlambat)"
                        } else {
                            "Pesanan ${formatOrderNumber(matchedOrderNumber)}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.success,
                        fontWeight = FontWeight.Bold
                    )
                } else if (log.nonSale) {
                    Text(
                        text = "Bukan penjualan",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (!log.reason.isNullOrBlank()) {
                Text(
                    text = log.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant
                )
            }
            if (!log.nonSaleNote.isNullOrBlank()) {
                Text(
                    text = "Catatan non-penjualan: ${log.nonSaleNote}",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.primary
                )
            }
            if (expanded) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = log.rawText,
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurface
                )
                if (!log.isSimulation && log.status == QrisNotificationStatus.DIUMUMKAN && log.matchedOrderId == null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    SecondaryInkButton(
                        text = if (log.nonSale) "Batalkan Tanda Bukan Penjualan" else "Tandai bukan penjualan",
                        onClick = onToggleNonSale,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "toggle_nonsale_${log.id}"
                    )
                }
            }
        }
    }
}
