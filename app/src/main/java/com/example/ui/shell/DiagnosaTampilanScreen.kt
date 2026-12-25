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
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.util.LocalCrashLogger
import com.example.ui.components.AppBadge
import com.example.ui.components.AppButton
import com.example.ui.components.AppButtonVariant
import com.example.ui.components.AppCard
import com.example.ui.components.AppEmptyState
import com.example.ui.components.AppTopBar
import com.example.ui.components.LocalAppOverlayState
import com.example.ui.navigation.AppNavigationController
import com.example.ui.navigation.LayerGuardRegistry
import com.example.ui.theme.AppTheme
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DiagnosaTampilanScreen(
    navController: AppNavigationController,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AppTheme.colors
    val spacing = AppTheme.spacing
    val motion = AppTheme.motion
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    androidx.compose.runtime.DisposableEffect(Unit) {
        LayerGuardRegistry.setDiagnosticsOpen(true)
        onDispose { LayerGuardRegistry.setDiagnosticsOpen(false) }
    }
    val events = LayerGuardRegistry.events
    val composed = LayerGuardRegistry.composedLayers
    val hidden = LayerGuardRegistry.hiddenLayers
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy HH:mm:ss", Locale.forLanguageTag("id-ID")) }
    var crashRefreshKey by remember { mutableIntStateOf(0) }
    val crashLogs = remember(crashRefreshKey) { LocalCrashLogger.listLogs(context) }
    val overlayState = LocalAppOverlayState.current
    var confirmTestCrash by remember { mutableStateOf(false) }

    LaunchedEffect(confirmTestCrash) {
        if (confirmTestCrash && BuildConfig.DEBUG) {
            confirmTestCrash = false
            overlayState.showDialog { dismiss ->
                Text(
                    text = "Uji crash debug?",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Aplikasi akan berhenti paksa untuk menguji pencatatan crash lokal dan banner pemulihan.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = dismiss) { Text("Batal") }
                    TextButton(onClick = {
                        dismiss()
                        LocalCrashLogger.triggerTestCrashIfDebug()
                    }) {
                        Text("Picu crash", color = colors.danger, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    fun buildReportText(): String = buildString {
        appendLine("Diagnosa Tampilan Nescaffee")
        appendLine("Kedalaman stack: ${navController.stackDepth}")
        appendLine("Status transisi: ${navController.phase.name}")
        appendLine("Gaya: ${colors.style.key} | Mode: ${if (colors.isDark) "GELAP" else "TERANG"} | Animasi: ${motion.level.name}")
        appendLine("Lapisan aktif (${composed.size}): ${composed.joinToString(", ")}")
        appendLine("Lapisan tersembunyi state (${hidden.size}): ${hidden.joinToString(", ")}")
        appendLine("Route teratas: ${navController.topEntry.routeId}")
        appendLine("Log anomali (${events.size}):")
        if (events.isEmpty()) {
            appendLine("- Tidak ada anomali")
        } else {
            events.forEach { ev ->
                appendLine(
                    "- ${dateFmt.format(Date(ev.timestampMillis))} | ${ev.reason} | " +
                        "tujuan=${ev.expectedRoute} | tergambar=[${ev.composedRoutes.joinToString(",")}] | " +
                        "${ev.styleKey}/${ev.colorModeKey}/${ev.motionLevelKey}"
                )
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        AppTopBar(
            title = "Diagnosa tampilan",
            collapseFraction = 1f,
            navigationIcon = {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("diagnosa_tampilan_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Kembali",
                        tint = colors.onSurface
                    )
                }
            },
            actions = {
                AppButton(
                    text = "Salin",
                    onClick = {
                        clipboard.setText(AnnotatedString(buildReportText()))
                        scope.launch {
                            snackbarHostState.showSnackbar("Hasil diagnosa disalin", duration = SnackbarDuration.Short)
                        }
                    },
                    variant = AppButtonVariant.TEXT,
                    minHeight = 48.dp,
                    testTag = "diagnosa_tampilan_copy"
                )
            }
        )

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
            item(key = "status_card") {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Status Lapisan Layar",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface
                            )
                            AppBadge(
                                text = if (composed.size <= 1) "Sehat" else "${composed.size} lapis",
                                containerColor = if (composed.size <= 1) colors.successContainer else colors.dangerContainer,
                                contentColor = if (composed.size <= 1) colors.success else colors.danger
                            )
                        }
                        DiagRow("Kedalaman stack", "${navController.stackDepth}")
                        DiagRow("Status transisi", navController.phase.name)
                        DiagRow("Gaya / Mode", "${colors.style.label} · ${if (colors.isDark) "Gelap" else "Terang"}")
                        DiagRow("Animasi", motion.level.name)
                        DiagRow(
                            "Lapisan tergambar (${composed.size})",
                            if (composed.isEmpty()) "-" else composed.joinToString(", ")
                        )
                        if (hidden.isNotEmpty()) {
                            DiagRow(
                                "Disimpan tanpa gambar (${hidden.size})",
                                hidden.joinToString(", ")
                            )
                        }
                    }
                }
            }

            item(key = "copy_action") {
                AppButton(
                    text = "Salin Laporan Diagnosa",
                    onClick = {
                        clipboard.setText(AnnotatedString(buildReportText()))
                        scope.launch {
                            snackbarHostState.showSnackbar("Hasil diagnosa disalin", duration = SnackbarDuration.Short)
                        }
                    },
                    variant = AppButtonVariant.SECONDARY,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "diagnosa_tampilan_copy_full"
                )
            }

            item(key = "log_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Log Lokal (Maks. 50 Kejadian)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    if (events.isNotEmpty()) {
                        AppButton(
                            text = "Bersihkan",
                            onClick = { LayerGuardRegistry.clearEvents() },
                            variant = AppButtonVariant.TEXT,
                            minHeight = 48.dp,
                            testTag = "diagnosa_tampilan_clear"
                        )
                    }
                }
            }

            if (events.isEmpty()) {
                item(key = "empty_log") {
                    AppEmptyState(
                        icon = Icons.Outlined.CheckCircle,
                        message = "Tidak ada tumpang tindih layar tercatat."
                    )
                }
            } else {
                items(
                    items = events,
                    key = { "${it.timestampMillis}_${it.expectedRoute}_${it.reason}" },
                    contentType = { "layer_event" }
                ) { ev ->
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(spacing.md),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = ev.reason,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.danger
                                )
                                Text(
                                    text = dateFmt.format(Date(ev.timestampMillis)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "Tujuan: ${ev.expectedRoute}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurface
                            )
                            Text(
                                text = "Tergambar: ${ev.composedRoutes.joinToString(", ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                            Text(
                                text = "${ev.styleKey} · ${ev.colorModeKey} · ${ev.motionLevelKey}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item(key = "crash_log_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Crash Log Lokal (Maks. 5 Berkas)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    if (crashLogs.isNotEmpty()) {
                        AppButton(
                            text = "Hapus",
                            onClick = {
                                LocalCrashLogger.clearAll(context)
                                crashRefreshKey += 1
                            },
                            variant = AppButtonVariant.TEXT,
                            minHeight = 48.dp,
                            testTag = "diagnosa_crash_clear"
                        )
                    }
                }
            }

            if (crashLogs.isEmpty()) {
                item(key = "crash_log_empty") {
                    Text(
                        text = "Belum ada crash tercatat di perangkat ini.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
            } else {
                items(
                    items = crashLogs,
                    key = { it.fileName },
                    contentType = { "crash_log" }
                ) { log ->
                    AppCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(spacing.md),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = dateFmt.format(Date(log.timestampMillis)),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.danger
                            )
                            Text(
                                text = log.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurface
                            )
                            AppButton(
                                text = "Salin log crash",
                                onClick = {
                                    clipboard.setText(AnnotatedString(log.fullText))
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Crash log disalin", duration = SnackbarDuration.Short)
                                    }
                                },
                                variant = AppButtonVariant.TEXT,
                                minHeight = 48.dp,
                                testTag = "diagnosa_crash_copy_${log.fileName}"
                            )
                        }
                    }
                }
            }

            if (BuildConfig.DEBUG) {
                item(key = "debug_crash_test") {
                    AppButton(
                        text = "Uji crash (Debug)",
                        onClick = { confirmTestCrash = true },
                        variant = AppButtonVariant.SECONDARY,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "diagnosa_debug_crash_trigger"
                    )
                }
            }

            item(key = "privacy_note") {
                Text(
                    text = "Log ini hanya disimpan sementara di perangkat dan tidak pernah disertakan dalam backup atau ekspor.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DiagRow(label: String, value: String) {
    val colors = AppTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface
        )
    }
}
