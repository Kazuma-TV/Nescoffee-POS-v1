package com.example.data.qris

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.abs

sealed interface MicTestResult {
    data class Success(val peakLevel: Float, val peakDbfs: Double, val audioSourceLabel: String) : MicTestResult
    data class Error(val message: String) : MicTestResult
}

sealed interface RawRecordOutcome {
    data class Captured(val processResult: RecordingProcessResult, val rawDurationMs: Long) : RawRecordOutcome
    data class Error(val message: String) : RawRecordOutcome
}

/**
 * Manual own-voice recorder using fallback audio sources (MIC -> VOICE_RECOGNITION -> DEFAULT)
 * at 44,100 Hz mono PCM16 (resampled to 24,000 Hz).
 * NO silence-based auto-stop: recording stops when user releases/taps Stop or hits the 5-second cap.
 * Rejects accidental short taps (< 500 ms) via [VoiceRecorderValidator].
 */
class VoicePackRecorder {

    @Volatile
    private var stopRequested = false

    fun stopNow() {
        stopRequested = true
    }

    /**
     * 3-second live microphone check with source fallback, level callback, and explicit diagnostics.
     */
    @SuppressLint("MissingPermission")
    suspend fun testMicrophone(
        durationMs: Int = MIC_TEST_DURATION_MS,
        onLevelChanged: (Float) -> Unit = {}
    ): MicTestResult = withContext(Dispatchers.IO) {
        stopRequested = false
        val rate = resolveCaptureSampleRate()
            ?: return@withContext MicTestResult.Error(
                "Ukuran buffer mikrofon tidak valid pada perangkat ini."
            )
        val minBuf = AudioRecord.getMinBufferSize(
            rate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            return@withContext MicTestResult.Error(
                "Gagal membaca konfigurasi buffer mikrofon (kode $minBuf)."
            )
        }

        val bufBytes = (minBuf * 2).coerceAtLeast(rate / 5 * 2)
        val opened = openRecorderWithFallback(rate, bufBytes)
            ?: return@withContext MicTestResult.Error(
                "Mikrofon gagal dibuka pada semua sumber audio (MIC/VOICE_RECOGNITION/DEFAULT). Pastikan izin diberikan dan tidak dipakai aplikasi lain."
            )

        val recorder = opened.first
        val sourceLabel = opened.second
        try {
            try {
                recorder.startRecording()
            } catch (se: SecurityException) {
                return@withContext MicTestResult.Error("Izin mikrofon ditolak.")
            } catch (ise: IllegalStateException) {
                return@withContext MicTestResult.Error(
                    "Mikrofon sedang dipakai aplikasi lain."
                )
            }

            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                return@withContext MicTestResult.Error(
                    "Mikrofon tidak dapat mulai merekam. Kemungkinan sedang dipakai aplikasi lain."
                )
            }

            val readBuf = ShortArray((minBuf / 2).coerceAtLeast(512))
            var overallPeak = 0
            var totalSamples = 0L
            val startedAt = System.currentTimeMillis()
            while (isActive && !stopRequested && (System.currentTimeMillis() - startedAt) < durationMs) {
                val n = recorder.read(readBuf, 0, readBuf.size)
                when {
                    n > 0 -> {
                        totalSamples += n
                        var framePeak = 0
                        for (i in 0 until n) {
                            val a = abs(readBuf[i].toInt())
                            if (a > framePeak) framePeak = a
                        }
                        if (framePeak > overallPeak) overallPeak = framePeak
                        onLevelChanged((framePeak.toFloat() / 32767f).coerceIn(0f, 1f))
                    }
                    n == AudioRecord.ERROR_INVALID_OPERATION || n == AudioRecord.ERROR_DEAD_OBJECT -> {
                        return@withContext MicTestResult.Error(
                            "Mikrofon terputus atau sedang dipakai aplikasi lain."
                        )
                    }
                }
            }
            runCatching { recorder.stop() }
            if (totalSamples == 0L) {
                return@withContext MicTestResult.Error(
                    "Mikrofon sedang dipakai aplikasi lain (tidak ada data masuk)."
                )
            }
            val silenceFloor = PcmAudioProcessor.amplitudeForDbfs(PcmAudioProcessor.TRIM_THRESHOLD_DBFS)
            if (overallPeak < silenceFloor) {
                return@withContext MicTestResult.Error(
                    "Mikrofon ($sourceLabel) tidak menangkap suara (hasil hening). Pastikan mikrofon tidak dibisukan."
                )
            }
            val (_, peakDb) = PcmAudioProcessor.computeRmsAndPeakDbfs(shortArrayOf(overallPeak.coerceAtMost(32767).toShort()))
            MicTestResult.Success(
                peakLevel = (overallPeak.toFloat() / 32767f).coerceIn(0f, 1f),
                peakDbfs = peakDb,
                audioSourceLabel = sourceLabel
            )
        } finally {
            runCatching { recorder.release() }
        }
    }

    /**
     * Records mono PCM16 with audio source fallback until [stopNow] or [maxDurationMs] (5s default).
     * Rejects captures shorter than [VoiceRecorderValidator.MIN_CLIP_DURATION_MS] (500 ms).
     */
    @SuppressLint("MissingPermission")
    suspend fun recordClip(
        maxDurationMs: Int = MAX_DURATION_MS,
        onLevelChanged: (Float) -> Unit = {}
    ): RawRecordOutcome = withContext(Dispatchers.IO) {
        stopRequested = false
        val rate = resolveCaptureSampleRate()
            ?: return@withContext RawRecordOutcome.Error(
                "Ukuran buffer mikrofon tidak valid pada perangkat ini."
            )
        val minBuf = AudioRecord.getMinBufferSize(
            rate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            return@withContext RawRecordOutcome.Error(
                "Gagal membaca konfigurasi buffer mikrofon (kode $minBuf)."
            )
        }

        val bufBytes = (minBuf * 2).coerceAtLeast(rate / 5 * 2)
        val opened = openRecorderWithFallback(rate, bufBytes)
            ?: return@withContext RawRecordOutcome.Error(
                "Mikrofon gagal diinisialisasi pada semua sumber audio. Kemungkinan sedang dipakai aplikasi lain atau izin belum diberikan."
            )

        val recorder = opened.first
        try {
            try {
                recorder.startRecording()
            } catch (se: SecurityException) {
                return@withContext RawRecordOutcome.Error("Izin mikrofon ditolak.")
            } catch (ise: IllegalStateException) {
                return@withContext RawRecordOutcome.Error(
                    "Mikrofon sedang dipakai aplikasi lain."
                )
            }

            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                return@withContext RawRecordOutcome.Error(
                    "Mikrofon tidak dapat mulai merekam. Kemungkinan sedang dipakai aplikasi lain."
                )
            }

            val pcmOut = ByteArrayOutputStream()
            val readBuf = ShortArray((minBuf / 2).coerceAtLeast(512))
            val startedAtMs = System.currentTimeMillis()
            var readError: String? = null

            while (isActive && !stopRequested) {
                val elapsed = System.currentTimeMillis() - startedAtMs
                if (elapsed >= maxDurationMs) break

                val n = recorder.read(readBuf, 0, readBuf.size)
                when {
                    n > 0 -> {
                        val slice = if (n == readBuf.size) readBuf else readBuf.copyOf(n)
                        pcmOut.write(PcmAudioProcessor.shortsToBytesLe(slice))
                        var frameMax = 0
                        for (s in slice) {
                            val a = abs(s.toInt())
                            if (a > frameMax) frameMax = a
                        }
                        onLevelChanged((frameMax.toFloat() / 32767f).coerceIn(0f, 1f))
                    }
                    n == AudioRecord.ERROR_INVALID_OPERATION || n == AudioRecord.ERROR_DEAD_OBJECT -> {
                        readError = "Mikrofon terputus atau sedang dipakai aplikasi lain."
                        break
                    }
                }
            }
            val elapsedMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
            runCatching { recorder.stop() }
            if (readError != null && pcmOut.size() == 0) {
                return@withContext RawRecordOutcome.Error(readError)
            }

            val rawBytes = pcmOut.toByteArray()
            if (rawBytes.isEmpty()) {
                return@withContext RawRecordOutcome.Error(
                    "Tidak ada data audio yang masuk. Kemungkinan mikrofon dipakai aplikasi lain."
                )
            }

            VoiceRecorderValidator.validateDuration(elapsedMs)?.let { durationErr ->
                return@withContext RawRecordOutcome.Error(durationErr)
            }

            val rawShorts = PcmAudioProcessor.bytesLeToShorts(rawBytes)
            val resampled = PcmAudioProcessor.resampleMonoLinear(
                samples = rawShorts,
                srcRate = rate,
                dstRate = PcmAudioProcessor.SAMPLE_RATE
            )
            val processed = PcmAudioProcessor.trimSilenceAndNormalize(resampled, PcmAudioProcessor.SAMPLE_RATE)
            RawRecordOutcome.Captured(processed, elapsedMs)
        } catch (e: Exception) {
            RawRecordOutcome.Error("Gagal merekam: ${e.message ?: "kesalahan audio"}")
        } finally {
            runCatching { recorder.release() }
        }
    }

    @SuppressLint("MissingPermission")
    private fun openRecorderWithFallback(rate: Int, bufBytes: Int): Pair<AudioRecord, String>? {
        val sources = listOf(
            MediaRecorder.AudioSource.MIC to "MIC",
            MediaRecorder.AudioSource.VOICE_RECOGNITION to "VOICE_RECOGNITION",
            MediaRecorder.AudioSource.DEFAULT to "DEFAULT"
        )
        for ((src, label) in sources) {
            val candidate = try {
                AudioRecord(
                    src,
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufBytes
                )
            } catch (_: SecurityException) {
                return null
            } catch (_: Exception) {
                null
            }
            if (candidate != null) {
                if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                    return candidate to label
                }
                runCatching { candidate.release() }
            }
        }
        return null
    }

    private fun resolveCaptureSampleRate(): Int? {
        for (rate in CANDIDATE_SAMPLE_RATES) {
            val buf = AudioRecord.getMinBufferSize(
                rate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (buf > 0) return rate
        }
        return null
    }

    companion object {
        const val MAX_DURATION_MS = 5_000
        const val MIC_TEST_DURATION_MS = 3_000
        private val CANDIDATE_SAMPLE_RATES = listOf(44_100, 48_000, 16_000, 24_000)
    }
}
