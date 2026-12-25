package com.example.ui.shell

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.ImportExport
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.AppSettings
import com.example.data.reminder.ReminderType
import com.example.ui.components.AppBadge
import com.example.ui.components.AppButton
import com.example.ui.components.AppButtonVariant
import com.example.ui.components.AppCard
import com.example.ui.components.AppListItem
import com.example.ui.components.AppTopBar
import com.example.ui.kasir.KasirWarningItem
import com.example.ui.navigation.AppRoute
import com.example.ui.theme.AppTheme

@Immutable
data class ReadinessItem(
    val id: String,
    val label: String,
    val done: Boolean,
    val actionLabel: String,
    val target: AppRoute
)

@Immutable
data class ReadinessSummary(
    val percent: Int,
    val doneCount: Int,
    val totalCount: Int,
    val items: List<ReadinessItem>
) {
    val pendingItems: List<ReadinessItem> get() = items.filterNot { it.done }
}

object ReadinessCalculator {
    fun evaluate(settings: AppSettings, listenerConnected: Boolean): ReadinessSummary {
        val anyReminderEnabled = ReminderType.entries.any { settings.reminders.configFor(it).enabled }
        val items = listOf(
            ReadinessItem(
                id = "booth_name",
                label = "Nama toko sudah diatur",
                done = settings.boothName.isNotBlank(),
                actionLabel = "Atur toko",
                target = AppRoute.Toko
            ),
            ReadinessItem(
                id = "qris_setup",
                label = "QRIS belum dikonfigurasi",
                done = !settings.qrisPayload.isNullOrBlank() || !settings.qrisImagePath.isNullOrBlank(),
                actionLabel = "Atur QRIS",
                target = AppRoute.PembayaranQris
            ),
            ReadinessItem(
                id = "backup_account",
                label = "Akun backup cloud belum terhubung",
                done = !settings.googleAccountEmail.isNullOrBlank(),
                actionLabel = "Hubungkan",
                target = AppRoute.Backup
            ),
            ReadinessItem(
                id = "backup_run",
                label = "Backup cloud belum pernah berhasil",
                done = settings.lastBackupAtMillis != null,
                actionLabel = "Backup",
                target = AppRoute.Backup
            ),
            ReadinessItem(
                id = "local_snapshot",
                label = "Folder salinan lokal belum dipilih",
                done = !settings.snapshotFolderUri.isNullOrBlank(),
                actionLabel = "Pilih",
                target = AppRoute.SalinanLokal
            ),
            ReadinessItem(
                id = "reminders",
                label = "Pengingat harian belum diaktifkan",
                done = anyReminderEnabled,
                actionLabel = "Atur",
                target = AppRoute.Pengingat
            ),
            ReadinessItem(
                id = "qris_listener",
                label = "Pendengar notifikasi Suara QRIS belum tersambung",
                done = !settings.qrisSoundEnabled || listenerConnected,
                actionLabel = "Periksa",
                target = AppRoute.SuaraQris
            )
        )
        val doneCount = items.count { it.done }
        val percent = if (items.isEmpty()) 100 else (doneCount * 100) / items.size
        return ReadinessSummary(
            percent = percent,
            doneCount = doneCount,
            totalCount = items.size,
            items = items
        )
    }
}

@Composable
fun PengaturanHubScreen(
    settings: AppSettings,
    warnings: List<KasirWarningItem>,
    onOpenWarnings: () -> Unit,
    onNavigate: (AppRoute) -> Unit,
    isListenerConnected: Boolean = false,
    isPanelSettled: Boolean = true,
    headerTrailingSpace: androidx.compose.ui.unit.Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val listState = rememberLazyListState()
    val collapseFraction by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / 120f).coerceIn(0f, 1f)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        AppTopBar(
            title = "Pengaturan",
            collapseFraction = collapseFraction,
            actions = {
                if (headerTrailingSpace > 0.dp) {
                    androidx.compose.foundation.layout.Spacer(
                        androidx.compose.ui.Modifier.width(headerTrailingSpace)
                    )
                }
            }
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = spacing.screenPadding,
                end = spacing.screenPadding,
                top = spacing.sm,
                bottom = 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.lg)
        ) {
            if (warnings.isNotEmpty()) {
                item(key = "warnings_banner") {
                    WarningsBannerRow(
                        warnings = warnings,
                        onClick = onOpenWarnings
                    )
                }
            }

            item(key = "kesiapan_card", contentType = "readiness_card") {
                val cachedSummary by androidx.compose.runtime.produceState<ReadinessSummary?>(
                    initialValue = null,
                    key1 = settings,
                    key2 = isListenerConnected,
                    key3 = isPanelSettled
                ) {
                    if (isPanelSettled || value == null) {
                        if (!isPanelSettled) return@produceState
                        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                            ReadinessCalculator.evaluate(settings, isListenerConnected)
                        }
                    }
                }
                val summary = cachedSummary
                if (summary != null) {
                    KesiapanCard(
                        summary = summary,
                        onAction = onNavigate
                    )
                }
            }

            item(key = "group_umum") {
                SettingsGroup(title = "Umum") {
                    SettingsRow(
                        icon = Icons.Outlined.Storefront,
                        title = "Toko",
                        subtitle = "${settings.boothName} · Ganti hari jam ${settings.cutoffHour.toString().padStart(2, '0')}:00",
                        onClick = { onNavigate(AppRoute.Toko) },
                        testTag = "settings_row_toko"
                    )
                    GroupDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Palette,
                        title = "Tampilan",
                        subtitle = "${settings.appearance.style.label} · ${settings.appearance.colorMode.label}",
                        onClick = { onNavigate(AppRoute.Tampilan) },
                        testTag = "settings_row_tampilan"
                    )
                    GroupDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Tune,
                        title = "Fitur",
                        subtitle = "Aktifkan atau matikan modul opsional",
                        onClick = { onNavigate(AppRoute.Fitur) },
                        testTag = "settings_row_fitur"
                    )
                }
            }

            item(key = "group_pembayaran") {
                SettingsGroup(title = "Pembayaran") {
                    SettingsRow(
                        icon = Icons.Outlined.QrCode2,
                        title = "Pembayaran",
                        subtitle = "QRIS ${if (settings.qrisMode == "DINAMIS") "Dinamis" else "Statis"}",
                        onClick = { onNavigate(AppRoute.PembayaranQris) },
                        testTag = "settings_row_pembayaran"
                    )
                    if (settings.qrisSoundEnabled) {
                        GroupDivider()
                        SettingsRow(
                            icon = Icons.Outlined.RecordVoiceOver,
                            title = "Suara QRIS",
                            subtitle = "Deteksi notifikasi, rekonsiliasi & paket suara",
                            onClick = { onNavigate(AppRoute.SuaraQris) },
                            testTag = "settings_row_suara_qris"
                        )
                    }
                }
            }

            item(key = "group_data") {
                SettingsGroup(title = "Backup & Notifikasi") {
                    SettingsRow(
                        icon = Icons.Outlined.CloudDone,
                        title = "Backup & Pulihkan",
                        subtitle = settings.googleAccountEmail ?: "Belum masuk akun Google",
                        onClick = { onNavigate(AppRoute.Backup) },
                        testTag = "settings_row_backup"
                    )
                    GroupDivider()
                    SettingsRow(
                        icon = Icons.Outlined.FolderZip,
                        title = "Salinan lokal",
                        subtitle = if (settings.snapshotFolderUri != null) "Folder lokal aktif" else "Belum pilih folder",
                        onClick = { onNavigate(AppRoute.SalinanLokal) },
                        testTag = "settings_row_salinan_lokal"
                    )
                    GroupDivider()
                    SettingsRow(
                        icon = Icons.Outlined.NotificationsActive,
                        title = "Pengingat",
                        subtitle = "Jadwal buka/tutup kasir, backup & mingguan",
                        onClick = { onNavigate(AppRoute.Pengingat) },
                        testTag = "settings_row_pengingat"
                    )
                    GroupDivider()
                    SettingsRow(
                        icon = Icons.Outlined.ImportExport,
                        title = "Data",
                        subtitle = "Ekspor & impor berkas JSON",
                        onClick = { onNavigate(AppRoute.Data) },
                        testTag = "settings_row_data"
                    )
                }
            }

            item(key = "group_lainnya") {
                SettingsGroup(title = "Informasi") {
                    SettingsRow(
                        icon = Icons.Outlined.MoreHoriz,
                        title = "Lainnya",
                        subtitle = "Alat & pengaturan tambahan",
                        onClick = { onNavigate(AppRoute.Lainnya) },
                        testTag = "settings_row_lainnya"
                    )
                    GroupDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Info,
                        title = "Apa yang berubah",
                        subtitle = "Panduan lokasi fitur di tampilan baru",
                        onClick = { onNavigate(AppRoute.ApaYangBerubah) },
                        testTag = "settings_row_apa_yang_berubah"
                    )
                    GroupDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Coffee,
                        title = "Tentang",
                        subtitle = "Versi aplikasi, skema data & lisensi",
                        onClick = { onNavigate(AppRoute.Tentang) },
                        testTag = "settings_row_tentang"
                    )
                }
            }

            item { Spacer(Modifier.height(spacing.md)) }
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable () -> Unit
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurfaceVariant,
            modifier = Modifier
                .padding(horizontal = spacing.sm)
                .semantics { heading() }
        )
        AppCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    val colors = AppTheme.colors
    AppListItem(
        title = title,
        subtitle = subtitle,
        leading = {
            androidx.compose.material3.Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.primary
            )
        },
        trailing = {
            androidx.compose.material3.Icon(
                imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = "Buka $title",
                tint = colors.onSurfaceVariant
            )
        },
        onClick = onClick,
        modifier = Modifier.testTag(testTag)
    )
}

@Composable
private fun GroupDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 52.dp)
            .height(AppTheme.borders.hairlineWidth)
            .background(AppTheme.colors.outlineVariant)
    )
}

@Composable
private fun KesiapanCard(
    summary: ReadinessSummary,
    onAction: (AppRoute) -> Unit
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val complete = summary.pendingItems.isEmpty()

    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_kesiapan_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Kesiapan toko",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    modifier = Modifier.semantics { heading() }
                )
                AppBadge(
                    text = if (complete) "Siap · 100%" else "${summary.percent}%",
                    containerColor = if (complete) colors.successContainer else colors.primaryContainer,
                    contentColor = if (complete) colors.success else colors.onPrimaryContainer
                )
            }
            LinearProgressIndicator(
                progress = { summary.percent / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = if (complete) colors.success else colors.primary,
                trackColor = colors.surfaceAlt
            )
            if (complete) {
                Text(
                    text = "Semua langkah kesiapan utama telah selesai (${summary.doneCount}/${summary.totalCount}).",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            } else {
                Text(
                    text = "${summary.doneCount} dari ${summary.totalCount} langkah selesai. Lengkapi agar data dan pembayaran lebih aman:",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
                summary.pendingItems.take(3).forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "• ${item.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        AppButton(
                            text = item.actionLabel,
                            onClick = { onAction(item.target) },
                            variant = AppButtonVariant.TEXT,
                            minHeight = 48.dp,
                            testTag = "kesiapan_action_${item.id}"
                        )
                    }
                }
            }
        }
    }
}

