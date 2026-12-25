package com.example.data.qris

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

data class ChimeVariantInfo(
    val id: String,
    val label: String,
    val description: String
)

/**
 * Pure offline WAV synthesizer (PCM 16-bit, 22,050 Hz) for QRIS opening chimes.
 * Generates 8 distinct chime characters with zero external audio assets or dependencies.
 */
object QrisChimeSynthesizer {

    const val DEFAULT_SAMPLE_RATE = 22_050
    const val ENGINE_SAMPLE_RATE = 24_000
    const val DEFAULT_VARIANT_ID = "kasir_ding"
    const val MIN_VOLUME = 0.2f
    const val MAX_VOLUME = 1.0f

    const val VARIANT_NONE = "none"
    const val VARIANT_KASIR_DING = "kasir_ding"
    const val VARIANT_DING_DONG = "ding_dong"
    const val VARIANT_KAFE_BELL = "kafe_bell"
    const val VARIANT_MARIMBA_UP = "marimba_up"
    const val VARIANT_KRISTAL_PING = "kristal_ping"
    const val VARIANT_KAPSUL_POP = "kapsul_pop"
    const val VARIANT_KONFIRMASI_PRO = "konfirmasi_pro"

    val ALL_VARIANTS: List<ChimeVariantInfo> = listOf(
        ChimeVariantInfo(VARIANT_NONE, "Tanpa Nada", "Langsung bacakan nominal"),
        ChimeVariantInfo(VARIANT_KASIR_DING, "Ding Kasir", "Lonceng tunggal hangat"),
        ChimeVariantInfo(VARIANT_DING_DONG, "Ding-Dong Toko", "2 nada turun ramah"),
        ChimeVariantInfo(VARIANT_KAFE_BELL, "Bel Kafe", "Resonan kuningan lembut"),
        ChimeVariantInfo(VARIANT_MARIMBA_UP, "Marimba Naik", "3 nada ceria naik"),
        ChimeVariantInfo(VARIANT_KRISTAL_PING, "Kristal Halus", "Harmonik tinggi jernih"),
        ChimeVariantInfo(VARIANT_KAPSUL_POP, "Pop Modern", "2 ketukan elektronik lembut"),
        ChimeVariantInfo(VARIANT_KONFIRMASI_PRO, "Konfirmasi Cepat", "Chord singkat tegas")
    )

    val ALL_IDS: Set<String> = ALL_VARIANTS.map { it.id }.toSet()

    @Volatile
    private var activePreviewPlayer: MediaPlayer? = null

    fun normalizeVariantId(id: String?): String =
        if (id != null && id in ALL_IDS) id else DEFAULT_VARIANT_ID

    fun clampVolume(volume: Float): Float = volume.coerceIn(MIN_VOLUME, MAX_VOLUME)

    fun generatePcm16(
        variantId: String,
        sampleRate: Int = DEFAULT_SAMPLE_RATE,
        volume: Float = 0.85f
    ): ShortArray {
        val safeId = normalizeVariantId(variantId)
        val vol = clampVolume(volume).toDouble()
        if (safeId == VARIANT_NONE) return ShortArray(0)

        val buf = DoubleArray(
            when (safeId) {
                VARIANT_KASIR_DING -> (sampleRate * 0.42).toInt()
                VARIANT_DING_DONG -> (sampleRate * 0.56).toInt()
                VARIANT_KAFE_BELL -> (sampleRate * 0.62).toInt()
                VARIANT_MARIMBA_UP -> (sampleRate * 0.52).toInt()
                VARIANT_KRISTAL_PING -> (sampleRate * 0.46).toInt()
                VARIANT_KAPSUL_POP -> (sampleRate * 0.34).toInt()
                VARIANT_KONFIRMASI_PRO -> (sampleRate * 0.38).toInt()
                else -> (sampleRate * 0.42).toInt()
            }
        )

        fun addTone(
            startSec: Double,
            durationSec: Double,
            freqHz: Double,
            decayRate: Double,
            amp: Double,
            harmonic2: Double = 0.0,
            harmonic3: Double = 0.0,
            pitchSlideEndHz: Double? = null
        ) {
            val startIdx = (startSec * sampleRate).toInt().coerceAtLeast(0)
            val count = (durationSec * sampleRate).toInt().coerceAtLeast(1)
            val attackSamples = (sampleRate * 0.006).toInt().coerceAtLeast(1)
            var phase = 0.0
            for (i in 0 until count) {
                val outIdx = startIdx + i
                if (outIdx >= buf.size) break
                val t = i.toDouble() / sampleRate
                val progress = i.toDouble() / count
                val freq = if (pitchSlideEndHz != null) {
                    freqHz + (pitchSlideEndHz - freqHz) * progress
                } else {
                    freqHz
                }
                phase += (2.0 * PI * freq) / sampleRate
                val attack = if (i < attackSamples) i.toDouble() / attackSamples else 1.0
                val env = attack * exp(-decayRate * t)
                val wave = sin(phase) +
                    harmonic2 * sin(2.0 * phase) +
                    harmonic3 * sin(3.0 * phase)
                buf[outIdx] += wave * env * amp
            }
        }

        when (safeId) {
            VARIANT_KASIR_DING -> {
                addTone(0.0, 0.40, 1174.66, 7.5, 0.65, harmonic2 = 0.25, harmonic3 = 0.08)
                addTone(0.0, 0.30, 2349.32, 12.0, 0.18)
            }
            VARIANT_DING_DONG -> {
                addTone(0.0, 0.26, 659.25, 7.0, 0.65, harmonic2 = 0.20)
                addTone(0.20, 0.34, 523.25, 6.5, 0.70, harmonic2 = 0.20)
            }
            VARIANT_KAFE_BELL -> {
                addTone(0.0, 0.58, 987.77, 5.2, 0.55, harmonic2 = 0.30, harmonic3 = 0.15)
                addTone(0.0, 0.48, 1975.53, 8.0, 0.22)
                addTone(0.015, 0.36, 2963.30, 14.0, 0.12)
            }
            VARIANT_MARIMBA_UP -> {
                addTone(0.00, 0.20, 523.25, 13.0, 0.65, harmonic2 = 0.12)
                addTone(0.11, 0.20, 659.25, 13.0, 0.68, harmonic2 = 0.12)
                addTone(0.22, 0.28, 783.99, 10.5, 0.72, harmonic2 = 0.15)
            }
            VARIANT_KRISTAL_PING -> {
                addTone(0.00, 0.42, 1760.0, 9.0, 0.48, harmonic2 = 0.22, harmonic3 = 0.12)
                addTone(0.04, 0.38, 2637.02, 11.5, 0.32)
            }
            VARIANT_KAPSUL_POP -> {
                addTone(0.00, 0.13, 420.0, 22.0, 0.70, pitchSlideEndHz = 840.0)
                addTone(0.13, 0.18, 620.0, 16.0, 0.75, pitchSlideEndHz = 1046.5)
            }
            VARIANT_KONFIRMASI_PRO -> {
                addTone(0.00, 0.34, 587.33, 9.5, 0.40, harmonic2 = 0.12)
                addTone(0.02, 0.34, 880.00, 9.5, 0.38, harmonic2 = 0.12)
                addTone(0.04, 0.32, 1174.66, 10.0, 0.36)
            }
        }

        // Normalize soft peak so volume slider scales cleanly without harsh clipping
        var maxAbs = 0.0
        for (v in buf) {
            val a = kotlin.math.abs(v)
            if (a > maxAbs) maxAbs = a
        }
        val norm = if (maxAbs > 1.0) (0.95 / maxAbs) else 0.95
        val out = ShortArray(buf.size)
        for (i in buf.indices) {
            val scaled = (buf[i] * norm * vol * Short.MAX_VALUE)
                .coerceIn(Short.MIN_VALUE.toDouble(), Short.MAX_VALUE.toDouble())
            out[i] = scaled.toInt().toShort()
        }
        return out
    }

    fun generatePcm24k(variantId: String, volume: Float = 0.85f): ShortArray =
        generatePcm16(variantId = variantId, sampleRate = ENGINE_SAMPLE_RATE, volume = volume)

    fun encodeWav(
        samples: ShortArray,
        sampleRate: Int = DEFAULT_SAMPLE_RATE
    ): ByteArray {
        val dataBytes = samples.size * 2
        val totalSize = 44 + dataBytes
        val out = ByteArrayOutputStream(totalSize)

        fun writeAscii(text: String) {
            out.write(text.toByteArray(Charsets.US_ASCII))
        }
        fun writeIntLe(value: Int) {
            out.write(value and 0xFF)
            out.write((value ushr 8) and 0xFF)
            out.write((value ushr 16) and 0xFF)
            out.write((value ushr 24) and 0xFF)
        }
        fun writeShortLe(value: Int) {
            out.write(value and 0xFF)
            out.write((value ushr 8) and 0xFF)
        }

        writeAscii("RIFF")
        writeIntLe(36 + dataBytes)
        writeAscii("WAVE")
        writeAscii("fmt ")
        writeIntLe(16) // PCM chunk size
        writeShortLe(1) // PCM format
        writeShortLe(1) // Mono
        writeIntLe(sampleRate)
        writeIntLe(sampleRate * 2) // Byte rate
        writeShortLe(2) // Block align
        writeShortLe(16) // Bits per sample
        writeAscii("data")
        writeIntLe(dataBytes)

        for (s in samples) {
            writeShortLe(s.toInt())
        }
        return out.toByteArray()
    }

    fun getOrCreateWavFile(
        context: Context,
        variantId: String,
        volume: Float = 0.85f
    ): File? {
        val safeId = normalizeVariantId(variantId)
        if (safeId == VARIANT_NONE) return null
        val dir = File(context.filesDir, "chimes").apply { mkdirs() }
        val file = File(dir, "$safeId.wav")
        if (!file.exists() || file.length() <= 44L) {
            val pcm = generatePcm16(safeId, DEFAULT_SAMPLE_RATE, volume = 1.0f)
            val wav = encodeWav(pcm, DEFAULT_SAMPLE_RATE)
            FileOutputStream(file).use { it.write(wav) }
        }
        return file
    }

    fun previewChime(
        context: Context,
        variantId: String,
        volume: Float = 0.85f
    ) {
        stopPreview()
        val safeId = normalizeVariantId(variantId)
        if (safeId == VARIANT_NONE) return
        runCatching {
            val wavFile = getOrCreateWavFile(context, safeId, volume = 1.0f) ?: return
            val vol = clampVolume(volume)
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(wavFile.absolutePath)
                setVolume(vol, vol)
                setOnCompletionListener { player ->
                    runCatching { player.release() }
                    if (activePreviewPlayer === player) activePreviewPlayer = null
                }
                setOnErrorListener { player, _, _ ->
                    runCatching { player.release() }
                    if (activePreviewPlayer === player) activePreviewPlayer = null
                    true
                }
                prepare()
                start()
            }
            activePreviewPlayer = mp
        }
    }

    fun stopPreview() {
        val prev = activePreviewPlayer
        activePreviewPlayer = null
        runCatching {
            prev?.stop()
            prev?.release()
        }
    }
}
