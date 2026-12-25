package com.example.ui.pengaturan

import com.example.ui.theme.AppTheme
import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.data.reminder.ReminderConfig
import com.example.data.reminder.ReminderLogic
import com.example.data.reminder.ReminderScheduler
import com.example.data.reminder.ReminderType
import com.example.ui.components.InkFilterChip
import com.example.ui.components.AppTopBar
import com.example.ui.components.PrimaryThumbButton
import com.example.ui.components.ReceiptCard
import com.example.ui.components.SecondaryInkButton
import kotlinx.coroutines.launch

@Composable
fun PengingatScreen(
    settingsRepository: SettingsRepository,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by settingsRepository.settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())

    var hasPermission by remember {
        mutableStateOf(ReminderScheduler.hasNotificationPermission(context))
    }
    var editingTimeType by remember { mutableStateOf<ReminderType?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        scope.launch {
            snackbarHostState.showSnackbar(
                if (granted) "Izin notifikasi diberikan" else "Izin notifikasi ditolak",
                duration = SnackbarDuration.Short
            )
        }
    }

    editingTimeType?.let { type ->
        val currentCfg = settings.reminders.configFor(type)
        ReminderTimePickerDialog(
            title = "Jam Pengingat • ${type.label}",
            initialHour = currentCfg.hour,
            initialMinute = currentCfg.minute,
            onSave = { h, m ->
                val updated = currentCfg.copy(hour = h, minute = m).normalized()
                scope.launch {
                    settingsRepository.setReminderConfig(type, updated)
                    val applicable = ReminderLogic.isApplicable(type, settings.kasEnabled, settings.stockEnabled)
                    if (updated.enabled && applicable) {
                        ReminderScheduler.schedule(context, type, updated)
                    } else {
                        ReminderScheduler.cancel(context, type)
                    }
                    snackbarHostState.showSnackbar(
                        "Jam ${type.label} diatur ke ${updated.formattedTime()}",
                        duration = SnackbarDuration.Short
                    )
                }
                editingTimeType = null
            },
            onDismiss = { editingTimeType = null }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
    ) {
        AppTopBar(
            title = "Pengingat Lokal",
            collapseFraction = 1f,
            navigationIcon = {
                IconButton(onClick = onBack, modifier = Modifier.testTag("pengingat_back_button")) {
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPermission) {
                item(key = "permission_banner") {
                    ReceiptCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = AppTheme.colors.warningContainer,
                        borderStroke = BorderStroke(2.dp, AppTheme.colors.warning)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Izin notifikasi belum aktif",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = AppTheme.colors.warning
                            )
                            Text(
                                text = "Di Android 13+, izinkan notifikasi agar pengingat dapat tampil.",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppTheme.colors.onSurface
                            )
                            PrimaryThumbButton(
                                text = "Izinkan notifikasi",
                                minHeight = 48.dp,
                                onClick = {
                                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                },
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "pengingat_request_permission_button"
                            )
                        }
                    }
                }
            }

            item(key = "quick_actions") {
                ReceiptCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Pengingat berjalan sepenuhnya offline menggunakan jadwal fleksibel (tanpa alarm presisi detik).",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppTheme.colors.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PrimaryThumbButton(
                                text = "Aktifkan yang disarankan",
                                minHeight = 48.dp,
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPermission) {
                                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    scope.launch {
                                        val recommended = settings.reminders.recommendedDefaults(
                                            kasEnabled = settings.kasEnabled,
                                            stockEnabled = settings.stockEnabled
                                        )
                                        settingsRepository.setReminderSettings(recommended)
                                        val updatedSettings = settings.copy(reminders = recommended)
                                        ReminderScheduler.rescheduleAll(context, updatedSettings)
                                        snackbarHostState.showSnackbar(
                                            "Pengingat yang disarankan diaktifkan",
                                            duration = SnackbarDuration.Short
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                testTag = "pengingat_enable_recommended_button"
                            )
                        }
                        SecondaryInkButton(
                            text = "Kirim notifikasi uji",
                            minHeight = 48.dp,
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPermission) {
                                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    val sent = ReminderScheduler.postTestNotification(context)
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            if (sent) "Notifikasi uji dikirim" else "Tidak dapat mengirim notifikasi (periksa izin)",
                                            duration = SnackbarDuration.Short
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "pengingat_send_test_button"
                        )
                    }
                }
            }

            items(ReminderType.entries, key = { it.key }) { type ->
                val cfg = settings.reminders.configFor(type)
                val applicable = ReminderLogic.isApplicable(type, settings.kasEnabled, settings.stockEnabled)
                ReminderItemCard(
                    type = type,
                    config = cfg,
                    applicable = applicable,
                    onToggle = { enabled ->
                        if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPermission) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        scope.launch {
                            val updated = cfg.copy(enabled = enabled)
                            settingsRepository.setReminderConfig(type, updated)
                            if (enabled && applicable) {
                                ReminderScheduler.schedule(context, type, updated)
                            } else {
                                ReminderScheduler.cancel(context, type)
                            }
                        }
                    },
                    onPickTime = { editingTimeType = type },
                    onPickDayOfWeek = { dow ->
                        scope.launch {
                            val updated = cfg.copy(dayOfWeek = dow).normalized()
                            settingsRepository.setReminderConfig(type, updated)
                            if (updated.enabled && applicable) {
                                ReminderScheduler.schedule(context, type, updated)
                            } else {
                                ReminderScheduler.cancel(context, type)
                            }
                        }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderItemCard(
    type: ReminderType,
    config: ReminderConfig,
    applicable: Boolean,
    onToggle: (Boolean) -> Unit,
    onPickTime: () -> Unit,
    onPickDayOfWeek: (Int) -> Unit = {}
) {
    ReceiptCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = type.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = AppTheme.colors.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = type.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.onSurfaceVariant
                    )
                }
                Switch(
                    checked = config.enabled && applicable,
                    enabled = applicable,
                    onCheckedChange = onToggle,
                    modifier = Modifier.testTag("toggle_reminder_${type.key}")
                )
            }

            if (!applicable) {
                val neededFeature = if (type.requiresKas) "Kas & saldo" else "Stok bahan"
                Text(
                    text = "Aktifkan fitur $neededFeature untuk menggunakan pengingat ini.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.warning
                )
            } else {
                if (type.isWeekly) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ReminderLogic.WEEKDAYS_ORDERED.forEach { dow ->
                            InkFilterChip(
                                label = ReminderLogic.weekdayLabel(dow),
                                selected = config.dayOfWeek == dow,
                                onClick = { onPickDayOfWeek(dow) }
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when {
                            !config.enabled -> "Nonaktif"
                            type.isWeekly -> "Aktif setiap ${config.formattedDayOfWeek()}"
                            else -> "Aktif setiap hari"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (config.enabled) AppTheme.colors.success else AppTheme.colors.onSurfaceVariant,
                        fontWeight = if (config.enabled) FontWeight.Bold else FontWeight.Normal
                    )
                    SecondaryInkButton(
                        text = "Jam: ${config.formattedTime()}",
                        minHeight = 48.dp,
                        onClick = onPickTime,
                        testTag = "time_reminder_${type.key}"
                    )
                }
            }
        }
    }
}

@Composable
private fun ReminderTimePickerDialog(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    onSave: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    var hour by remember { mutableIntStateOf(initialHour.coerceIn(0, 23)) }
    var minute by remember { mutableIntStateOf(initialMinute.coerceIn(0, 59)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}",
                    style = MaterialTheme.typography.headlineLarge,
                    color = AppTheme.colors.onSurface,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Jam", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryInkButton(
                            text = "-",
                            minHeight = 48.dp,
                            onClick = { hour = (hour + 23) % 24 }
                        )
                        SecondaryInkButton(
                            text = "+",
                            minHeight = 48.dp,
                            onClick = { hour = (hour + 1) % 24 }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Menit", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryInkButton(
                            text = "-15",
                            minHeight = 48.dp,
                            onClick = { minute = (minute + 45) % 60 }
                        )
                        SecondaryInkButton(
                            text = "+15",
                            minHeight = 48.dp,
                            onClick = { minute = (minute + 15) % 60 }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(hour, minute) }) {
                Text("Simpan", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}
