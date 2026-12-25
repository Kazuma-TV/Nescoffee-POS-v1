package com.example.ui.pengaturan

import com.example.ui.theme.AppTheme
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.backup.BackupDiagnosticsStore
import com.example.ui.components.AppTopBar
import com.example.ui.components.PrimaryThumbButton
import com.example.ui.components.ReceiptCard
import com.example.ui.components.SecondaryInkButton
import com.example.util.formatDateTimeShort
import kotlinx.coroutines.launch

@Composable
fun BackupScreen(
    viewModel: BackupViewModel,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onOpenPemeriksaanData: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val event by viewModel.events.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showDiagHistory by remember { mutableStateOf(true) }

    LaunchedEffect(event) {
        val ev = event ?: return@LaunchedEffect
        viewModel.consumeEvent()
        when (ev) {
            is BackupEvent.SnackbarMessage -> {
                snackbarHostState.showSnackbar(ev.text, duration = SnackbarDuration.Short)
            }
        }
    }

    when (val dialog = uiState.dialogState) {
        BackupDialogState.ConfirmRestoreFromCloud -> {
            AlertDialog(
                onDismissRequest = viewModel::dismissDialog,
                containerColor = AppTheme.colors.background,
                title = { Text("Pulihkan dari Cloud?") },
                text = {
                    Text(
                        "Data di HP ini akan diganti dengan data backup dari cloud. " +
                            "Transaksi lokal yang belum diunggah akan hilang."
                    )
                },
                confirmButton = {
                    TextButton(onClick = { viewModel.confirmRestoreFromCloud() }) {
                        Text("Pulihkan Data", color = AppTheme.colors.danger, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::dismissDialog) { Text("Batal") }
                }
            )
        }

        BackupDialogState.OfferRestoreOnFirstSignIn -> {
            AlertDialog(
                onDismissRequest = viewModel::dismissDialog,
                containerColor = AppTheme.colors.background,
                title = { Text("Data Cloud Ditemukan") },
                text = {
                    Text(
                        "HP ini belum memiliki riwayat transaksi, dan akun Anda sudah memiliki backup di cloud. " +
                            "Pulihkan data dari cloud sekarang?"
                    )
                },
                confirmButton = {
                    TextButton(onClick = { viewModel.confirmRestoreFromCloud() }) {
                        Text("Pulihkan data dari cloud", color = AppTheme.colors.primary, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::dismissDialog) { Text("Nanti saja") }
                }
            )
        }

        BackupDialogState.ResolveBothHaveDataOnSignIn -> {
            AlertDialog(
                onDismissRequest = viewModel::dismissDialog,
                containerColor = AppTheme.colors.background,
                title = { Text("Data HP & Cloud Keduanya Ada") },
                text = {
                    Text(
                        "Baik HP ini maupun backup cloud memiliki data. Pilih tindakan yang Anda inginkan:\n" +
                            "• Pulihkan: Data di HP ini akan diganti oleh data cloud.\n" +
                            "• Unggah: Timpa cloud dengan data dari HP ini."
                    )
                },
                confirmButton = {
                    TextButton(onClick = { viewModel.confirmRestoreFromCloud() }) {
                        Text("Pulihkan (ganti data HP)", color = AppTheme.colors.danger, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = { viewModel.backupNow(forceOverwrite = true) }) {
                            Text("Unggah dari HP ini", color = AppTheme.colors.primary, fontWeight = FontWeight.Bold)
                        }
                        TextButton(onClick = viewModel::dismissDialog) { Text("Batal") }
                    }
                }
            )
        }

        is BackupDialogState.ConfirmOverwriteRemoteDays -> {
            AlertDialog(
                onDismissRequest = viewModel::dismissDialog,
                containerColor = AppTheme.colors.background,
                title = { Text("Konfirmasi Timpa Cloud") },
                text = {
                    Text(
                        "Backup cloud untuk tanggal ${dialog.days.joinToString(", ")} memiliki lebih banyak transaksi " +
                            "dibanding HP ini. Tetap timpa dengan data dari HP ini?"
                    )
                },
                confirmButton = {
                    TextButton(onClick = { viewModel.backupNow(forceOverwrite = true) }) {
                        Text("Timpa Cloud", color = AppTheme.colors.danger, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::dismissDialog) { Text("Batal") }
                }
            )
        }

        is BackupDialogState.ConfirmAccountMismatchForUpload -> {
            AlertDialog(
                onDismissRequest = viewModel::dismissDialog,
                containerColor = AppTheme.colors.background,
                title = { Text("Akun Google berbeda dari backup sebelumnya") },
                text = {
                    Text(
                        "Backup sebelumnya menggunakan akun ${BackupDiagnosticsStore.shortenUid(dialog.lastBackupUid)}, " +
                            "sedangkan sekarang masuk sebagai ${BackupDiagnosticsStore.shortenUid(uiState.currentUid)}. " +
                            "Tetap unggah ke akun Google ini?"
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.backupNow(
                                forceOverwrite = dialog.forceOverwrite,
                                confirmAccountMismatch = true
                            )
                        }
                    ) {
                        Text("Tetap Unggah", color = AppTheme.colors.primary, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::dismissDialog) { Text("Batal") }
                }
            )
        }

        is BackupDialogState.ConfirmAccountMismatchForRestore -> {
            AlertDialog(
                onDismissRequest = viewModel::dismissDialog,
                containerColor = AppTheme.colors.background,
                title = { Text("Akun Google berbeda dari backup sebelumnya") },
                text = {
                    Text(
                        "Backup sebelumnya menggunakan akun ${BackupDiagnosticsStore.shortenUid(dialog.lastBackupUid)}, " +
                            "sedangkan sekarang masuk sebagai ${BackupDiagnosticsStore.shortenUid(uiState.currentUid)}. " +
                            "Data lokal akan diganti dengan backup dari akun ini. Lanjutkan?"
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = { viewModel.confirmRestoreFromCloud(confirmAccountMismatch = true) }
                    ) {
                        Text("Tetap Pulihkan", color = AppTheme.colors.danger, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::dismissDialog) { Text("Batal") }
                }
            )
        }

        null -> Unit
    }

    Column(
        modifier = modifier
            .fillMaxSize()
    ) {
        AppTopBar(
            title = "Backup & Pulihkan",
            collapseFraction = 1f,
            navigationIcon = {
                IconButton(onClick = onBack, modifier = Modifier.testTag("backup_back_button")) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Kembali", tint = AppTheme.colors.onSurface)
                }
            }
        )

        if (uiState.isBusy) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = AppTheme.colors.primary
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Google Account & Sync Status Card
            item(key = "account") {
                val connectedEmail = uiState.settings.googleAccountEmail
                ReceiptCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderStroke = BorderStroke(2.dp, AppTheme.colors.onSurface)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Outlined.CloudDone,
                                contentDescription = null,
                                tint = if (uiState.isSignedIn) AppTheme.colors.success else AppTheme.colors.onSurfaceVariant
                            )
                            Text("Akun Backup Cloud (Google)", style = MaterialTheme.typography.titleMedium)
                        }

                        if (uiState.isSignedIn && connectedEmail != null) {
                            Text(
                                text = "Masuk sebagai: $connectedEmail",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = AppTheme.colors.onSurface
                            )
                            uiState.settings.googleAccountName?.let { name ->
                                Text(name, style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.onSurfaceVariant)
                            }
                        } else {
                            Text(
                                text = "Belum masuk akun Google. Kasir tetap berjalan penuh secara offline; masuk hanya untuk cadangan cloud.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AppTheme.colors.onSurfaceVariant
                            )
                        }

                        if (uiState.hasAccountMismatch) {
                            ReceiptCard(
                                modifier = Modifier.fillMaxWidth(),
                                containerColor = AppTheme.colors.warningContainer,
                                borderStroke = BorderStroke(1.5.dp, AppTheme.colors.warning)
                            ) {
                                Text(
                                    text = "Akun Google berbeda dari backup sebelumnya",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = AppTheme.colors.warning,
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .testTag("account_mismatch_banner")
                                )
                            }
                        }

                        Text(
                            text = uiState.latestAckedAtMillis?.let {
                                "Terakhir backup: ${formatDateTimeShort(it)}"
                            } ?: "Terakhir backup: Belum pernah",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppTheme.colors.onSurface,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("last_backup_text")
                        )

                        ReceiptCard(
                            modifier = Modifier.fillMaxWidth(),
                            containerColor = if (uiState.dirtyDayCount > 0) AppTheme.colors.warningContainer else AppTheme.colors.background,
                            borderStroke = BorderStroke(1.dp, AppTheme.colors.onSurface)
                        ) {
                            Text(
                                text = if (uiState.dirtyDayCount > 0) {
                                    "Menunggu diunggah: ${uiState.dirtyDayCount} hari"
                                } else {
                                    "Menunggu diunggah: 0 hari (semua tercatat sudah dibackup)"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (uiState.dirtyDayCount > 0) AppTheme.colors.warning else AppTheme.colors.onSurface,
                                modifier = Modifier
                                    .padding(10.dp)
                                    .testTag("dirty_days_count_text")
                            )
                        }

                        if (!uiState.isSignedIn) {
                            PrimaryThumbButton(
                                text = "Masuk dengan Google",
                                enabled = !uiState.isBusy,
                                onClick = { viewModel.signInWithGoogle(context) },
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "connect_google_button"
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                PrimaryThumbButton(
                                    text = "Backup sekarang",
                                    enabled = !uiState.isBusy,
                                    onClick = { viewModel.backupNow(forceOverwrite = false) },
                                    modifier = Modifier.weight(1f),
                                    testTag = "backup_now_button"
                                )
                                SecondaryInkButton(
                                    text = "Keluar",
                                    enabled = !uiState.isBusy,
                                    contentColor = AppTheme.colors.danger,
                                    onClick = viewModel::signOut,
                                    modifier = Modifier.weight(0.45f),
                                    testTag = "disconnect_google_button"
                                )
                            }
                        }
                    }
                }
            }

            // Status / Error Banner
            uiState.statusMessage?.let { msg ->
                item(key = "status_msg") {
                    ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyLarge,
                            color = AppTheme.colors.onSurface,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
            uiState.errorMessage?.let { err ->
                item(key = "error_msg") {
                    ReceiptCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = AppTheme.colors.dangerContainer,
                        borderStroke = BorderStroke(1.5.dp, AppTheme.colors.danger)
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodyLarge,
                            color = AppTheme.colors.danger,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // Restore from Cloud card
            item(key = "restore_cloud") {
                ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.CloudDownload, contentDescription = null, tint = AppTheme.colors.onSurface)
                            Text("Pulihkan Data dari Cloud", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = "Mengunduh menu, pengaturan, QRIS, dan seluruh riwayat hari usaha ke HP ini. Data lokal akan diganti sepenuhnya dalam satu transaksi aman.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppTheme.colors.onSurfaceVariant
                        )
                        SecondaryInkButton(
                            text = "Pulihkan dari cloud",
                            enabled = !uiState.isBusy && uiState.isSignedIn,
                            onClick = viewModel::requestRestoreFromCloud,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "restore_from_cloud_button"
                        )
                    }
                }
            }

            // Diagnostics card (local only, never backed up)
            item(key = "diagnostics") {
                ReceiptCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderStroke = BorderStroke(1.5.dp, AppTheme.colors.onSurface)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.BugReport, contentDescription = null, tint = AppTheme.colors.onSurface)
                            Text("Diagnosa", style = MaterialTheme.typography.titleMedium)
                        }

                        Text(
                            text = buildString {
                                appendLine("Status login: ${if (uiState.isSignedIn) "Masuk" else "Perlu login"}")
                                appendLine("Email Google: ${uiState.settings.googleAccountEmail ?: "-"}")
                                append("UID: ${BackupDiagnosticsStore.shortenUid(uiState.currentUid)}")
                                uiState.settings.lastBackupUid?.let { lastUid ->
                                    append("\nUID backup terakhir: ${BackupDiagnosticsStore.shortenUid(lastUid)}")
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppTheme.colors.onSurface,
                            modifier = Modifier.testTag("diagnostics_summary_text")
                        )

                        uiState.pingResult?.let { pingMsg ->
                            val isErr = pingMsg.startsWith("GAGAL")
                            ReceiptCard(
                                modifier = Modifier.fillMaxWidth(),
                                containerColor = if (isErr) AppTheme.colors.dangerContainer else AppTheme.colors.background,
                                borderStroke = BorderStroke(1.dp, if (isErr) AppTheme.colors.danger else AppTheme.colors.success)
                            ) {
                                Text(
                                    text = pingMsg,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isErr) AppTheme.colors.danger else AppTheme.colors.success,
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .testTag("diagnostic_ping_result_text")
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SecondaryInkButton(
                                text = if (uiState.isPinging) "Menguji..." else "Uji tulis",
                                enabled = !uiState.isPinging && !uiState.isBusy,
                                onClick = viewModel::runDiagnosticPing,
                                modifier = Modifier.weight(1f),
                                testTag = "diagnostic_ping_button"
                            )
                            SecondaryInkButton(
                                text = "Salin diagnosa",
                                onClick = {
                                    val text = viewModel.buildDiagnosticsClipboardText()
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Diagnosa Backup Nescaffee", text))
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Diagnosa disalin", duration = SnackbarDuration.Short)
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                testTag = "diagnostic_copy_button"
                            )
                        }

                        TextButton(
                            onClick = { showDiagHistory = !showDiagHistory },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("diagnostic_toggle_history_button")
                        ) {
                            Text(
                                text = if (showDiagHistory) {
                                    "Sembunyikan riwayat (${uiState.diagnosticEntries.size}/20)"
                                } else {
                                    "Tampilkan riwayat (${uiState.diagnosticEntries.size}/20)"
                                },
                                color = AppTheme.colors.onSurface,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (showDiagHistory) {
                            if (uiState.diagnosticEntries.isEmpty()) {
                                Text(
                                    text = "Belum ada percobaan backup tercatat.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppTheme.colors.onSurfaceVariant
                                )
                            } else {
                                uiState.diagnosticEntries.forEachIndexed { idx, entry ->
                                    if (idx > 0) {
                                        HorizontalDivider(color = AppTheme.colors.onSurfaceVariant.copy(alpha = 0.25f))
                                    }
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = "${BackupDiagnosticsStore.formatTimeShort(entry.timestampMillis)} • ${entry.operation} • ${if (entry.success) "OK" else entry.code}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (entry.success) AppTheme.colors.success else AppTheme.colors.danger
                                        )
                                        Text(
                                            text = entry.path,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AppTheme.colors.onSurface
                                        )
                                        Text(
                                            text = entry.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AppTheme.colors.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "pemeriksaan_data_card") {
                ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Pemeriksaan data (Baca-saja)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = AppTheme.colors.onSurface
                        )
                        Text(
                            text = "Periksa integritas SQLite, relasi tabel, total pesanan, stok, dan transfer kas tanpa mengubah data.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppTheme.colors.onSurfaceVariant
                        )
                        SecondaryInkButton(
                            text = "Jalankan pemeriksaan data",
                            onClick = onOpenPemeriksaanData,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "backup_open_pemeriksaan_data_button"
                        )
                    }
                }
            }

            item(key = "bottom_spacer") { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}
