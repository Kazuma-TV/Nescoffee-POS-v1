package com.example.ui.pengaturan

import com.example.ui.theme.AppTheme
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.MergeType
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import com.example.data.local.QrisVoiceSource
import com.example.data.local.SettingsRepository
import com.example.data.local.entity.VoicePackWithClips
import com.example.data.local.entity.VoiceSourceType
import com.example.data.qris.AudioFileDecoder
import com.example.data.qris.AudioSegment
import com.example.data.qris.PcmAudioProcessor
import com.example.data.qris.QrisNotificationPipeline
import com.example.data.qris.RecordingProcessResult
import com.example.data.qris.SilenceSegmenter
import com.example.data.qris.VoicePackComposer
import com.example.ui.components.ReceiptDivider
import com.example.ui.components.SecondaryInkButton
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * One-time rights notice dialog required before importing custom voice files, sharing the
 * recording script, or activating an imported pack whose rights are unconfirmed.
 */
@Composable
fun VoiceRightsNoticeDialog(
    confirmButtonLabel: String = "Lanjutkan",
    onDismiss: () -> Unit,
    onConfirmed: () -> Unit
) {
    var accepted by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text("Konfirmasi Hak Suara") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Gunakan hanya suara milikmu, orang yang mengizinkan, atau suara berlisensi/bebas pakai. Jangan menirukan tokoh nyata.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTheme.colors.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = accepted,
                        onCheckedChange = { accepted = it },
                        modifier = Modifier.testTag("rights_notice_checkbox")
                    )
                    Text(
                        text = "Saya punya hak atau izin memakai suara ini",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = AppTheme.colors.onSurface
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = accepted,
                onClick = onConfirmed,
                modifier = Modifier.testTag("rights_notice_confirm_button")
            ) {
                Text(
                    confirmButtonLabel,
                    color = if (accepted) AppTheme.colors.primary else AppTheme.colors.onSurfaceVariant,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}

/**
 * Per-clip SAF audio file importer (`IMPOR_FILE`) supporting wav, mp3, m4a/aac, ogg, and flac.
 * Immediately saves accepted clips into a draft pack (application-scoped verified persistence).
 */
@Composable
fun PerClipImportDialog(
    initialPack: VoicePackWithClips?,
    rightsConfirmedAtStart: Boolean,
    pipeline: QrisNotificationPipeline,
    settingsRepository: SettingsRepository,
    snackbarHostState: SnackbarHostState,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val specs = VoicePackComposer.REQUIRED_SPECS

    var currentPackId by remember(initialPack) { mutableStateOf(initialPack?.pack?.id) }
    var packName by remember(initialPack) { mutableStateOf(initialPack?.pack?.name ?: "Suara Kustom") }
    var savedKeys by remember(initialPack) {
        mutableStateOf(initialPack?.clips?.map { it.clipKey }?.toSet() ?: emptySet())
    }
    var activeKey by remember { mutableStateOf<String?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    var pendingWarned by remember { mutableStateOf<Pair<String, RecordingProcessResult.Accepted>?>(null) }
    var isDecoding by remember { mutableStateOf(false) }

    fun persistClip(clipKey: String, accepted: RecordingProcessResult.Accepted) {
        scope.launch {
            val res = pipeline.voicePackManager.saveClipVerified(
                packId = currentPackId,
                packName = packName.trim().ifEmpty { "Suara Kustom" },
                sourceType = VoiceSourceType.IMPOR_FILE,
                clipKey = clipKey,
                samples24k = accepted.samples,
                rmsDbfs = accepted.rmsDbfs,
                rightsConfirmed = rightsConfirmedAtStart || initialPack?.pack?.rightsConfirmed == true
            )
            res.onSuccess { saved ->
                currentPackId = saved.pack.id
                savedKeys = savedKeys + clipKey
                pendingWarned = null
                statusText = "$clipKey: Tersimpan (${PcmAudioProcessor.formatDurationSecondsId(saved.clip.durationMs)})"
                statusIsError = false
            }.onFailure { err ->
                statusText = "Gagal menyimpan $clipKey: ${err.message ?: "kesalahan"}"
                statusIsError = true
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val clipKey = activeKey
        if (uri == null || clipKey == null) return@rememberLauncherForActivityResult
        isDecoding = true
        pendingWarned = null
        statusText = "Membaca & mengonversi audio untuk $clipKey..."
        statusIsError = false
        scope.launch {
            val decoded = AudioFileDecoder.decodeUriToPcm24k(context, uri)
            isDecoding = false
            decoded.onSuccess { pcm ->
                when (val processed = PcmAudioProcessor.trimSilenceAndNormalize(pcm, PcmAudioProcessor.SAMPLE_RATE)) {
                    RecordingProcessResult.SilentOrEmpty -> {
                        statusText = "$clipKey: Audio kosong atau hening, tidak disimpan."
                        statusIsError = true
                    }
                    is RecordingProcessResult.Accepted -> {
                        if (processed.hasWarnings) {
                            pendingWarned = clipKey to processed
                            val reasons = processed.warnings.joinToString(" ") { it.message }
                            statusText = "$clipKey peringatan: $reasons Pilih \"Simpan juga\" atau ganti file."
                            statusIsError = true
                        } else {
                            persistClip(clipKey, processed)
                        }
                    }
                }
            }.onFailure { err ->
                statusText = "Gagal mendekode $clipKey: ${err.message ?: "format tidak didukung"}"
                statusIsError = true
            }
        }
    }

    val doneCount = VoicePackComposer.requiredDoneCount(savedKeys)
    val isComplete = doneCount == specs.size

    AlertDialog(
        onDismissRequest = { if (!isDecoding) onDismiss() },
        containerColor = AppTheme.colors.background,
        title = {
            Column {
                Text("Impor Per Klip (21 File)")
                Text(
                    text = if (isComplete) "LENGKAP ($doneCount/21)" else "DRAF ($doneCount/21)",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isComplete) AppTheme.colors.success else AppTheme.colors.warning,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = packName,
                    onValueChange = { packName = it },
                    label = { Text("Nama paket suara") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Format didukung: WAV, MP3, M4A/AAC, OGG, FLAC. Otomatis diubah ke mono 24 kHz dan dirapikan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant
                )

                statusText?.let { msg ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = AppTheme.shapes.card,
                        color = if (statusIsError) AppTheme.colors.dangerContainer else AppTheme.colors.successContainer,
                        border = BorderStroke(1.dp, if (statusIsError) AppTheme.colors.danger else AppTheme.colors.success)
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (statusIsError) AppTheme.colors.danger else AppTheme.colors.success,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }

                pendingWarned?.let { (warnKey, warned) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryInkButton(
                            text = "Putar",
                            onClick = { scope.launch { pipeline.pcmAudioEngine.playRawPcm24kBlocking(warned.samples) } },
                            modifier = Modifier.weight(1f)
                        )
                        SecondaryInkButton(
                            text = "Simpan juga",
                            contentColor = AppTheme.colors.primary,
                            onClick = { persistClip(warnKey, warned) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                ReceiptDivider()
                specs.forEachIndexed { idx, spec ->
                    val saved = spec.clipKey in savedKeys
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .border(1.dp, AppTheme.colors.onSurface, AppTheme.shapes.card)
                            .background(if (saved) AppTheme.colors.successContainer else AppTheme.colors.surface, AppTheme.shapes.card)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (saved) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                            contentDescription = if (saved) "Tersimpan" else "Belum ada",
                            tint = if (saved) AppTheme.colors.success else AppTheme.colors.onSurfaceVariant
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${idx + 1}. ${spec.clipKey}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = AppTheme.colors.onSurface
                            )
                            Text(
                                text = spec.spokenText,
                                style = MaterialTheme.typography.bodySmall,
                                color = AppTheme.colors.onSurfaceVariant
                            )
                        }
                        if (saved && !currentPackId.isNullOrBlank()) {
                            Surface(
                                onClick = {
                                    val pid = currentPackId ?: return@Surface
                                    scope.launch {
                                        val f = pipeline.voicePackManager.clipFile(pid, spec.clipKey)
                                        pipeline.pcmAudioEngine.playClipFilesBlocking(
                                            clipFiles = listOf(f),
                                            repeatCount = 1,
                                            includeChime = false,
                                            gapMs = 0,
                                            gain = 1.0f,
                                            minVolumeEnabled = false
                                        )
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                                color = AppTheme.colors.successContainer
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Outlined.PlayArrow, contentDescription = "Putar ${spec.clipKey}", tint = AppTheme.colors.success)
                                }
                            }
                        }
                        Surface(
                            onClick = {
                                activeKey = spec.clipKey
                                filePicker.launch(arrayOf("audio/*"))
                            },
                            enabled = !isDecoding,
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            color = AppTheme.colors.background,
                            border = BorderStroke(1.dp, AppTheme.colors.onSurface),
                            shape = AppTheme.shapes.card
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.UploadFile, contentDescription = "Pilih file ${spec.clipKey}", tint = AppTheme.colors.onSurface)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (isComplete && currentPackId != null) {
                TextButton(
                    onClick = {
                        val pid = currentPackId ?: return@TextButton
                        scope.launch {
                            pipeline.voicePackManager.renamePack(pid, packName)
                            if (rightsConfirmedAtStart || initialPack?.pack?.rightsConfirmed == true) {
                                pipeline.voicePackManager.setRightsConfirmed(pid, true)
                                settingsRepository.setQrisActiveVoicePackId(pid)
                                settingsRepository.setQrisVoiceSource(QrisVoiceSource.PACK)
                                snackbarHostState.showSnackbar("Paket '${packName.ifBlank { "Suara Kustom" }}' diaktifkan", duration = SnackbarDuration.Short)
                            }
                            onDismiss()
                        }
                    }
                ) {
                    Text("Aktifkan", color = AppTheme.colors.success, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !isDecoding, onClick = onDismiss) { Text("Tutup") }
        }
    )
}

/**
 * Single long recording importer (`IMPOR_PANJANG`) with silence threshold (-60..-30 dBFS, default -45)
 * and minimum pause (150..800 ms, default 400) sliders, merge-with-previous, delete, and strict 21-segment gate.
 */
@Composable
fun LongRecordingImportDialog(
    rightsConfirmedAtStart: Boolean,
    pipeline: QrisNotificationPipeline,
    settingsRepository: SettingsRepository,
    snackbarHostState: SnackbarHostState,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val specs = VoicePackComposer.REQUIRED_SPECS

    var packName by remember { mutableStateOf("Suara Rekaman Panjang") }
    var decodedPcm by remember { mutableStateOf<ShortArray?>(null) }
    var thresholdDbfs by remember { mutableFloatStateOf(SilenceSegmenter.DEFAULT_THRESHOLD_DBFS) }
    var minPauseMs by remember { mutableIntStateOf(SilenceSegmenter.DEFAULT_PAUSE_MS) }
    var segments by remember { mutableStateOf<List<AudioSegment>>(emptyList()) }
    var isBusy by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    LaunchedEffect(decodedPcm, thresholdDbfs, minPauseMs) {
        val pcm = decodedPcm ?: return@LaunchedEffect
        segments = SilenceSegmenter.segmentBySilence(
            samples = pcm,
            sampleRate = PcmAudioProcessor.SAMPLE_RATE,
            thresholdDbfs = thresholdDbfs,
            minPauseMs = minPauseMs
        )
    }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        isBusy = true
        statusText = "Mendekode rekaman panjang..."
        statusIsError = false
        scope.launch {
            val res = AudioFileDecoder.decodeUriToPcm24k(context, uri)
            isBusy = false
            res.onSuccess { pcm ->
                decodedPcm = pcm
                val dur = PcmAudioProcessor.formatDurationSecondsId(((pcm.size.toLong() * 1000L) / PcmAudioProcessor.SAMPLE_RATE).toInt())
                statusText = "File dimuat ($dur). Sesuaikan slider hingga tepat 21 potongan."
                statusIsError = false
            }.onFailure { err ->
                statusText = "Gagal membaca audio: ${err.message ?: "format tidak didukung"}"
                statusIsError = true
            }
        }
    }

    val canSave = decodedPcm != null && segments.size == specs.size && !isBusy

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        containerColor = AppTheme.colors.background,
        title = { Text("Impor Satu Rekaman Panjang") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = packName,
                    onValueChange = { packName = it },
                    label = { Text("Nama paket suara") },
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                )
                SecondaryInkButton(
                    text = if (decodedPcm == null) "Pilih File Audio Panjang" else "Ganti File Audio",
                    enabled = !isBusy,
                    onClick = { audioPicker.launch(arrayOf("audio/*")) },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "long_import_pick_button"
                )

                statusText?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (statusIsError) AppTheme.colors.danger else AppTheme.colors.onSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (decodedPcm != null) {
                    Text(
                        text = "Ambang hening: ${thresholdDbfs.roundToInt()} dBFS",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Slider(
                        value = thresholdDbfs,
                        onValueChange = { thresholdDbfs = it },
                        valueRange = SilenceSegmenter.MIN_THRESHOLD_DBFS..SilenceSegmenter.MAX_THRESHOLD_DBFS,
                        colors = SliderDefaults.colors(thumbColor = AppTheme.colors.primary, activeTrackColor = AppTheme.colors.primary)
                    )

                    Text(
                        text = "Jeda minimal: $minPauseMs ms",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Slider(
                        value = minPauseMs.toFloat(),
                        onValueChange = { minPauseMs = ((it / 10f).roundToInt() * 10).coerceIn(SilenceSegmenter.MIN_PAUSE_MS, SilenceSegmenter.MAX_PAUSE_MS) },
                        valueRange = SilenceSegmenter.MIN_PAUSE_MS.toFloat()..SilenceSegmenter.MAX_PAUSE_MS.toFloat(),
                        colors = SliderDefaults.colors(thumbColor = AppTheme.colors.primary, activeTrackColor = AppTheme.colors.primary)
                    )

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = AppTheme.shapes.card,
                        color = if (segments.size == specs.size) AppTheme.colors.successContainer else AppTheme.colors.warningContainer,
                        border = BorderStroke(1.dp, if (segments.size == specs.size) AppTheme.colors.success else AppTheme.colors.onSurface)
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text(
                                text = "Terdeteksi ${segments.size} dari ${specs.size}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (segments.size == specs.size) AppTheme.colors.success else AppTheme.colors.onSurface
                            )
                            Text(
                                text = SilenceSegmenter.hintForCount(segments.size, specs.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (segments.size == specs.size) AppTheme.colors.success else AppTheme.colors.warning
                            )
                        }
                    }

                    segments.forEachIndexed { idx, seg ->
                        val mappedSpec = specs.getOrNull(idx)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .border(1.dp, AppTheme.colors.onSurface, AppTheme.shapes.card)
                                .background(AppTheme.colors.surface, AppTheme.shapes.card)
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${idx + 1}. ${mappedSpec?.clipKey ?: "Ekstra"}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (mappedSpec != null) AppTheme.colors.onSurface else AppTheme.colors.danger
                                )
                                Text(
                                    text = PcmAudioProcessor.formatDurationSecondsId(seg.durationMs),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppTheme.colors.onSurfaceVariant
                                )
                            }
                            Surface(
                                onClick = {
                                    val src = decodedPcm ?: return@Surface
                                    scope.launch { pipeline.pcmAudioEngine.playRawPcm24kBlocking(seg.extract(src)) }
                                },
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                                color = AppTheme.colors.successContainer
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Outlined.PlayArrow, contentDescription = "Putar potongan ${idx + 1}", tint = AppTheme.colors.success)
                                }
                            }
                            if (idx > 0) {
                                Surface(
                                    onClick = { segments = SilenceSegmenter.mergeWithPrevious(segments, idx) },
                                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                                    color = AppTheme.colors.background
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Outlined.MergeType, contentDescription = "Gabungkan dengan sebelumnya", tint = AppTheme.colors.onSurface)
                                    }
                                }
                            }
                            Surface(
                                onClick = { segments = SilenceSegmenter.removeAt(segments, idx) },
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                                color = AppTheme.colors.dangerContainer
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Hapus potongan ${idx + 1}", tint = AppTheme.colors.danger)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = {
                    val src = decodedPcm ?: return@TextButton
                    if (segments.size != specs.size) return@TextButton
                    isBusy = true
                    scope.launch {
                        runCatching {
                            val pack = pipeline.voicePackManager.createOrUpdatePack(
                                name = packName.trim().ifEmpty { "Suara Rekaman Panjang" },
                                sourceType = VoiceSourceType.IMPOR_PANJANG,
                                rightsConfirmed = rightsConfirmedAtStart
                            )
                            segments.forEachIndexed { idx, seg ->
                                val raw = seg.extract(src)
                                val processed = PcmAudioProcessor.trimSilenceAndNormalize(raw, PcmAudioProcessor.SAMPLE_RATE)
                                val samplesToSave = when (processed) {
                                    is RecordingProcessResult.Accepted -> processed.samples
                                    RecordingProcessResult.SilentOrEmpty -> raw
                                }
                                val rms = PcmAudioProcessor.computeRmsAndPeakDbfs(samplesToSave).first
                                pipeline.voicePackManager.saveClipVerified(
                                    packId = pack.id,
                                    packName = pack.name,
                                    sourceType = VoiceSourceType.IMPOR_PANJANG,
                                    clipKey = specs[idx].clipKey,
                                    samples24k = samplesToSave,
                                    rmsDbfs = rms,
                                    rightsConfirmed = rightsConfirmedAtStart
                                ).getOrThrow()
                            }
                            if (rightsConfirmedAtStart) {
                                settingsRepository.setQrisActiveVoicePackId(pack.id)
                                settingsRepository.setQrisVoiceSource(QrisVoiceSource.PACK)
                            }
                            pack
                        }.onSuccess { pack ->
                            isBusy = false
                            snackbarHostState.showSnackbar("Paket '${pack.name}' (21/21) disimpan", duration = SnackbarDuration.Short)
                            onDismiss()
                        }.onFailure { err ->
                            isBusy = false
                            statusText = "Gagal menyimpan paket: ${err.message ?: "kesalahan penyimpanan"}"
                            statusIsError = true
                        }
                    }
                },
                modifier = Modifier.testTag("long_import_save_button")
            ) {
                Text("Simpan paket", color = if (canSave) AppTheme.colors.primary else AppTheme.colors.onSurfaceVariant, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(enabled = !isBusy, onClick = onDismiss) { Text("Tutup") }
        }
    )
}
