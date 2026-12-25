package com.example.data.qris

import com.example.data.local.entity.VoiceEffectPreset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Pure Kotlin non-destructive voice effects applied at playback time only (never modifies stored PCM files).
 *
 * Presets:
 * - NORMAL (0 semitones)
 * - BERAT (-4 semitones)
 * - RINGAN (+4 semitones)
 * - KECIL (+7 semitones)
 * - ROBOT (60 Hz ring modulation + optional pitch semitones)
 *
 * Pitch shifting uses linear resampling, so tempo changes naturally with pitch
 * (e.g., -4 semitones makes the clip ~2^(4/12) ≈ 1.26x longer).
 * Always applies a smooth soft limiter so output never wraps or clips.
 */
object VoiceEffectsProcessor {

    const val ROBOT_MOD_FREQ_HZ = 60.0
    const val MIN_PITCH_SEMITONES = -6
    const val MAX_PITCH_SEMITONES = 6

    fun resolveEffectiveSemitones(preset: String, customSemitones: Int): Int =
        when (preset) {
            VoiceEffectPreset.BERAT -> if (customSemitones != 0) customSemitones.coerceIn(MIN_PITCH_SEMITONES, MAX_PITCH_SEMITONES) else -4
            VoiceEffectPreset.RINGAN -> if (customSemitones != 0) customSemitones.coerceIn(MIN_PITCH_SEMITONES, MAX_PITCH_SEMITONES) else 4
            VoiceEffectPreset.KECIL -> if (customSemitones != 0) customSemitones.coerceIn(MIN_PITCH_SEMITONES, 7) else 7
            VoiceEffectPreset.ROBOT -> customSemitones.coerceIn(MIN_PITCH_SEMITONES, MAX_PITCH_SEMITONES)
            else -> customSemitones.coerceIn(MIN_PITCH_SEMITONES, MAX_PITCH_SEMITONES)
        }

    fun applyEffect(
        samples: ShortArray,
        preset: String,
        pitchSemitones: Int,
        sampleRate: Int = PcmAudioProcessor.SAMPLE_RATE
    ): ShortArray {
        if (samples.isEmpty()) return samples
        val semitones = resolveEffectiveSemitones(preset, pitchSemitones)
        var out = if (semitones != 0) {
            val pitchRatio = 2.0.pow(semitones.toDouble() / 12.0)
            // Lower pitch (ratio < 1) -> step smaller -> output longer (~1 / ratio = 2^(-semitones/12))
            val dstLen = (samples.size.toDouble() / pitchRatio).roundToInt().coerceAtLeast(1)
            val pitched = ShortArray(dstLen)
            val lastIdx = samples.size - 1
            for (i in 0 until dstLen) {
                val srcPos = i * pitchRatio
                val idx0 = srcPos.toInt().coerceIn(0, lastIdx)
                val idx1 = (idx0 + 1).coerceAtMost(lastIdx)
                val frac = srcPos - idx0
                val interpolated = samples[idx0] * (1.0 - frac) + samples[idx1] * frac
                pitched[i] = interpolated.roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
            pitched
        } else {
            samples.copyOf()
        }

        if (preset == VoiceEffectPreset.ROBOT) {
            val modulated = ShortArray(out.size)
            for (i in out.indices) {
                val t = i.toDouble() / sampleRate.toDouble()
                val carrier = sin(2.0 * PI * ROBOT_MOD_FREQ_HZ * t)
                // Blend 75% ring-mod + 25% dry for clear intelligibility on shop speakers
                val mixed = out[i].toDouble() * (0.25 + 0.75 * carrier)
                modulated[i] = mixed.roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
            out = modulated
        }

        return softLimit(out)
    }

    fun formatEffectSummary(preset: String, semitones: Int): String {
        val label = VoiceEffectPreset.label(preset)
        val eff = resolveEffectiveSemitones(preset, semitones)
        return when {
            preset == VoiceEffectPreset.NORMAL && eff == 0 -> "Normal"
            eff == 0 -> label
            eff > 0 -> "$label (+$eff)"
            else -> "$label ($eff)"
        }
    }

    private fun softLimit(samples: ShortArray): ShortArray {
        val knee = 0.85
        val headroom = 1.0 - knee
        val out = ShortArray(samples.size)
        for (i in samples.indices) {
            val x = samples[i].toDouble() / 32768.0
            val absX = abs(x)
            val shaped = if (absX <= knee) {
                x
            } else {
                val compressed = knee + headroom * tanh((absX - knee) / headroom)
                if (x >= 0.0) compressed else -compressed
            }
            out[i] = (shaped * 32767.0).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return out
    }
}
