package com.example.data.qris

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Warnings raised during audio clip processing that still allow the user to choose "Simpan juga".
 */
enum class ClipWarningKind(val message: String) {
    TOO_SHORT("Durasi terlalu pendek (< 0,15 detik)."),
    TOO_QUIET("Suara terlalu pelan, dekatkan mikrofon jika kurang jelas."),
    CLIPPED("Suara terlalu keras / pecah (clipping).")
}

sealed interface RecordingProcessResult {
    data class Accepted(
        val samples: ShortArray,
        val durationMs: Int,
        val rmsDbfs: Double,
        val peakDbfs: Double,
        val warnings: List<ClipWarningKind> = emptyList()
    ) : RecordingProcessResult {
        val quietWarning: Boolean get() = ClipWarningKind.TOO_QUIET in warnings
        val clippedWarning: Boolean get() = ClipWarningKind.CLIPPED in warnings
        val tooShortWarning: Boolean get() = ClipWarningKind.TOO_SHORT in warnings
        val hasWarnings: Boolean get() = warnings.isNotEmpty()
    }

    /** Hard rejection: input is completely empty, all-zero, or below the silence floor. */
    data object SilentOrEmpty : RecordingProcessResult
}

/**
 * Pure Kotlin DSP helpers for 24,000 Hz 16-bit mono signed little-endian PCM.
 */
object PcmAudioProcessor {
    const val SAMPLE_RATE = 24_000
    const val RECORD_SAMPLE_RATE = 44_100
    const val TRIM_THRESHOLD_DBFS = -45.0
    const val TRIM_PADDING_MS = 20
    const val MIN_VALID_DURATION_MS = 150
    const val TARGET_PEAK_DBFS = -3.0
    const val QUIET_WARNING_RMS_DBFS = -32.0
    const val CLIP_SAMPLE_THRESHOLD = 32_600
    const val CLIP_MAX_RATIO = 0.005

    fun bytesLeToShorts(bytes: ByteArray): ShortArray {
        val count = bytes.size / 2
        val out = ShortArray(count)
        for (i in 0 until count) {
            val lo = bytes[i * 2].toInt() and 0xFF
            val hi = bytes[i * 2 + 1].toInt()
            out[i] = ((hi shl 8) or lo).toShort()
        }
        return out
    }

    fun shortsToBytesLe(samples: ShortArray): ByteArray {
        val out = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val s = samples[i].toInt()
            out[i * 2] = (s and 0xFF).toByte()
            out[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
        }
        return out
    }

    fun downmixToMono(interleaved: ShortArray, channels: Int): ShortArray {
        if (channels <= 1 || interleaved.isEmpty()) return interleaved
        val frames = interleaved.size / channels
        val out = ShortArray(frames)
        for (f in 0 until frames) {
            var sum = 0
            val base = f * channels
            for (c in 0 until channels) {
                sum += interleaved[base + c].toInt()
            }
            out[f] = (sum / channels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    fun resampleMonoLinear(samples: ShortArray, srcRate: Int, dstRate: Int): ShortArray {
        if (samples.isEmpty() || srcRate <= 0 || dstRate <= 0 || srcRate == dstRate) {
            return samples
        }
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val dstLen = ((samples.size.toDouble() / ratio).roundToInt()).coerceAtLeast(1)
        val out = ShortArray(dstLen)
        val lastIdx = samples.size - 1
        for (i in 0 until dstLen) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, lastIdx)
            val idx1 = (idx0 + 1).coerceAtMost(lastIdx)
            val frac = srcPos - idx0
            val interpolated = samples[idx0] * (1.0 - frac) + samples[idx1] * frac
            out[i] = interpolated.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    /**
     * Decodes a WAV RIFF container or raw L16 LE PCM payload to 24 kHz mono PCM16.
     */
    fun decodeWavOrRawPcmTo24k(data: ByteArray, defaultSampleRate: Int = SAMPLE_RATE): ShortArray {
        if (data.size < 4) return ShortArray(0)
        val isRiffWav = data.size >= 44 &&
            data[0] == 'R'.code.toByte() &&
            data[1] == 'I'.code.toByte() &&
            data[2] == 'F'.code.toByte() &&
            data[3] == 'F'.code.toByte()

        if (isRiffWav) {
            val channels = (((data[23].toInt() and 0xFF) shl 8) or (data[22].toInt() and 0xFF)).coerceAtLeast(1)
            val rate = (data[24].toInt() and 0xFF) or
                ((data[25].toInt() and 0xFF) shl 8) or
                ((data[26].toInt() and 0xFF) shl 16) or
                ((data[27].toInt() and 0xFF) shl 24)
            var offset = 12
            var pcmStart = 44
            var pcmSize = data.size - 44
            while (offset + 8 <= data.size) {
                val chunkId = String(data, offset, 4, Charsets.US_ASCII)
                val chunkLen = (data[offset + 4].toInt() and 0xFF) or
                    ((data[offset + 5].toInt() and 0xFF) shl 8) or
                    ((data[offset + 6].toInt() and 0xFF) shl 16) or
                    ((data[offset + 7].toInt() and 0xFF) shl 24)
                if (chunkId == "data") {
                    pcmStart = offset + 8
                    pcmSize = chunkLen.coerceAtMost(data.size - pcmStart).coerceAtLeast(0)
                    break
                }
                if (chunkLen < 0) break
                offset += 8 + chunkLen + (chunkLen and 1)
            }
            val rawSlice = data.copyOfRange(pcmStart, (pcmStart + pcmSize).coerceAtMost(data.size))
            val interleaved = bytesLeToShorts(rawSlice)
            val mono = downmixToMono(interleaved, channels)
            return resampleMonoLinear(mono, rate.takeIf { it > 0 } ?: defaultSampleRate, SAMPLE_RATE)
        }

        val shorts = bytesLeToShorts(data)
        return resampleMonoLinear(shorts, defaultSampleRate, SAMPLE_RATE)
    }

    fun computeRmsAndPeakDbfs(samples: ShortArray): Pair<Double, Double> {
        if (samples.isEmpty()) return -120.0 to -120.0
        var sumSq = 0.0
        var peak = 0
        for (s in samples) {
            val v = s.toDouble()
            sumSq += v * v
            val a = abs(s.toInt())
            if (a > peak) peak = a
        }
        val rmsNorm = sqrt(sumSq / samples.size) / 32768.0
        val peakNorm = peak / 32768.0
        val rmsDb = if (rmsNorm <= 1e-6) -120.0 else 20.0 * log10(rmsNorm)
        val peakDb = if (peakNorm <= 1e-6) -120.0 else 20.0 * log10(peakNorm)
        return rmsDb to peakDb
    }

    fun amplitudeForDbfs(dbfs: Double): Int =
        (10.0.pow(dbfs / 20.0) * 32768.0).roundToInt().coerceIn(1, 32767)

    /**
     * Trims leading/trailing silence (~ -45 dBFS + 20ms pad), safely normalizes peak to -3 dBFS
     * (never divides by zero), rejects all-zero/near-silent signals, and reports warnings for
     * too-short (<150ms), too-quiet, or clipped audio so the UI can offer "Rekam ulang" or "Simpan juga".
     */
    fun trimSilenceAndNormalize(
        rawSamples: ShortArray,
        sampleRate: Int = SAMPLE_RATE
    ): RecordingProcessResult {
        if (rawSamples.isEmpty()) return RecordingProcessResult.SilentOrEmpty

        val threshold = amplitudeForDbfs(TRIM_THRESHOLD_DBFS)
        var firstActive = -1
        var lastActive = -1
        var activeCount = 0
        var clippedCount = 0
        var maxRawAbs = 0
        for (i in rawSamples.indices) {
            val a = abs(rawSamples[i].toInt())
            if (a > maxRawAbs) maxRawAbs = a
            if (a >= threshold) {
                activeCount++
                if (firstActive == -1) firstActive = i
                lastActive = i
            }
            if (a >= CLIP_SAMPLE_THRESHOLD) {
                clippedCount++
            }
        }
        if (maxRawAbs == 0 || activeCount == 0 || firstActive == -1 || lastActive < firstActive) {
            return RecordingProcessResult.SilentOrEmpty
        }

        val padSamples = (sampleRate * TRIM_PADDING_MS) / 1000
        val start = (firstActive - padSamples).coerceAtLeast(0)
        val endInclusive = (lastActive + padSamples).coerceAtMost(rawSamples.size - 1)
        val trimmed = rawSamples.copyOfRange(start, endInclusive + 1)

        val durationMs = ((trimmed.size.toLong() * 1000L) / sampleRate).toInt().coerceAtLeast(1)
        val (preNormRmsDb, _) = computeRmsAndPeakDbfs(trimmed)

        val warnings = mutableListOf<ClipWarningKind>()
        if (durationMs < MIN_VALID_DURATION_MS) {
            warnings.add(ClipWarningKind.TOO_SHORT)
        }
        if (clippedCount >= 5 && clippedCount.toDouble() / activeCount.toDouble() >= CLIP_MAX_RATIO) {
            warnings.add(ClipWarningKind.CLIPPED)
        }
        if (preNormRmsDb < QUIET_WARNING_RMS_DBFS) {
            warnings.add(ClipWarningKind.TOO_QUIET)
        }

        // Normalize peak safely to -3 dBFS
        var maxAbs = 0
        for (s in trimmed) {
            val a = abs(s.toInt())
            if (a > maxAbs) maxAbs = a
        }
        val normalized = if (maxAbs > 0) {
            val targetPeak = amplitudeForDbfs(TARGET_PEAK_DBFS).toDouble()
            val scale = targetPeak / maxAbs.toDouble()
            ShortArray(trimmed.size) { i ->
                (trimmed[i] * scale).roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
        } else {
            return RecordingProcessResult.SilentOrEmpty
        }

        // Brief 5ms linear fade-in/out to prevent clicks at splice boundaries
        val fadeSamples = ((sampleRate * 5) / 1000).coerceAtMost(normalized.size / 4)
        for (i in 0 until fadeSamples) {
            val gain = i.toDouble() / fadeSamples.toDouble()
            normalized[i] = (normalized[i] * gain).roundToInt().toShort()
            val tailIdx = normalized.size - 1 - i
            normalized[tailIdx] = (normalized[tailIdx] * gain).roundToInt().toShort()
        }

        val (finalRmsDb, finalPeakDb) = computeRmsAndPeakDbfs(normalized)
        return RecordingProcessResult.Accepted(
            samples = normalized,
            durationMs = durationMs,
            rmsDbfs = finalRmsDb,
            peakDbfs = finalPeakDb,
            warnings = warnings
        )
    }

    /**
     * Applies software gain (1.0..2.0) with a smooth tanh soft knee limiter above 0.85 full-scale
     * so voice packs sound louder without harsh digital clipping.
     */
    fun applyGainAndSoftLimiter(samples: ShortArray, gain: Float): ShortArray {
        val g = gain.coerceIn(1.0f, 2.0f).toDouble()
        if (g <= 1.001) return samples
        val knee = 0.85
        val headroom = 1.0 - knee
        val out = ShortArray(samples.size)
        for (i in samples.indices) {
            val x = (samples[i].toDouble() / 32768.0) * g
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

    fun formatDurationSecondsId(durationMs: Int): String {
        val tenths = (durationMs / 100.0).roundToInt().coerceAtLeast(1)
        val whole = tenths / 10
        val frac = tenths % 10
        return "$whole,$frac detik"
    }

    fun generateSilenceSamples(durationMs: Int, sampleRate: Int = SAMPLE_RATE): ShortArray {
        val count = ((sampleRate.toLong() * durationMs.coerceAtLeast(0)) / 1000L).toInt()
        return ShortArray(count)
    }

    /** Pleasant 2-tone ascending notification chime (A5 -> D6, ~280ms total) at 24kHz mono PCM. */
    fun generateChimePcm24k(): ShortArray {
        val tone1Ms = 110
        val tone2Ms = 170
        val s1 = (SAMPLE_RATE * tone1Ms) / 1000
        val s2 = (SAMPLE_RATE * tone2Ms) / 1000
        val out = ShortArray(s1 + s2)
        val f1 = 880.0
        val f2 = 1174.66
        for (i in 0 until s1) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = sin(PI * i / s1).coerceAtLeast(0.0) * exp(-t * 6.0)
            out[i] = (sin(2.0 * PI * f1 * t) * env * 14_000.0).roundToInt().toShort()
        }
        for (i in 0 until s2) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = (i.toDouble() / (SAMPLE_RATE * 0.008)).coerceAtMost(1.0) * exp(-t * 10.0)
            out[s1 + i] = (sin(2.0 * PI * f2 * t) * env * 15_500.0).roundToInt().toShort()
        }
        return out
    }

    fun generateFallbackBeepPcm24k(): ShortArray {
        val ms = 220
        val total = (SAMPLE_RATE * ms) / 1000
        val out = ShortArray(total)
        val freq = 987.77
        val fade = (SAMPLE_RATE * 10) / 1000
        for (i in 0 until total) {
            val env = when {
                i < fade -> i.toDouble() / fade
                i > total - fade -> (total - i).toDouble() / fade
                else -> 1.0
            }.coerceIn(0.0, 1.0)
            val t = i.toDouble() / SAMPLE_RATE
            out[i] = (sin(2.0 * PI * freq * t) * env * 16_000.0).roundToInt().toShort()
        }
        return out
    }
}
