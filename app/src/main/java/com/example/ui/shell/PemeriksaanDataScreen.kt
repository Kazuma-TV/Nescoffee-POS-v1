package com.example.ui.shell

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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.diagnostics.DataCheckReport
import com.example.data.diagnostics.DataCheckStatus
import com.example.data.diagnostics.DataIntegrityChecker
import com.example.data.local.AppDatabase
import com.example.ui.components.AppBadge
import com.example.ui.components.AppButton
import com.example.ui.components.AppButtonVariant
import com.example.ui.components.AppCard
import com.example.ui.components.AppTopBar
import com.example.ui.theme.AppTheme
import com.example.util.formatDateTimeShort
import kotlinx.coroutines.launch

@Composable
fun PemeriksaanDataScreen(
    database: AppDatabase,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var runTrigger by remember { mutableIntStateOf(0) }
    var isRunning by remember { mutableStateOf(true) }
    var report by remember { mutableStateOf<DataCheckReport?>(null) }

    LaunchedEffect(runTrigger) {
        isRunning = true
        report = DataIntegrityChecker.runAll(database)
        isRunning = false
    }

    Column(modifier = modifier.fillMaxSize()) {
        AppTopBar(
            title = "Pemeriksaan data",
            collapseFraction = 1f,
            navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("pemeriksaan_data_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Kembali",
                        tint = colors.onSurface
                    )
                }
            },
            actions = {
                val current = report
                AppButton(
                    text = "Salin hasil",
                    onClick = {
                        if (current != null) {
                            clipboard.setText(AnnotatedString(DataIntegrityChecker.formatReport(current)))
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    "Hasil pemeriksaan disalin",
                                    duration = SnackbarDuration.Short
                                )
                            }
                        }
                    },
                    enabled = current != null && !isRunning,
                    variant = AppButtonVariant.TEXT,
                    minHeight = 48.dp,
                    testTag = "pemeriksaan_data_copy"
                )
            }
        )

        if (isRunning) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = colors.primary,
                trackColor = colors.surfaceAlt
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = spacing.screenPadding,
                end = spacing.screenPadding,
                top = spacing.sm,
                bottom = 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.md)
        ) {
            item(key = "readonly_notice") {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.md),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs)
                    ) {
                        Text(
                            text = "Hanya membaca data",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                            modifier = Modifier.semantics { heading() }
                        )
                        Text(
                            text = "Pemeriksaan ini membuka basis data dalam mode baca-saja dan tidak mengubah transaksi, stok, kas, atau pengaturan.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                        report?.let { r ->
                            Spacer(Modifier.height(spacing.xs))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AppBadge(
                                    text = "${r.okCount} OK",
                                    containerColor = colors.successContainer,
                                    contentColor = colors.success
                                )
                                AppBadge(
                                    text = "${r.warningCount} Peringatan",
                                    containerColor = colors.warningContainer,
                                    contentColor = colors.warning
                                )
                                AppBadge(
                                    text = "${r.errorCount} Masalah",
                                    containerColor = colors.dangerContainer,
                                    contentColor = colors.danger
                                )
                            }
                            Text(
                                text = "Terakhir diperiksa: ${formatDateTimeShort(r.checkedAtMillis)} · Skema v${r.schemaVersion}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(spacing.xs))
                        AppButton(
                            text = if (isRunning) "Memeriksa..." else "Jalankan ulang",
                            onClick = { runTrigger += 1 },
                            enabled = !isRunning,
                            variant = AppButtonVariant.SECONDARY,
                            minHeight = 48.dp,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "pemeriksaan_data_rerun"
                        )
                    }
                }
            }

            val current = report
            if (current != null) {
                items(
                    items = current.results,
                    key = { it.id },
                    contentType = { "check_result" }
                ) { check ->
                    val statusColor = when (check.status) {
                        DataCheckStatus.OK -> colors.success
                        DataCheckStatus.WARNING -> colors.warning
                        DataCheckStatus.ERROR -> colors.danger
                    }
                    val statusBg = when (check.status) {
                        DataCheckStatus.OK -> colors.successContainer
                        DataCheckStatus.WARNING -> colors.warningContainer
                        DataCheckStatus.ERROR -> colors.dangerContainer
                    }
                    val icon = when (check.status) {
                        DataCheckStatus.OK -> Icons.Outlined.CheckCircle
                        DataCheckStatus.WARNING -> Icons.Outlined.WarningAmber
                        DataCheckStatus.ERROR -> Icons.Outlined.ErrorOutline
                    }

                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(spacing.md),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = check.status.label,
                                    tint = statusColor
                                )
                                Text(
                                    text = check.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                AppBadge(
                                    text = check.status.label,
                                    containerColor = statusBg,
                                    contentColor = statusColor
                                )
                            }
                            Text(
                                text = check.summary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface
                            )
                            if (check.detail.isNotBlank()) {
                                Text(
                                    text = check.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item(key = "bottom_spacer") { Spacer(Modifier.height(spacing.md)) }
        }
    }
}
