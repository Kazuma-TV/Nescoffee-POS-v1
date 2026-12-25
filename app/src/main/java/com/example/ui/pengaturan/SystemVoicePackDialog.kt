package com.example.ui.pengaturan

import com.example.ui.theme.AppTheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.QrisVoiceSource
import com.example.data.local.SettingsRepository
import com.example.data.local.Terbilang
import com.example.data.qris.QrisNotificationPipeline
import com.example.data.qris.SystemPackBuildProgress
import com.example.data.qris.SystemVoicePackRenderer
import com.example.ui.components.SecondaryInkButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Dialog to build an offline voice pack ("Paket dari Suara HP", source `SYSTEM_RENDERED` / label `SUARA_HP`)
 * from any installed Indonesian system TTS voice. No gender labels, no network quota.
 */
@Composable
fun SystemVoicePackDialog(
    defaultVoiceName: String?,
    defaultPrefix: String,
    defaultPitch: Float,
    defaultSpeed: Float,
    pipeline: QrisNotificationPipeline,
    settingsRepository: SettingsRepository,
    snackbarHostState: SnackbarHostState,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val voices by pipeline.ttsManager.indonesianVoices.collectAsStateWithLifecycle()

    var packName by remember { mutableStateOf("Suara HP 1") }
    var selectedVoiceName by remember(defaultVoiceName, voices) {
        mutableStateOf(defaultVoiceName ?: voices.firstOrNull()?.name)
    }
    var pitch by remember { mutableFloatStateOf(defaultPitch.coerceIn(0.7f, 1.4f)) }
    var speed by remember { mutableFloatStateOf(defaultSpeed.coerceIn(0.7f, 1.3f)) }

    var isBuilding by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<SystemPackBuildProgress?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var buildJob by remember { mutableStateOf<Job?>(null) }

    val renderer = remember(context, pipeline.voicePackManager) {
        SystemVoicePackRenderer(context.applicationContext, pipeline.voicePackManager)
    }

    DisposableEffect(Unit) {
        onDispose { buildJob?.cancel() }
    }

    AlertDialog(
        onDismissRequest = { if (!isBuilding) onDismiss() },
        containerColor = AppTheme.colors.background,
        title = { Text("Paket dari Suara HP") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Merender 21 klip dari suara Bahasa Indonesia di HP secara offline (tanpa kuota/internet).",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant
                )

                OutlinedTextField(
                    value = packName,
                    onValueChange = { packName = it },
                    label = { Text("Nama paket suara") },
                    singleLine = true,
                    enabled = !isBuilding,
                    modifier = Modifier.fillMaxWidth().testTag("system_pack_name_input")
                )

                Text("Pilih suara Bahasa Indonesia:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (voices.isEmpty()) {
                    Text(
                        text = "Daftar suara Indonesia belum ditemukan. Paket akan memakai suara default Bahasa Indonesia perangkat.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        voices.take(10).forEach { voice ->
                            val selected = selectedVoiceName == voice.name
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .border(1.dp, if (selected) AppTheme.colors.primary else AppTheme.colors.onSurface, AppTheme.shapes.card)
                                    .background(if (selected) AppTheme.colors.successContainer else AppTheme.colors.surface, AppTheme.shapes.card)
                                    .clickable(enabled = !isBuilding) { selectedVoiceName = voice.name }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = voice.displayLabel,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        color = AppTheme.colors.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = voice.name,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AppTheme.colors.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "Nada (Pitch): ${String.format(Locale.US, "%.2fx", pitch)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Slider(
                    value = pitch,
                    onValueChange = { pitch = it },
                    valueRange = 0.7f..1.4f,
                    enabled = !isBuilding,
                    colors = SliderDefaults.colors(thumbColor = AppTheme.colors.primary, activeTrackColor = AppTheme.colors.primary)
                )

                Text(
                    text = "Kecepatan (Speed): ${String.format(Locale.US, "%.2fx", speed)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Slider(
                    value = speed,
                    onValueChange = { speed = it },
                    valueRange = 0.7f..1.3f,
                    enabled = !isBuilding,
                    colors = SliderDefaults.colors(thumbColor = AppTheme.colors.primary, activeTrackColor = AppTheme.colors.primary)
                )

                SecondaryInkButton(
                    text = "Dengarkan contoh",
                    enabled = !isBuilding,
                    onClick = {
                        val sample = "${defaultPrefix.trim().ifEmpty { "Pembayaran QRIS diterima" }}, ${Terbilang.toWords(15_000L)} rupiah"
                        pipeline.ttsManager.testSystemVoice(
                            voiceName = selectedVoiceName,
                            pitch = pitch,
                            speed = speed,
                            sampleText = sample,
                            minVolumeEnabled = false
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "system_pack_preview_button"
                )

                progress?.let { p ->
                    val frac = if (p.total > 0) p.completed.toFloat() / p.total.toFloat() else 0f
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(
                            progress = { frac },
                            modifier = Modifier.fillMaxWidth(),
                            color = AppTheme.colors.primary
                        )
                        Text(
                            text = "${p.completed}/${p.total} • ${p.currentLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppTheme.colors.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (p.failedClips.isNotEmpty()) {
                            Text(
                                text = "Gagal: ${p.failedClips.keys.joinToString(", ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppTheme.colors.danger
                            )
                        }
                    }
                }

                errorText?.let { err ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = AppTheme.shapes.card,
                        color = AppTheme.colors.dangerContainer,
                        border = BorderStroke(1.dp, AppTheme.colors.danger)
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = AppTheme.colors.danger,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (isBuilding) {
                TextButton(
                    onClick = {
                        buildJob?.cancel()
                        isBuilding = false
                        errorText = "Pembuatan dibatalkan."
                    }
                ) {
                    Text("Batal", color = AppTheme.colors.danger, fontWeight = FontWeight.Bold)
                }
            } else {
                TextButton(
                    onClick = {
                        errorText = null
                        isBuilding = true
                        buildJob = scope.launch {
                            try {
                                val res = renderer.buildPack(
                                    packName = packName.trim().ifEmpty { "Suara HP" },
                                    voiceName = selectedVoiceName,
                                    pitch = pitch,
                                    speed = speed,
                                    prefixText = defaultPrefix,
                                    onProgress = { progress = it }
                                )
                                res.onSuccess { built ->
                                    if (built.isComplete) {
                                        settingsRepository.setQrisActiveVoicePackId(built.pack.id)
                                        settingsRepository.setQrisVoiceSource(QrisVoiceSource.PACK)
                                        snackbarHostState.showSnackbar(
                                            "Paket '${built.pack.name}' selesai (21/21) dan diaktifkan",
                                            duration = SnackbarDuration.Short
                                        )
                                        onDismiss()
                                    } else {
                                        val details = built.failedClips.entries.joinToString("; ") { "${it.key}: ${it.value}" }
                                        errorText = "Paket tersimpan sebagai draf (${built.savedCount}/21). Gagal: $details"
                                    }
                                }.onFailure { err ->
                                    errorText = "Gagal membuat paket: ${err.message ?: "kesalahan TTS"}"
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } finally {
                                isBuilding = false
                            }
                        }
                    }
                ) {
                    Text("Buat paket", color = AppTheme.colors.primary, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            if (!isBuilding) {
                TextButton(onClick = onDismiss) {
                    Text("Tutup")
                }
            }
        }
    )
}
