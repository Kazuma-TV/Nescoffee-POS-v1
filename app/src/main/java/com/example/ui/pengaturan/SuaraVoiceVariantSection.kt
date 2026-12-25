package com.example.ui.pengaturan

import com.example.ui.theme.AppTheme
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AppSettings
import com.example.data.local.QrisNotificationParser
import com.example.data.local.QrisVoiceSource
import com.example.data.local.SettingsRepository
import com.example.data.local.Terbilang
import com.example.data.local.entity.VoicePackWithClips
import com.example.data.local.entity.VoiceSourceType
import com.example.data.qris.PackIntegrityReport
import com.example.data.qris.QrisChimeSynthesizer
import com.example.data.qris.QrisNotificationPipeline
import com.example.data.qris.SystemTtsVoiceInfo
import com.example.data.qris.TtsVoiceStatus
import com.example.data.qris.VoiceEffectsProcessor
import com.example.data.qris.VoicePackComposer
import com.example.ui.components.InkFilterChip
import com.example.ui.components.PrimaryThumbButton
import com.example.ui.components.ReceiptCard
import com.example.ui.components.ReceiptDivider
import com.example.ui.components.SecondaryInkButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceVariantSection(
    settings: AppSettings,
    prefixInput: String,
    onPrefixInputChange: (String) -> Unit,
    repeatCount: Int,
    onRepeatCountChange: (Int) -> Unit,
    settingsRepository: SettingsRepository,
    pipeline: QrisNotificationPipeline,
    snackbarHostState: SnackbarHostState,
    ttsStatus: TtsVoiceStatus
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val indonesianVoices by pipeline.ttsManager.indonesianVoices.collectAsStateWithLifecycle()
    val ttsEnginePkg by pipeline.ttsManager.activeEnginePackage.collectAsStateWithLifecycle()
    val ttsLocaleTag by pipeline.ttsManager.activeLocaleTag.collectAsStateWithLifecycle()
    val ttsLastError by pipeline.ttsManager.lastError.collectAsStateWithLifecycle()
    val voicePacks by pipeline.voicePackManager.observeAllPacksWithClips()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val integrityIssues by pipeline.voicePackManager.integrityIssues.collectAsStateWithLifecycle()

    val rightsPrefs = remember(context) {
        context.getSharedPreferences("voice_rights_prefs", Context.MODE_PRIVATE)
    }
    var rightsNoticeAcceptedOnce by remember {
        mutableStateOf(rightsPrefs.getBoolean("accepted_once", false))
    }
    var pendingRightsAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    var pitchSlider by remember(settings.qrisVoicePitch) { mutableFloatStateOf(settings.qrisVoicePitch) }
    var speedSlider by remember(settings.qrisVoiceSpeed) { mutableFloatStateOf(settings.qrisVoiceSpeed) }
    var gainSlider by remember(settings.qrisVoiceGain) { mutableFloatStateOf(settings.qrisVoiceGain) }
    var gapSlider by remember(settings.qrisGapMs) { mutableFloatStateOf(settings.qrisGapMs.toFloat()) }
    var chimeVolumeSlider by remember(settings.qrisChimeVolume) { mutableFloatStateOf(settings.qrisChimeVolume) }

    DisposableEffect(Unit) {
        onDispose { QrisChimeSynthesizer.stopPreview() }
    }

    var recorderTargetPack by remember { mutableStateOf<VoicePackWithClips?>(null) }
    var showRecorderDialog by remember { mutableStateOf(false) }
    var showSystemPackDialog by remember { mutableStateOf(false) }
    var perClipImportTargetPack by remember { mutableStateOf<VoicePackWithClips?>(null) }
    var showPerClipImportDialog by remember { mutableStateOf(false) }
    var showLongImportDialog by remember { mutableStateOf(false) }
    var effectsTargetPack by remember { mutableStateOf<VoicePackWithClips?>(null) }

    var renamingPack by remember { mutableStateOf<VoicePackWithClips?>(null) }
    var deletingPack by remember { mutableStateOf<VoicePackWithClips?>(null) }
    var pendingExportPackId by remember { mutableStateOf<String?>(null) }

    fun markRightsAcceptedOnce() {
        rightsNoticeAcceptedOnce = true
        rightsPrefs.edit().putBoolean("accepted_once", true).apply()
    }

    fun runWithRightsNotice(action: () -> Unit) {
        if (rightsNoticeAcceptedOnce) {
            action()
        } else {
            pendingRightsAction = action
        }
    }

    fun shareRecordingScript() {
        val script = VoicePackComposer.buildPlainTextRecordingScript(prefixInput)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Naskah Rekaman Paket Suara QRIS (21 Klip)")
            putExtra(Intent.EXTRA_TEXT, script)
        }
        val opened = runCatching {
            context.startActivity(Intent.createChooser(intent, "Bagikan naskah rekaman"))
        }.isSuccess
        if (!opened) {
            scope.launch {
                snackbarHostState.showSnackbar("Tidak ada aplikasi untuk membagikan naskah", duration = SnackbarDuration.Short)
            }
        }
    }

    fun activatePackSafely(packWithClips: VoicePackWithClips) {
        val pack = packWithClips.pack
        scope.launch {
            val report = pipeline.voicePackManager.checkPackIntegrity(pack.id)
            if (report == null || !report.isComplete) {
                val missing = report?.missingOrCorruptKeys?.take(5)?.joinToString(", ").orEmpty()
                snackbarHostState.showSnackbar(
                    "Paket '${pack.name}' belum lengkap atau file klip rusak/hilang" +
                        if (missing.isNotEmpty()) " ($missing)." else ".",
                    duration = SnackbarDuration.Long
                )
                return@launch
            }
            if (VoiceSourceType.isImportedCustom(pack.sourceType) && !pack.rightsConfirmed) {
                pendingRightsAction = {
                    scope.launch {
                        pipeline.voicePackManager.setRightsConfirmed(pack.id, true)
                        settingsRepository.setQrisActiveVoicePackId(pack.id)
                        settingsRepository.setQrisVoiceSource(QrisVoiceSource.PACK)
                        snackbarHostState.showSnackbar(
                            "Hak suara dikonfirmasi & paket '${pack.name}' diaktifkan",
                            duration = SnackbarDuration.Short
                        )
                    }
                }
                return@launch
            }
            settingsRepository.setQrisActiveVoicePackId(pack.id)
            settingsRepository.setQrisVoiceSource(QrisVoiceSource.PACK)
            snackbarHostState.showSnackbar(
                "Paket '${pack.name}' diaktifkan",
                duration = SnackbarDuration.Short
            )
        }
    }

    LaunchedEffect(pipeline) {
        pipeline.voiceWarnings.collect { warning ->
            snackbarHostState.showSnackbar(warning, duration = SnackbarDuration.Short)
        }
    }

    val exportZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        val packId = pendingExportPackId
        pendingExportPackId = null
        if (uri != null && !packId.isNullOrBlank()) {
            scope.launch {
                val res = pipeline.voicePackManager.exportPackToZipUri(packId, uri)
                snackbarHostState.showSnackbar(
                    if (res.isSuccess) "Paket suara berhasil diekspor ke ZIP"
                    else "Gagal ekspor ZIP: ${res.exceptionOrNull()?.message ?: "kesalahan"}",
                    duration = SnackbarDuration.Short
                )
            }
        }
    }

    val importZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val res = pipeline.voicePackManager.importPackFromZipUri(uri)
                res.onSuccess { imported ->
                    pipeline.voicePackManager.checkPackIntegrity(imported.id)
                    if (imported.rightsConfirmed) {
                        settingsRepository.setQrisActiveVoicePackId(imported.id)
                        settingsRepository.setQrisVoiceSource(QrisVoiceSource.PACK)
                        snackbarHostState.showSnackbar(
                            "Paket '${imported.name}' diimpor dan diaktifkan",
                            duration = SnackbarDuration.Short
                        )
                    } else {
                        snackbarHostState.showSnackbar(
                            "Paket '${imported.name}' diimpor. Konfirmasi hak suara dulu sebelum mengaktifkan.",
                            duration = SnackbarDuration.Long
                        )
                    }
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(
                        "Gagal impor paket ZIP: ${err.message ?: "file tidak valid"}",
                        duration = SnackbarDuration.Long
                    )
                }
            }
        }
    }

    pendingRightsAction?.let { action ->
        VoiceRightsNoticeDialog(
            onDismiss = { pendingRightsAction = null },
            onConfirmed = {
                markRightsAcceptedOnce()
                pendingRightsAction = null
                action()
            }
        )
    }

    if (showRecorderDialog) {
        VoiceRecorderDialog(
            initialPack = recorderTargetPack,
            pipeline = pipeline,
            settingsRepository = settingsRepository,
            snackbarHostState = snackbarHostState,
            onDismiss = {
                showRecorderDialog = false
                recorderTargetPack = null
            }
        )
    }

    if (showSystemPackDialog) {
        SystemVoicePackDialog(
            defaultVoiceName = settings.qrisSystemVoiceName,
            defaultPrefix = prefixInput,
            defaultPitch = pitchSlider,
            defaultSpeed = speedSlider,
            pipeline = pipeline,
            settingsRepository = settingsRepository,
            snackbarHostState = snackbarHostState,
            onDismiss = { showSystemPackDialog = false }
        )
    }

    if (showPerClipImportDialog) {
        PerClipImportDialog(
            initialPack = perClipImportTargetPack,
            rightsConfirmedAtStart = rightsNoticeAcceptedOnce,
            pipeline = pipeline,
            settingsRepository = settingsRepository,
            snackbarHostState = snackbarHostState,
            onDismiss = {
                showPerClipImportDialog = false
                perClipImportTargetPack = null
            }
        )
    }

    if (showLongImportDialog) {
        LongRecordingImportDialog(
            rightsConfirmedAtStart = rightsNoticeAcceptedOnce,
            pipeline = pipeline,
            settingsRepository = settingsRepository,
            snackbarHostState = snackbarHostState,
            onDismiss = { showLongImportDialog = false }
        )
    }

    effectsTargetPack?.let { target ->
        VoiceEffectsDialog(
            target = target,
            pipeline = pipeline,
            onDismiss = { effectsTargetPack = null },
            onSaved = {
                effectsTargetPack = null
                scope.launch {
                    snackbarHostState.showSnackbar("Efek suara disimpan", duration = SnackbarDuration.Short)
                }
            }
        )
    }

    renamingPack?.let { target ->
        var newName by remember(target.pack.id) { mutableStateOf(target.pack.name) }
        AlertDialog(
            onDismissRequest = { renamingPack = null },
            containerColor = AppTheme.colors.background,
            title = { Text("Ubah Nama Paket Suara") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Nama paket") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("rename_voice_pack_input")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cleaned = newName.trim()
                        renamingPack = null
                        if (cleaned.isNotEmpty()) {
                            scope.launch { pipeline.voicePackManager.renamePack(target.pack.id, cleaned) }
                        }
                    }
                ) {
                    Text("Simpan", color = AppTheme.colors.primary, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingPack = null }) { Text("Batal") }
            }
        )
    }

    deletingPack?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingPack = null },
            containerColor = AppTheme.colors.background,
            title = { Text("Hapus Paket Suara?") },
            text = {
                Text(
                    "Paket '${target.pack.name}' beserta semua file audio di perangkat akan dihapus.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTheme.colors.onSurface
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val idToDelete = target.pack.id
                        deletingPack = null
                        scope.launch {
                            pipeline.voicePackManager.deletePack(idToDelete)
                            if (settings.qrisActiveVoicePackId == idToDelete) {
                                settingsRepository.setQrisActiveVoicePackId(null)
                                settingsRepository.setQrisVoiceSource(QrisVoiceSource.SYSTEM)
                            }
                            snackbarHostState.showSnackbar("Paket suara dihapus", duration = SnackbarDuration.Short)
                        }
                    }
                ) {
                    Text("Hapus", color = AppTheme.colors.danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingPack = null }) { Text("Batal") }
            }
        )
    }

    ReceiptCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("4. Suara", style = MaterialTheme.typography.titleMedium)

            // Source selector
            Text("Sumber suara:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InkFilterChip(
                    label = "Suara sistem",
                    selected = settings.qrisVoiceSource == QrisVoiceSource.SYSTEM,
                    onClick = {
                        scope.launch { settingsRepository.setQrisVoiceSource(QrisVoiceSource.SYSTEM) }
                    },
                    testTag = "voice_source_system_chip"
                )
                InkFilterChip(
                    label = "Paket suara",
                    selected = settings.qrisVoiceSource == QrisVoiceSource.PACK,
                    onClick = {
                        scope.launch { settingsRepository.setQrisVoiceSource(QrisVoiceSource.PACK) }
                    },
                    testTag = "voice_source_pack_chip"
                )
            }

            if (settings.qrisVoiceSource == QrisVoiceSource.PACK) {
                val activePack = voicePacks.firstOrNull { it.pack.id == settings.qrisActiveVoicePackId }
                val activeIssue = activePack?.let { integrityIssues[it.pack.id] }
                val activeReady = activePack != null &&
                    VoicePackComposer.allRequiredPresent(activePack.clips.map { it.clipKey }.toSet()) &&
                    activeIssue?.missingOrCorruptKeys.isNullOrEmpty() &&
                    (!VoiceSourceType.isImportedCustom(activePack.pack.sourceType) || activePack.pack.rightsConfirmed)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = AppTheme.shapes.card,
                    color = if (activeReady) AppTheme.colors.successContainer else AppTheme.colors.warningContainer,
                    border = BorderStroke(1.dp, if (activeReady) AppTheme.colors.success else AppTheme.colors.onSurface)
                ) {
                    Text(
                        text = if (activeReady && activePack != null) {
                            val fx = VoiceEffectsProcessor.formatEffectSummary(
                                activePack.pack.effectPreset,
                                activePack.pack.effectPitchSemitones
                            )
                            "Paket aktif: ${activePack.pack.name} • Efek: $fx (offline siap dipakai)"
                        } else {
                            "Paket suara belum aktif, belum lengkap 21/21, ada klip rusak, atau hak belum dikonfirmasi. Jika pembayaran masuk sekarang, suara otomatis beralih ke TTS sistem."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (activeReady) AppTheme.colors.success else AppTheme.colors.warning,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // System TTS controls
            ReceiptDivider()
            Text("Suara Sistem (Offline TTS)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

            val ttsLabel = when (ttsStatus) {
                TtsVoiceStatus.INDONESIAN_READY -> "Suara Bahasa Indonesia siap"
                TtsVoiceStatus.MISSING_INDONESIAN_VOICE -> "Suara Indonesia belum terpasang (fallback beep + diagnosa)"
                TtsVoiceStatus.UNAVAILABLE -> "TTS tidak tersedia (fallback beep + diagnosa)"
                TtsVoiceStatus.INITIALIZING -> "Memeriksa suara..."
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = AppTheme.shapes.card,
                color = if (ttsStatus == TtsVoiceStatus.INDONESIAN_READY) AppTheme.colors.successContainer else AppTheme.colors.dangerContainer,
                border = BorderStroke(1.dp, if (ttsStatus == TtsVoiceStatus.INDONESIAN_READY) AppTheme.colors.success else AppTheme.colors.danger)
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = ttsLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (ttsStatus == TtsVoiceStatus.INDONESIAN_READY) AppTheme.colors.success else AppTheme.colors.danger
                    )
                    if (!ttsEnginePkg.isNullOrBlank() || !ttsLocaleTag.isNullOrBlank()) {
                        Text(
                            text = "Mesin: ${ttsEnginePkg ?: "-"} • Locale: ${ttsLocaleTag ?: "-"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppTheme.colors.onSurfaceVariant
                        )
                    }
                    if (!ttsLastError.isNullOrBlank() && ttsStatus != TtsVoiceStatus.INDONESIAN_READY) {
                        Text(
                            text = ttsLastError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = AppTheme.colors.danger
                        )
                    }
                }
            }

            if (indonesianVoices.isNotEmpty()) {
                Text(
                    text = "Pilihan suara Bahasa Indonesia di perangkat:",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    indonesianVoices.take(8).forEach { voice ->
                        SystemVoiceRow(
                            voice = voice,
                            selected = settings.qrisSystemVoiceName == voice.name ||
                                (settings.qrisSystemVoiceName == null && indonesianVoices.firstOrNull()?.name == voice.name),
                            onSelect = {
                                scope.launch { settingsRepository.setQrisSystemVoiceName(voice.name) }
                            },
                            onListen = {
                                val sample = if (settings.qrisPrefixEnabled) {
                                    QrisNotificationParser.buildSpeechText(prefixInput, 15_000L)
                                } else {
                                    "${Terbilang.toWords(15_000L)} rupiah"
                                }
                                pipeline.ttsManager.testSystemVoice(
                                    voiceName = voice.name,
                                    pitch = pitchSlider,
                                    speed = speedSlider,
                                    sampleText = sample,
                                    minVolumeEnabled = settings.qrisMinVolumeEnabled
                                )
                            }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SecondaryInkButton(
                    text = "Muat ulang TTS",
                    onClick = { pipeline.ttsManager.reloadEngine() },
                    modifier = Modifier.weight(1f),
                    testTag = "reload_tts_engine_button"
                )
                SecondaryInkButton(
                    text = "Pengaturan TTS HP",
                    onClick = {
                        val opened = runCatching {
                            context.startActivity(Intent("com.android.settings.TTS_SETTINGS"))
                        }.isSuccess
                        if (!opened) {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    testTag = "open_device_tts_settings_button"
                )
            }

            SecondaryInkButton(
                text = "Tes Suara QRIS Penuh (Rp 15.000)",
                onClick = { pipeline.testAmountAnnouncement(amount = 15_000L) },
                modifier = Modifier.fillMaxWidth(),
                testTag = "test_qris_full_voice_button"
            )

            // Pitch & Speed sliders
            Text(
                text = "Nada suara (Pitch): ${String.format(Locale.US, "%.2fx", pitchSlider)}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Slider(
                value = pitchSlider,
                onValueChange = { pitchSlider = it },
                valueRange = 0.7f..1.4f,
                onValueChangeFinished = {
                    scope.launch { settingsRepository.setQrisVoicePitch(pitchSlider) }
                },
                colors = SliderDefaults.colors(thumbColor = AppTheme.colors.primary, activeTrackColor = AppTheme.colors.primary)
            )

            Text(
                text = "Kecepatan (Speed): ${String.format(Locale.US, "%.2fx", speedSlider)}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Slider(
                value = speedSlider,
                onValueChange = { speedSlider = it },
                valueRange = 0.7f..1.3f,
                onValueChangeFinished = {
                    scope.launch { settingsRepository.setQrisVoiceSpeed(speedSlider) }
                },
                colors = SliderDefaults.colors(thumbColor = AppTheme.colors.primary, activeTrackColor = AppTheme.colors.primary)
            )

            // Shared announcement options
            ReceiptDivider()
            Text("Opsi Pengumuman", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

            Row(
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text("Kalimat pembuka", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (settings.qrisPrefixEnabled) "Sebutkan pembuka sebelum nominal" else "Hanya sebutkan nominal rupiah",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.qrisPrefixEnabled,
                    onCheckedChange = { checked ->
                        scope.launch { settingsRepository.setQrisPrefixEnabled(checked) }
                    },
                    modifier = Modifier.testTag("toggle_qris_prefix_enabled")
                )
            }

            if (settings.qrisPrefixEnabled) {
                OutlinedTextField(
                    value = prefixInput,
                    onValueChange = onPrefixInputChange,
                    label = { Text("Kalimat pembuka") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text("Nada chime pembuka", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Putar nada pendek sebelum suara menyebutkan nominal.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.qrisChimeEnabled,
                    onCheckedChange = { checked ->
                        scope.launch { settingsRepository.setQrisChimeEnabled(checked) }
                    },
                    modifier = Modifier.testTag("toggle_qris_chime_enabled")
                )
            }

            if (settings.qrisChimeEnabled) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Pilih varian chime pembuka",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        QrisChimeSynthesizer.ALL_VARIANTS.forEach { variant ->
                            val isSelected = settings.qrisChimeVariant == variant.id
                            Surface(
                                onClick = {
                                    scope.launch { settingsRepository.setQrisChimeVariant(variant.id) }
                                    if (variant.id != "none") {
                                        QrisChimeSynthesizer.previewChime(context, variant.id, chimeVolumeSlider)
                                    }
                                },
                                shape = AppTheme.shapes.card,
                                color = if (isSelected) AppTheme.colors.primaryContainer else AppTheme.colors.surface,
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) AppTheme.colors.primary else AppTheme.colors.outlineVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("chime_variant_${variant.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = variant.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                            color = AppTheme.colors.onSurface
                                        )
                                        Text(
                                            text = variant.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AppTheme.colors.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (variant.id != "none") {
                                        IconButton(
                                            onClick = {
                                                QrisChimeSynthesizer.previewChime(context, variant.id, chimeVolumeSlider)
                                            },
                                            modifier = Modifier.testTag("preview_chime_${variant.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.PlayArrow,
                                                contentDescription = "Putar pratinjau ${variant.label}",
                                                tint = AppTheme.colors.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = "Volume Chime: ${(chimeVolumeSlider * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Slider(
                        value = chimeVolumeSlider,
                        onValueChange = { chimeVolumeSlider = it },
                        valueRange = 0.2f..1.0f,
                        onValueChangeFinished = {
                            scope.launch { settingsRepository.setQrisChimeVolume(chimeVolumeSlider) }
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = AppTheme.colors.primary,
                            activeTrackColor = AppTheme.colors.primary
                        ),
                        modifier = Modifier.testTag("slider_qris_chime_volume")
                    )

                    SecondaryInkButton(
                        text = "Tes Chime + Kalimat",
                        onClick = {
                            scope.launch {
                                settingsRepository.setQrisChimeVolume(chimeVolumeSlider)
                                pipeline.testAmountAnnouncement(amount = 15_000L)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "btn_test_chime_and_speech"
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text("Volume minimum kasir", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Naikkan sementara volume media ke minimal 75% saat pengumuman lalu kembalikan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.qrisMinVolumeEnabled,
                    onCheckedChange = { checked ->
                        scope.launch { settingsRepository.setQrisMinVolumeEnabled(checked) }
                    },
                    modifier = Modifier.testTag("toggle_qris_min_volume")
                )
            }

            Text("Ulangi pengumuman:", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 2, 3).forEach { count ->
                    InkFilterChip(
                        label = "${count}x",
                        selected = repeatCount == count,
                        onClick = { onRepeatCountChange(count) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PrimaryThumbButton(
                    text = "Simpan Suara",
                    onClick = {
                        scope.launch {
                            settingsRepository.setQrisSoundPrefix(prefixInput)
                            settingsRepository.setQrisSoundRepeatCount(repeatCount)
                            snackbarHostState.showSnackbar("Pengaturan suara disimpan", duration = SnackbarDuration.Short)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    testTag = "save_voice_settings_button"
                )
                SecondaryInkButton(
                    text = "Tes suara",
                    onClick = {
                        scope.launch {
                            settingsRepository.setQrisSoundPrefix(prefixInput)
                            settingsRepository.setQrisSoundRepeatCount(repeatCount)
                            pipeline.testAmountAnnouncement(15_000L)
                        }
                    },
                    modifier = Modifier.weight(0.75f),
                    testTag = "tes_suara_button"
                )
            }

            // Voice Pack Manager & DSP controls
            ReceiptDivider()
            Text("Paket Suara Offline", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                text = "Klip tersimpan lokal di perangkat saja (termasuk di Salinan lokal, tidak dikirim ke cloud backup). Jika paket tidak lengkap, suara otomatis fallback ke TTS sistem.",
                style = MaterialTheme.typography.bodySmall,
                color = AppTheme.colors.onSurfaceVariant
            )

            Text(
                text = "Penguat suara paket (Gain): ${String.format(Locale.US, "%.2fx", gainSlider)}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Slider(
                value = gainSlider,
                onValueChange = { gainSlider = it },
                valueRange = 1.0f..2.0f,
                onValueChangeFinished = {
                    scope.launch { settingsRepository.setQrisVoiceGain(gainSlider) }
                },
                colors = SliderDefaults.colors(thumbColor = AppTheme.colors.primary, activeTrackColor = AppTheme.colors.primary)
            )

            val roundedGap = (gapSlider / 10f).roundToInt() * 10
            Text(
                text = "Jeda antar klip paket: $roundedGap ms",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Slider(
                value = gapSlider,
                onValueChange = { gapSlider = it },
                valueRange = 0f..200f,
                onValueChangeFinished = {
                    val snapped = ((gapSlider / 10f).roundToInt() * 10).coerceIn(0, 200)
                    gapSlider = snapped.toFloat()
                    scope.launch { settingsRepository.setQrisGapMs(snapped) }
                },
                colors = SliderDefaults.colors(thumbColor = AppTheme.colors.primary, activeTrackColor = AppTheme.colors.primary)
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PrimaryThumbButton(
                    text = "Rekam Suara Saya",
                    onClick = {
                        recorderTargetPack = null
                        showRecorderDialog = true
                    },
                    testTag = "open_voice_recorder_button"
                )
                SecondaryInkButton(
                    text = "Paket dari Suara HP",
                    onClick = { showSystemPackDialog = true },
                    testTag = "open_system_voice_pack_builder_button"
                )
                SecondaryInkButton(
                    text = "Impor Per Klip",
                    onClick = {
                        runWithRightsNotice {
                            perClipImportTargetPack = null
                            showPerClipImportDialog = true
                        }
                    },
                    testTag = "open_per_clip_import_button"
                )
                SecondaryInkButton(
                    text = "Satu Rekaman Panjang",
                    onClick = {
                        runWithRightsNotice {
                            showLongImportDialog = true
                        }
                    },
                    testTag = "open_long_import_button"
                )
                SecondaryInkButton(
                    text = "Bagikan Naskah",
                    onClick = {
                        runWithRightsNotice {
                            shareRecordingScript()
                        }
                    },
                    testTag = "share_recording_script_button"
                )
                SecondaryInkButton(
                    text = "Impor ZIP Paket",
                    onClick = {
                        runWithRightsNotice {
                            importZipLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                        }
                    },
                    testTag = "import_voice_pack_zip_button"
                )
            }

            if (voicePacks.isEmpty()) {
                Text(
                    text = "Belum ada paket suara tersimpan di perangkat ini.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    voicePacks.forEach { packWithClips ->
                        VoicePackRowCard(
                            packWithClips = packWithClips,
                            isActive = settings.qrisActiveVoicePackId == packWithClips.pack.id,
                            integrityReport = integrityIssues[packWithClips.pack.id],
                            onActivate = { activatePackSafely(packWithClips) },
                            onTestAmount = { amount ->
                                pipeline.testAmountAnnouncement(
                                    amount = amount,
                                    overrideSource = QrisVoiceSource.PACK,
                                    overridePackId = packWithClips.pack.id
                                )
                            },
                            onEffects = { effectsTargetPack = packWithClips },
                            onRename = { renamingPack = packWithClips },
                            onRepairOrContinue = {
                                when {
                                    VoiceSourceType.isImportedCustom(packWithClips.pack.sourceType) -> {
                                        perClipImportTargetPack = packWithClips
                                        showPerClipImportDialog = true
                                    }
                                    packWithClips.pack.sourceType != VoiceSourceType.GEMINI -> {
                                        recorderTargetPack = packWithClips
                                        showRecorderDialog = true
                                    }
                                    else -> {
                                        scope.launch {
                                            val report = pipeline.voicePackManager.checkPackIntegrity(packWithClips.pack.id)
                                            val msg = if (report?.isComplete == true) {
                                                "Semua file klip paket lama utuh."
                                            } else {
                                                "Klip hilang/rusak: ${report?.missingOrCorruptKeys?.joinToString(", ").orEmpty()}"
                                            }
                                            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Long)
                                        }
                                    }
                                }
                            },
                            onExportZip = {
                                pendingExportPackId = packWithClips.pack.id
                                val safeName = packWithClips.pack.name
                                    .replace(SAFE_PACK_FILENAME_REGEX, "_")
                                    .ifBlank { "paket_suara" }
                                exportZipLauncher.launch("$safeName.zip")
                            },
                            onDelete = { deletingPack = packWithClips }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SystemVoiceRow(
    voice: SystemTtsVoiceInfo,
    selected: Boolean,
    onSelect: () -> Unit,
    onListen: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .border(1.dp, if (selected) AppTheme.colors.primary else AppTheme.colors.onSurface, AppTheme.shapes.card)
            .background(if (selected) AppTheme.colors.successContainer else AppTheme.colors.surface, AppTheme.shapes.card)
            .clickable(onClick = onSelect)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = voice.displayLabel,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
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
        SecondaryInkButton(
            text = "Dengar",
            onClick = onListen,
            testTag = "listen_system_voice_${voice.name.take(12)}"
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoicePackRowCard(
    packWithClips: VoicePackWithClips,
    isActive: Boolean,
    integrityReport: PackIntegrityReport?,
    onActivate: () -> Unit,
    onTestAmount: (Long) -> Unit,
    onEffects: () -> Unit,
    onRename: () -> Unit,
    onRepairOrContinue: () -> Unit,
    onExportZip: () -> Unit,
    onDelete: () -> Unit
) {
    val pack = packWithClips.pack
    val keys = packWithClips.clips.map { it.clipKey }.toSet()
    val requiredDone = VoicePackComposer.REQUIRED_KEYS.count { it in keys }
    val totalRequired = VoicePackComposer.REQUIRED_KEYS.size
    val isComplete = requiredDone == totalRequired
    val extraAmountCount = keys.count { it.startsWith("AMOUNT_") }
    val sourceLabel = VoiceSourceType.displayLabel(pack.sourceType)
    val stateLabel = if (isComplete) "Lengkap" else "Draf $requiredDone/$totalRequired"
    val rightsOk = !VoiceSourceType.isImportedCustom(pack.sourceType) || pack.rightsConfirmed
    val rightsLabel = if (rightsOk) "Hak terkonfirmasi" else "Perlu konfirmasi hak"
    val effectSummary = VoiceEffectsProcessor.formatEffectSummary(pack.effectPreset, pack.effectPitchSemitones)
    val missingKeys = integrityReport?.missingOrCorruptKeys.orEmpty()

    Surface(
        modifier = Modifier.fillMaxWidth().testTag("voice_pack_card_${pack.id}"),
        shape = AppTheme.shapes.card,
        color = if (isActive) AppTheme.colors.successContainer else AppTheme.colors.surface,
        border = BorderStroke(1.5.dp, if (isActive) AppTheme.colors.success else AppTheme.colors.onSurface)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pack.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = AppTheme.colors.onSurface
                    )
                    Text(
                        text = "$sourceLabel • $stateLabel" +
                            if (extraAmountCount > 0) " (+$extraAmountCount nominal)" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isComplete) AppTheme.colors.success else AppTheme.colors.warning,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "$rightsLabel • Efek: $effectSummary",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (rightsOk) AppTheme.colors.onSurfaceVariant else AppTheme.colors.danger
                    )
                }
                if (isActive) {
                    Text(
                        text = "AKTIF",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = AppTheme.colors.success
                    )
                }
            }

            if (missingKeys.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = AppTheme.shapes.card,
                    color = AppTheme.colors.dangerContainer,
                    border = BorderStroke(1.dp, AppTheme.colors.danger)
                ) {
                    Text(
                        text = "Peringatan: ${missingKeys.size} klip hilang/rusak (${missingKeys.take(6).joinToString(", ")}). Ketuk \"Perbaiki klip\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTheme.colors.danger,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            if (isComplete && missingKeys.isEmpty()) {
                Text(
                    text = "Tes nominal:",
                    style = MaterialTheme.typography.labelMedium,
                    color = AppTheme.colors.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        15_000L to "15.000",
                        125_500L to "125.500",
                        1_250_000L to "1.250.000"
                    ).forEach { (amt, label) ->
                        SecondaryInkButton(
                            text = label,
                            onClick = { onTestAmount(amt) },
                            testTag = "test_amount_${pack.id}_$amt"
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!isActive) {
                    SecondaryInkButton(
                        text = "Aktifkan",
                        onClick = onActivate,
                        enabled = isComplete
                    )
                }
                SecondaryInkButton(
                    text = "Efek suara",
                    onClick = onEffects,
                    testTag = "voice_effects_${pack.id}"
                )
                SecondaryInkButton(
                    text = if (isComplete && missingKeys.isEmpty() && pack.sourceType != VoiceSourceType.GEMINI) {
                        "Edit/Tambah"
                    } else {
                        "Perbaiki klip"
                    },
                    onClick = onRepairOrContinue,
                    testTag = "repair_voice_pack_${pack.id}"
                )
                SecondaryInkButton(
                    text = "Ubah nama",
                    onClick = onRename
                )
                if (isComplete && missingKeys.isEmpty()) {
                    SecondaryInkButton(
                        text = "Ekspor ZIP",
                        onClick = onExportZip
                    )
                }
                SecondaryInkButton(
                    text = "Hapus",
                    contentColor = AppTheme.colors.danger,
                    onClick = onDelete
                )
            }
        }
    }
}

private val SAFE_PACK_FILENAME_REGEX = Regex("[^a-zA-Z0-9._-]")
