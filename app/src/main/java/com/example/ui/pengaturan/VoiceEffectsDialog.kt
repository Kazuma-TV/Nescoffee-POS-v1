package com.example.ui.pengaturan

import com.example.ui.theme.AppTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.VoiceEffectPreset
import com.example.data.local.entity.VoicePackWithClips
import com.example.data.qris.QrisNotificationPipeline
import com.example.data.qris.VoiceEffectsProcessor
import com.example.ui.components.InkFilterChip
import com.example.ui.components.SecondaryInkButton
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Non-destructive per-pack playback effects dialog (`NORMAL`, `BERAT`, `RINGAN`, `KECIL`, `ROBOT`
 * + pitch slider `-6..+6` semitones + live nominal preview buttons). Never alters stored PCM files.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceEffectsDialog(
    target: VoicePackWithClips,
    pipeline: QrisNotificationPipeline,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var preset by remember(target.pack.id) { mutableStateOf(target.pack.effectPreset) }
    var semitones by remember(target.pack.id) { mutableIntStateOf(target.pack.effectPitchSemitones) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppTheme.colors.background,
        title = { Text("Efek Suara: ${target.pack.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Efek diterapkan saat pemutaran saja (tidak mengubah file klip asli). Perubahan nada juga mengubah kecepatan suara.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant
                )

                Text("Preset Efek:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VoiceEffectPreset.ALL.forEach { p ->
                        InkFilterChip(
                            label = VoiceEffectPreset.label(p),
                            selected = preset == p,
                            onClick = {
                                preset = p
                                semitones = VoiceEffectPreset.defaultPitchSemitones(p).coerceIn(-6, 6)
                            },
                            testTag = "effect_preset_$p"
                        )
                    }
                }

                Text(
                    text = "Geser Nada (Pitch): ${if (semitones > 0) "+$semitones" else "$semitones"} semitone",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Slider(
                    value = semitones.toFloat(),
                    onValueChange = { semitones = it.roundToInt().coerceIn(-6, 6) },
                    valueRange = -6f..6f,
                    steps = 11,
                    colors = SliderDefaults.colors(thumbColor = AppTheme.colors.primary, activeTrackColor = AppTheme.colors.primary)
                )

                Text("Tes Nominal dengan Efek:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(15_000L to "15rb", 125_500L to "125,5rb", 1_250_000L to "1,25jt").forEach { (amt, lbl) ->
                        SecondaryInkButton(
                            text = lbl,
                            onClick = {
                                scope.launch {
                                    val files = pipeline.voicePackManager.resolveClipFilesForAmount(
                                        packId = target.pack.id,
                                        amount = amt,
                                        includePrefix = true
                                    ) ?: return@launch
                                    pipeline.pcmAudioEngine.playClipFilesBlocking(
                                        clipFiles = files,
                                        repeatCount = 1,
                                        includeChime = false,
                                        gapMs = 60,
                                        gain = 1.25f,
                                        minVolumeEnabled = false,
                                        effectPreset = preset,
                                        effectPitchSemitones = if (preset == VoiceEffectPreset.KECIL && semitones == 6) 7 else semitones
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val savedSemi = if (preset == VoiceEffectPreset.KECIL && semitones == 6) 7 else semitones
                    scope.launch {
                        pipeline.voicePackManager.setEffects(target.pack.id, preset, savedSemi)
                        onSaved()
                    }
                },
                modifier = Modifier.testTag("save_voice_effects_button")
            ) {
                Text("Simpan", color = AppTheme.colors.primary, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}
