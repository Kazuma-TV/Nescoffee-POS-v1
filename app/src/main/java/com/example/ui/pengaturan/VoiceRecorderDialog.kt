package com.example.ui.pengaturan

import com.example.ui.theme.AppTheme
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.local.QrisVoiceSource
import com.example.data.local.SettingsRepository
import com.example.data.local.entity.VoicePackWithClips
import com.example.data.local.entity.VoiceSourceType
import com.example.data.qris.MicTestResult
import com.example.data.qris.PcmAudioProcessor
import com.example.data.qris.QrisNotificationPipeline
import com.example.data.qris.RawRecordOutcome
import com.example.data.qris.RecordingProcessResult
import com.example.data.qris.VoicePackComposer
import com.example.ui.components.ReceiptDivider
import com.example.ui.components.SecondaryInkButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Rebuilt own-voice recorder dialog:
 * - Step 0: "Tes mikrofon" with permission rationale, 3s live level meter, and explicit errors.
 * - Hold-to-record default (release stops & saves immediately in application-scoped IO),
 *   plus optional manual tap-to-start / tap-to-stop mode. NO silence auto-stop. 5s cap.
 * - Immediate verified persistence (`fd.sync()` + length re-read) with `"Tersimpan (x,x detik)"`.
 * - Specific warnings for short/quiet/clipped audio with `"Rekam ulang"` and `"Simpan juga"`.
 * - Complete 21-key saved/not-saved checklist; PREFIX accepts any phrase.
 */
@Composable
fun VoiceRecorderDialog(
    initialPack: VoicePackWithClips?,
    pipeline: QrisNotificationPipeline,
    settingsRepository: SettingsRepository,
    snackbarHostState: SnackbarHostState,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val specs = VoicePackComposer.REQUIRED_SPECS
    var currentPackId by remember(initialPack) { mutableStateOf(initialPack?.pack?.id) }
    var packName by remember(initialPack) {
        mutableStateOf(initialPack?.pack?.name ?: "Suara Saya")
    }
    var recordedKeys by remember(initialPack) {
        mutableStateOf(
            initialPack?.clips?.map { it.clipKey }?.toSet() ?: emptySet()
        )
    }
    var stepIndex by remember {
        val firstMissing = specs.indexOfFirst {
            it.clipKey !in (initialPack?.clips?.map { c -> c.clipKey }?.toSet() ?: emptySet())
        }
        mutableIntStateOf(if (firstMissing >= 0) firstMissing else 0)
    }

    val safeIdx = stepIndex.coerceIn(0, specs.lastIndex)
    val currentSpec = specs[safeIdx]

    var micTestPassed by remember { mutableStateOf(false) }
    var isTestingMic by remember { mutableStateOf(false) }
    var isRecording by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var manualTapMode by remember { mutableStateOf(false) }
    var amplitudeLevel by remember { mutableFloatStateOf(0f) }

    var pendingWarningResult by remember { mutableStateOf<RecordingProcessResult.Accepted?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    var showPermissionRationale by remember { mutableStateOf(false) }
    var permissionDenied by remember { mutableStateOf(false) }
    var pendingPermAction by remember { mutableStateOf<String?>(null) } // "TEST" or "RECORD"
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var showChecklist by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            // Stop capture safely; clip saving itself runs in VoicePackManager's app scope so it is NEVER cancelled.
            pipeline.voicePackRecorder.stopNow()
            activeJob?.cancel()
        }
    }

    fun persistAcceptedClip(
        clipKey: String,
        accepted: RecordingProcessResult.Accepted,
        advanceToNext: Boolean
    ) {
        isSaving = true
        val targetPackId = currentPackId
        val targetName = packName.trim().ifEmpty { "Suara Saya" }
        scope.launch {
            val res = pipeline.voicePackManager.saveClipVerified(
                packId = targetPackId,
                packName = targetName,
                sourceType = VoiceSourceType.RECORDED,
                clipKey = clipKey,
                samples24k = accepted.samples,
                rmsDbfs = accepted.rmsDbfs
            )
            isSaving = false
            res.onSuccess { saved ->
                currentPackId = saved.pack.id
                val nextKeys = recordedKeys + clipKey
                recordedKeys = nextKeys
                pendingWarningResult = null
                val durText = PcmAudioProcessor.formatDurationSecondsId(saved.clip.durationMs)
                statusMessage = "Tersimpan ($durText)"
                statusIsError = false
                if (advanceToNext) {
                    val nextMissing = specs.indexOfFirst { it.clipKey !in nextKeys }
                    if (nextMissing >= 0) {
                        stepIndex = nextMissing
                    }
                }
            }.onFailure { err ->
                statusMessage = "Gagal menyimpan klip: ${err.message ?: "kesalahan penyimpanan"}"
                statusIsError = true
            }
        }
    }

    fun runMicTest() {
        activeJob?.cancel()
        isTestingMic = true
        statusMessage = "Tes mikrofon berjalan (3 detik)... Bicaralah dengan normal."
        statusIsError = false
        activeJob = scope.launch {
            try {
                when (val res = pipeline.voicePackRecorder.testMicrophone(onLevelChanged = { amplitudeLevel = it })) {
                    is MicTestResult.Success -> {
                        micTestPassed = true
                        statusMessage = "Mikrofon siap (${res.audioSourceLabel}, puncak ${String.format(java.util.Locale.US, "%.0f", res.peakDbfs)} dBFS)."
                        statusIsError = false
                    }
                    is MicTestResult.Error -> {
                        micTestPassed = false
                        statusMessage = res.message
                        statusIsError = true
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                isTestingMic = false
                amplitudeLevel = 0f
            }
        }
    }

    fun beginRecording() {
        if (isRecording || isTestingMic || isSaving) return
        val captureKey = currentSpec.clipKey
        val captureText = currentSpec.spokenText
        pendingWarningResult = null
        statusMessage = "Merekam \"$captureText\" (maks 5 detik)..."
        statusIsError = false
        isRecording = true
        activeJob = scope.launch {
            try {
                when (val outcome = pipeline.voicePackRecorder.recordClip(onLevelChanged = { amplitudeLevel = it })) {
                    is RawRecordOutcome.Error -> {
                        statusMessage = outcome.message
                        statusIsError = true
                    }
                    is RawRecordOutcome.Captured -> {
                        when (val processed = outcome.processResult) {
                            RecordingProcessResult.SilentOrEmpty -> {
                                statusMessage = "Mikrofon tidak menangkap suara (hasil hening). Klip tidak disimpan."
                                statusIsError = true
                            }
                            is RecordingProcessResult.Accepted -> {
                                if (processed.hasWarnings) {
                                    pendingWarningResult = processed
                                    val reasons = processed.warnings.joinToString(" ") { it.message }
                                    statusMessage = "Peringatan: $reasons Pilih \"Rekam ulang\" atau \"Simpan juga\"."
                                    statusIsError = true
                                } else {
                                    persistAcceptedClip(captureKey, processed, advanceToNext = false)
                                }
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                statusMessage = "Gagal merekam: ${e.message ?: "kesalahan audio"}"
                statusIsError = true
            } finally {
                isRecording = false
                amplitudeLevel = 0f
            }
        }
    }

    val audioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingPermAction
        pendingPermAction = null
        if (granted) {
            permissionDenied = false
            showPermissionRationale = false
            if (action == "TEST") runMicTest() else if (action == "RECORD") beginRecording()
        } else {
            permissionDenied = true
            statusMessage = "Izin mikrofon ditolak. Aktifkan izin mikrofon di Pengaturan Aplikasi."
            statusIsError = true
        }
    }

    fun requestMicThen(action: String) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            permissionDenied = false
            if (action == "TEST") runMicTest() else beginRecording()
        } else {
            pendingPermAction = action
            showPermissionRationale = true
        }
    }

    if (showPermissionRationale) {
        AlertDialog(
            onDismissRequest = {
                showPermissionRationale = false
                pendingPermAction = null
            },
            containerColor = AppTheme.colors.background,
            title = { Text("Izin Mikrofon Diperlukan") },
            text = {
                Text(
                    "Aplikasi memerlukan izin mikrofon untuk menguji mikrofon dan merekam 21 klip suara Anda secara offline. Audio hanya tersimpan di perangkat ini.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTheme.colors.onSurface
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPermissionRationale = false
                        audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                ) {
                    Text("Izinkan", color = AppTheme.colors.primary, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showPermissionRationale = false
                        pendingPermAction = null
                        statusMessage = "Izin mikrofon ditolak."
                        statusIsError = true
                    }
                ) { Text("Batal") }
            }
        )
    }

    val doneCount = VoicePackComposer.requiredDoneCount(recordedKeys)
    val isComplete = doneCount == specs.size
    val stateLabel = if (isComplete) "LENGKAP (${doneCount}/21)" else "DRAF (${doneCount}/21)"

    AlertDialog(
        onDismissRequest = {
            if (!isRecording && !isTestingMic) onDismiss()
        },
        containerColor = AppTheme.colors.background,
        title = {
            Column {
                Text("Rekam Suara Saya")
                Text(
                    text = stateLabel,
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
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = packName,
                    onValueChange = { packName = it },
                    label = { Text("Nama paket suara") },
                    singleLine = true,
                    enabled = !isRecording && !isTestingMic,
                    modifier = Modifier.fillMaxWidth().testTag("recorder_pack_name_input")
                )

                // Step 0: Mic Test banner
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = AppTheme.shapes.card,
                    color = if (micTestPassed) AppTheme.colors.successContainer else AppTheme.colors.warningContainer,
                    border = BorderStroke(1.dp, if (micTestPassed) AppTheme.colors.success else AppTheme.colors.onSurface)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (micTestPassed) "Tes mikrofon berhasil" else "Langkah 1: Tes mikrofon dulu",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (micTestPassed) AppTheme.colors.success else AppTheme.colors.onSurface
                        )
                        SecondaryInkButton(
                            text = if (isTestingMic) "Hentikan Tes" else "Tes mikrofon (3 detik)",
                            enabled = !isRecording && !isSaving,
                            onClick = {
                                if (isTestingMic) pipeline.voicePackRecorder.stopNow()
                                else requestMicThen("TEST")
                            },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "recorder_mic_test_button"
                        )
                    }
                }

                // Live level meter for mic test OR recording
                if (isTestingMic || isRecording) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .border(1.dp, AppTheme.colors.onSurface, AppTheme.shapes.card)
                            .background(AppTheme.colors.surfaceAlt, AppTheme.shapes.card)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(amplitudeLevel.coerceIn(0.03f, 1f))
                                .background(if (isRecording) AppTheme.colors.primary else AppTheme.colors.success, AppTheme.shapes.card)
                        )
                    }
                }

                if (permissionDenied) {
                    SecondaryInkButton(
                        text = "Buka Pengaturan Izin Aplikasi",
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                ReceiptDivider()

                // Active Clip Card
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = AppTheme.shapes.card,
                    color = AppTheme.colors.surface,
                    border = BorderStroke(1.5.dp, AppTheme.colors.onSurface)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Klip ${safeIdx + 1}/21 • ${currentSpec.label} [${currentSpec.clipKey}]",
                            style = MaterialTheme.typography.labelLarge,
                            color = AppTheme.colors.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (currentSpec.clipKey == "PREFIX") {
                                "Kalimat pembuka bebas (mis. \"${currentSpec.spokenText}\")"
                            } else {
                                "\"${currentSpec.spokenText}\""
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = AppTheme.colors.onSurface
                        )
                        val isSaved = currentSpec.clipKey in recordedKeys
                        Text(
                            text = if (isSaved) "Status: Sudah tersimpan (bisa direkam ulang)" else "Status: Belum direkam",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isSaved) AppTheme.colors.success else AppTheme.colors.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Manual tap mode switch (default OFF = Hold-to-record)
                Row(
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Mode ketuk Mulai/Stop",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.onSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                    Switch(
                        checked = manualTapMode,
                        enabled = !isRecording && !isTestingMic,
                        onCheckedChange = { manualTapMode = it },
                        modifier = Modifier.testTag("recorder_manual_mode_switch")
                    )
                }

                // Record control: Hold-to-record default OR Tap-to-start/stop
                if (!manualTapMode) {
                    val holdGranted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .testTag("recorder_hold_button")
                            .pointerInput(currentSpec.clipKey, holdGranted, isTestingMic, isSaving) {
                                detectTapGestures(
                                    onPress = {
                                        if (isTestingMic || isSaving) return@detectTapGestures
                                        if (!holdGranted) {
                                            requestMicThen("RECORD")
                                            return@detectTapGestures
                                        }
                                        beginRecording()
                                        try {
                                            tryAwaitRelease()
                                        } finally {
                                            pipeline.voicePackRecorder.stopNow()
                                        }
                                    }
                                )
                            },
                        shape = AppTheme.shapes.card,
                        color = if (isRecording) AppTheme.colors.danger else AppTheme.colors.primary,
                        border = BorderStroke(2.dp, AppTheme.colors.onSurface)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 14.dp, horizontal = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isRecording) Icons.Outlined.Stop else Icons.Outlined.Mic,
                                contentDescription = null,
                                tint = AppTheme.colors.onPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = when {
                                    isSaving -> "  Menyimpan..."
                                    isRecording -> "  Lepas untuk Simpan"
                                    else -> "  Tahan untuk Rekam"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = AppTheme.colors.onPrimary
                            )
                        }
                    }
                } else {
                    Surface(
                        onClick = {
                            if (isRecording) {
                                pipeline.voicePackRecorder.stopNow()
                            } else {
                                requestMicThen("RECORD")
                            }
                        },
                        enabled = !isTestingMic && !isSaving,
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).testTag("recorder_tap_button"),
                        shape = AppTheme.shapes.card,
                        color = if (isRecording) AppTheme.colors.danger else AppTheme.colors.primary,
                        border = BorderStroke(2.dp, AppTheme.colors.onSurface)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 14.dp, horizontal = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isRecording) Icons.Outlined.Stop else Icons.Outlined.Mic,
                                contentDescription = null,
                                tint = AppTheme.colors.onPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = when {
                                    isSaving -> "  Menyimpan..."
                                    isRecording -> "  Stop & Simpan"
                                    else -> "  Mulai Rekam"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = AppTheme.colors.onPrimary
                            )
                        }
                    }
                }

                statusMessage?.let { msg ->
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

                // Warning decision buttons: "Rekam ulang" vs "Simpan juga"
                pendingWarningResult?.let { warned ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SecondaryInkButton(
                            text = "Rekam ulang",
                            enabled = !isRecording && !isSaving,
                            onClick = {
                                pendingWarningResult = null
                                statusMessage = null
                            },
                            modifier = Modifier.weight(1f),
                            testTag = "recorder_retry_button"
                        )
                        SecondaryInkButton(
                            text = "Simpan juga",
                            enabled = !isRecording && !isSaving,
                            contentColor = AppTheme.colors.primary,
                            onClick = {
                                persistAcceptedClip(currentSpec.clipKey, warned, advanceToNext = false)
                            },
                            modifier = Modifier.weight(1f),
                            testTag = "recorder_save_anyway_button"
                        )
                    }
                }

                // Play & Navigation controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SecondaryInkButton(
                        text = "Putar",
                        enabled = !isRecording && !isTestingMic && (pendingWarningResult != null || currentSpec.clipKey in recordedKeys),
                        onClick = {
                            scope.launch {
                                val warned = pendingWarningResult
                                if (warned != null) {
                                    val playRes = pipeline.pcmAudioEngine.playRawPcm24kBlocking(warned.samples)
                                    playRes.onFailure { err ->
                                        statusMessage = "Gagal memutar pratinjau: ${err.message ?: "kesalahan audio"}"
                                        statusIsError = true
                                    }
                                } else {
                                    val pid = currentPackId
                                    if (!pid.isNullOrBlank()) {
                                        val file = pipeline.voicePackManager.clipFile(pid, currentSpec.clipKey)
                                        if (!file.exists() || file.length() <= com.example.data.qris.VoiceRecorderValidator.MIN_CLIP_FILE_BYTES) {
                                            statusMessage = "File rekaman tidak ditemukan atau rusak. Silakan rekam ulang."
                                            statusIsError = true
                                        } else {
                                            val playRes = pipeline.pcmAudioEngine.playClipFilesBlocking(
                                                clipFiles = listOf(file),
                                                repeatCount = 1,
                                                includeChime = false,
                                                gapMs = 0,
                                                gain = 1.0f,
                                                minVolumeEnabled = false
                                            )
                                            playRes.onFailure { err ->
                                                statusMessage = "Gagal memutar rekaman: ${err.message ?: "kesalahan audio"}"
                                                statusIsError = true
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        testTag = "recorder_preview_button"
                    )
                    SecondaryInkButton(
                        text = if (showChecklist) "Tutup daftar" else "Daftar 21 klip",
                        enabled = !isRecording && !isTestingMic,
                        onClick = { showChecklist = !showChecklist },
                        modifier = Modifier.weight(1f),
                        testTag = "recorder_checklist_toggle"
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SecondaryInkButton(
                        text = "Sebelumnya",
                        enabled = !isRecording && !isTestingMic && safeIdx > 0,
                        onClick = {
                            pendingWarningResult = null
                            statusMessage = null
                            stepIndex = (safeIdx - 1).coerceAtLeast(0)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryInkButton(
                        text = "Berikutnya",
                        enabled = !isRecording && !isTestingMic && safeIdx < specs.lastIndex,
                        onClick = {
                            pendingWarningResult = null
                            statusMessage = null
                            stepIndex = (safeIdx + 1).coerceAtMost(specs.lastIndex)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                if (showChecklist) {
                    ReceiptDivider()
                    Text(
                        text = "Progres 21 Klip ($doneCount/21):",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        specs.forEachIndexed { idx, spec ->
                            val saved = spec.clipKey in recordedKeys
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .border(
                                        1.dp,
                                        if (idx == safeIdx) AppTheme.colors.primary else AppTheme.colors.onSurface,
                                        AppTheme.shapes.card
                                    )
                                    .background(
                                        if (saved) AppTheme.colors.successContainer else AppTheme.colors.surface,
                                        AppTheme.shapes.card
                                    )
                                    .clickable(enabled = !isRecording && !isTestingMic) {
                                        pendingWarningResult = null
                                        statusMessage = null
                                        stepIndex = idx
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (saved) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                    contentDescription = if (saved) "Tersimpan" else "Belum direkam",
                                    tint = if (saved) AppTheme.colors.success else AppTheme.colors.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "${idx + 1}. ${spec.clipKey} (${spec.spokenText})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppTheme.colors.onSurface,
                                    fontWeight = if (idx == safeIdx) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier.weight(1f)
                                )
                                if (saved && !currentPackId.isNullOrBlank()) {
                                    Surface(
                                        onClick = {
                                            val pid = currentPackId ?: return@Surface
                                            scope.launch {
                                                val file = pipeline.voicePackManager.clipFile(pid, spec.clipKey)
                                                pipeline.pcmAudioEngine.playClipFilesBlocking(
                                                    clipFiles = listOf(file),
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
                                            Icon(
                                                imageVector = Icons.Outlined.PlayArrow,
                                                contentDescription = "Putar ${spec.clipKey}",
                                                tint = AppTheme.colors.success
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (isComplete && currentPackId != null) {
                TextButton(
                    enabled = !isRecording && !isTestingMic && !isSaving,
                    onClick = {
                        val pid = currentPackId ?: return@TextButton
                        scope.launch {
                            val integrity = pipeline.voicePackManager.checkPackIntegrity(pid)
                            if (integrity?.isComplete == true) {
                                pipeline.voicePackManager.renamePack(pid, packName)
                                settingsRepository.setQrisActiveVoicePackId(pid)
                                settingsRepository.setQrisVoiceSource(QrisVoiceSource.PACK)
                                snackbarHostState.showSnackbar(
                                    "Paket '${packName.ifBlank { "Suara Saya" }}' selesai dan diaktifkan",
                                    duration = SnackbarDuration.Short
                                )
                                onDismiss()
                            } else {
                                val miss = integrity?.missingOrCorruptKeys?.joinToString(", ").orEmpty()
                                statusMessage = "Masih ada klip hilang/rusak: $miss"
                                statusIsError = true
                            }
                        }
                    }
                ) {
                    Text("Aktifkan Paket", color = AppTheme.colors.success, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isRecording && !isTestingMic,
                onClick = onDismiss
            ) {
                Text("Tutup")
            }
        }
    )
}
