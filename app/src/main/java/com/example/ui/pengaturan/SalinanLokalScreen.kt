package com.example.ui.pengaturan

import com.example.ui.theme.AppTheme
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import com.example.data.local.AppSettings
import com.example.data.local.SettingsRepository
import com.example.data.snapshot.SnapshotEntryInfo
import com.example.data.snapshot.SnapshotHelpers
import com.example.data.snapshot.SnapshotManager
import com.example.data.snapshot.SnapshotRestorePreview
import com.example.data.snapshot.SnapshotType
import com.example.ui.components.AppTopBar
import com.example.ui.components.PrimaryThumbButton
import com.example.ui.components.ReceiptCard
import com.example.ui.components.SecondaryInkButton
import com.example.util.formatDateTimeShort
import kotlinx.coroutines.launch

private sealed interface PendingRestoreTarget {
    data class FromEntry(val entry: SnapshotEntryInfo, val preview: SnapshotRestorePreview) : PendingRestoreTarget
    data class FromUri(val uri: Uri, val preview: SnapshotRestorePreview) : PendingRestoreTarget
}

@Composable
fun SalinanLokalScreen(
    snapshotManager: SnapshotManager,
    settingsRepository: SettingsRepository,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by settingsRepository.settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())

    var snapshots by remember { mutableStateOf<List<SnapshotEntryInfo>>(emptyList()) }
    var isLoadingList by remember { mutableStateOf(true) }
    var isWorking by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<PendingRestoreTarget?>(null) }
    var errorDialogMessage by remember { mutableStateOf<String?>(null) }

    suspend fun refreshList() {
        isLoadingList = true
        snapshots = snapshotManager.listSnapshots()
        isLoadingList = false
    }

    LaunchedEffect(settings.snapshotFolderUri) {
        refreshList()
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    context.contentResolver.takePersistableUriPermission(uri, flags)
                    settingsRepository.setSnapshotFolderUri(uri.toString())
                    snackbarHostState.showSnackbar(
                        "Folder salinan lokal dipilih",
                        duration = SnackbarDuration.Short
                    )
                    refreshList()
                } catch (e: Exception) {
                    errorDialogMessage = "Gagal menyimpan izin folder: ${e.message ?: "kesalahan tidak dikenal"}"
                }
            }
        }
    }

    val zipPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isWorking = true
                val res = snapshotManager.inspectUriForRestore(uri)
                isWorking = false
                res.onSuccess { preview ->
                    pendingRestore = PendingRestoreTarget.FromUri(uri, preview)
                }.onFailure { err ->
                    errorDialogMessage = err.message ?: "File ZIP tidak valid untuk dipulihkan."
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
    ) {
        AppTopBar(
            title = "Salinan Lokal",
            collapseFraction = 1f,
            navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("salinan_lokal_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Kembali",
                        tint = AppTheme.colors.onSurface
                    )
                }
            },
            actions = {
                if (isWorking) {
                    CircularProgressIndicator(
                        color = AppTheme.colors.primary,
                        strokeWidth = 3.dp,
                        modifier = Modifier.padding(end = 12.dp)
                    )
                }
            }
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { Spacer(modifier = Modifier.height(4.dp)) }

            // Folder status card
            item {
                val folderUri = settings.snapshotFolderUri
                val folderValid = remember(folderUri) {
                    !folderUri.isNullOrBlank() && snapshotManager.hasValidTreePermission(Uri.parse(folderUri))
                }
                val folderDisplay = remember(folderUri) {
                    snapshotManager.resolveFolderDisplayName(folderUri)
                }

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
                                imageVector = Icons.Outlined.FolderOpen,
                                contentDescription = null,
                                tint = AppTheme.colors.primary
                            )
                            Text("Folder Salinan Luar", style = MaterialTheme.typography.titleMedium)
                        }

                        if (!folderValid) {
                            Surface(
                                shape = AppTheme.shapes.card,
                                color = AppTheme.colors.warningContainer,
                                border = BorderStroke(1.5.dp, AppTheme.colors.onSurface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.WarningAmber,
                                        contentDescription = "Peringatan folder",
                                        tint = AppTheme.colors.warning
                                    )
                                    Text(
                                        text = "Salinan hilang jika aplikasi dihapus; pilih folder",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = AppTheme.colors.warning
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "Folder aktif: ${folderDisplay ?: folderUri}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = AppTheme.colors.onSurface
                            )
                        }

                        SecondaryInkButton(
                            text = if (folderValid) "Ganti folder" else "Pilih folder",
                            onClick = { folderPicker.launch(null) },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "salinan_pilih_folder_button"
                        )
                    }
                }
            }

            // Status & quick actions
            item {
                ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SaveAlt,
                                contentDescription = null,
                                tint = AppTheme.colors.onSurface
                            )
                            Text("Status & Aksi", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = settings.lastSnapshotAtMillis?.let {
                                "Terakhir berhasil: ${formatDateTimeShort(it)}"
                            } ?: "Belum ada salinan lokal dibuat",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppTheme.colors.onSurface
                        )
                        settings.lastSnapshotStatus?.takeIf { it.isNotBlank() }?.let { status ->
                            Text(
                                text = status,
                                style = MaterialTheme.typography.bodySmall,
                                color = AppTheme.colors.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "Retensi otomatis: simpan 7 harian, 3 pra-migrasi, 3 manual, dan 2 sebelum pulih. Salinan lokal tidak pernah diunggah ke cloud.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppTheme.colors.onSurfaceVariant
                        )
                        PrimaryThumbButton(
                            text = if (isWorking) "Memproses..." else "Buat salinan sekarang",
                            enabled = !isWorking,
                            onClick = {
                                scope.launch {
                                    isWorking = true
                                    val res = snapshotManager.createSnapshot(SnapshotType.MANUAL)
                                    isWorking = false
                                    res.onSuccess { entry ->
                                        snackbarHostState.showSnackbar(
                                            "Salinan dibuat: ${entry.fileName}",
                                            duration = SnackbarDuration.Short
                                        )
                                        refreshList()
                                    }.onFailure { err ->
                                        errorDialogMessage = err.message ?: "Gagal membuat salinan."
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "salinan_buat_sekarang_button"
                        )
                        SecondaryInkButton(
                            text = "Pulihkan (Pilih file ZIP)",
                            enabled = !isWorking,
                            onClick = {
                                zipPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                            },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "salinan_pilih_zip_button"
                        )
                    }
                }
            }

            // Snapshot list heading
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = null,
                        tint = AppTheme.colors.onSurface
                    )
                    Text(
                        text = "Daftar Salinan (${snapshots.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = AppTheme.colors.onSurface
                    )
                }
            }

            if (isLoadingList) {
                item {
                    Text(
                        text = "Memuat daftar salinan...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppTheme.colors.onSurfaceVariant
                    )
                }
            } else if (snapshots.isEmpty()) {
                item {
                    ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Belum ada file salinan lokal. Tekan \"Buat salinan sekarang\" untuk membuat salinan pertama.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppTheme.colors.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else {
                items(snapshots, key = { "${it.source.name}:${it.id}" }) { entry ->
                    SnapshotListRow(
                        entry = entry,
                        enabled = !isWorking,
                        onRestoreClick = {
                            scope.launch {
                                isWorking = true
                                val res = snapshotManager.inspectEntryForRestore(entry)
                                isWorking = false
                                res.onSuccess { preview ->
                                    pendingRestore = PendingRestoreTarget.FromEntry(entry, preview)
                                }.onFailure { err ->
                                    errorDialogMessage = err.message ?: "Salinan tidak dapat dipulihkan."
                                }
                            }
                        }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }

    pendingRestore?.let { target ->
        val preview = when (target) {
            is PendingRestoreTarget.FromEntry -> target.preview
            is PendingRestoreTarget.FromUri -> target.preview
        }
        val orderCount = preview.manifest.rowCounts["orders"] ?: 0
        val menuCount = preview.manifest.rowCounts["menu_items"] ?: 0

        AlertDialog(
            onDismissRequest = { if (!isWorking) pendingRestore = null },
            containerColor = AppTheme.colors.background,
            title = { Text("Konfirmasi Pulihkan", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = AppTheme.shapes.card,
                        color = AppTheme.colors.dangerContainer,
                        border = BorderStroke(1.5.dp, AppTheme.colors.danger),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Data di HP ini akan diganti dengan isi salinan ini. Aplikasi akan membuat salinan pengaman otomatis terlebih dahulu lalu dimulai ulang.",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = AppTheme.colors.danger,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Text("File: ${preview.fileName}", style = MaterialTheme.typography.bodySmall)
                    Text("Sumber: ${preview.sourceLabel}", style = MaterialTheme.typography.bodySmall)
                    Text(
                        "Dibuat: ${formatDateTimeShort(preview.manifest.createdAtMillis)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Versi: app ${preview.manifest.appVersion} • skema v${preview.manifest.schemaVersion}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Isi: $orderCount pesanan, $menuCount menu • ${SnapshotHelpers.formatFileSize(preview.sizeBytes)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !isWorking,
                    onClick = {
                        scope.launch {
                            isWorking = true
                            val res = when (target) {
                                is PendingRestoreTarget.FromEntry -> snapshotManager.restoreFromEntry(target.entry)
                                is PendingRestoreTarget.FromUri -> snapshotManager.restoreFromUri(target.uri)
                            }
                            isWorking = false
                            pendingRestore = null
                            res.onFailure { err ->
                                errorDialogMessage = err.message ?: "Gagal memulihkan salinan."
                            }
                        }
                    },
                    modifier = Modifier.testTag("salinan_confirm_restore_button")
                ) {
                    Text("Pulihkan", color = AppTheme.colors.danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isWorking,
                    onClick = { pendingRestore = null }
                ) {
                    Text("Batal")
                }
            }
        )
    }

    errorDialogMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { errorDialogMessage = null },
            containerColor = AppTheme.colors.background,
            title = { Text("Salinan Lokal", fontWeight = FontWeight.Bold) },
            text = { Text(msg, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = { errorDialogMessage = null }) {
                    Text("Tutup", fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun SnapshotListRow(
    entry: SnapshotEntryInfo,
    enabled: Boolean,
    onRestoreClick: () -> Unit
) {
    ReceiptCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = entry.type?.label ?: "ZIP eksternal",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = AppTheme.colors.primary
                )
                Text(
                    text = formatDateTimeShort(entry.createdAtMillis),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = AppTheme.colors.onSurface
                )
                Text(
                    text = "${SnapshotHelpers.formatFileSize(entry.sizeBytes)} • ${entry.source.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant
                )
            }
            SecondaryInkButton(
                text = "Pulihkan",
                enabled = enabled,
                minHeight = 48.dp,
                onClick = onRestoreClick,
                testTag = "salinan_restore_item_button"
            )
        }
    }
}
