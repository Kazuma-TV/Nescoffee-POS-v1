package com.example.data.qris

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteOrder

/**
 * Offline platform decoder (`MediaExtractor` + `MediaCodec`) converting WAV, MP3, M4A/AAC, OGG,
 * or FLAC audio files/URIs into 24,000 Hz 16-bit mono PCM.
 * No third-party SDKs, no network usage.
 */
object AudioFileDecoder {

    private const val TIMEOUT_US = 10_000L

    suspend fun decodeUriToPcm24k(context: Context, uri: Uri): Result<ShortArray> =
        withContext(Dispatchers.IO) {
            runCatching {
                // First try fast RIFF WAV decoding for simple PCM WAV files
                val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
                if (mime.contains("wav") || uri.toString().lowercase().endsWith(".wav")) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    if (bytes != null && bytes.size >= 44 &&
                        bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
                        bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte()
                    ) {
                        val wavPcm = PcmAudioProcessor.decodeWavOrRawPcmTo24k(bytes)
                        if (wavPcm.isNotEmpty()) return@runCatching wavPcm
                    }
                }

                // General path via MediaExtractor + MediaCodec
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(context, uri, null)
                    decodeWithExtractor(extractor)
                } finally {
                    runCatching { extractor.release() }
                }
            }
        }

    suspend fun decodeFileToPcm24k(file: File): Result<ShortArray> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!file.exists() || !file.isFile || file.length() == 0L) {
                    throw IllegalStateException("File audio kosong atau tidak ditemukan: ${file.name}")
                }
                // Fast WAV path (commonly produced by TextToSpeech.synthesizeToFile)
                val header = ByteArray(12)
                val readHeader = file.inputStream().use { it.read(header) }
                if (readHeader >= 12 &&
                    header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
                    header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte()
                ) {
                    val decoded = PcmAudioProcessor.decodeWavOrRawPcmTo24k(file.readBytes())
                    if (decoded.isNotEmpty()) return@runCatching decoded
                }

                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(file.absolutePath)
                    decodeWithExtractor(extractor)
                } finally {
                    runCatching { extractor.release() }
                }
            }
        }

    private fun decodeWithExtractor(extractor: MediaExtractor): ShortArray {
        var audioTrackIdx = -1
        var inputFormat: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("audio/")) {
                audioTrackIdx = i
                inputFormat = fmt
                break
            }
        }
        if (audioTrackIdx < 0 || inputFormat == null) {
            throw IllegalStateException("File tidak memiliki jalur audio yang didukung (wav/mp3/m4a/ogg/flac).")
        }

        val mime = inputFormat.getString(MediaFormat.KEY_MIME)
            ?: throw IllegalStateException("Format audio tidak dikenali.")
        extractor.selectTrack(audioTrackIdx)

        var sampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
            inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        } else {
            PcmAudioProcessor.SAMPLE_RATE
        }
        var channelCount = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
            inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
        } else {
            1
        }

        val codec = MediaCodec.createDecoderByType(mime)
        val pcmOut = ByteArrayOutputStream()
        try {
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var inputEos = false
            var outputEos = false

            while (!outputEos) {
                if (!inputEos) {
                    val inIdx = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            inBuf.clear()
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(
                                    inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputEos = true
                            } else {
                                codec.queueInputBuffer(
                                    inIdx, 0, sampleSize, extractor.sampleTime.coerceAtLeast(0L), 0
                                )
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val chunk = ByteArray(bufferInfo.size)
                            outBuf.order(ByteOrder.LITTLE_ENDIAN)
                            outBuf.get(chunk)
                            pcmOut.write(chunk)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputEos = true
                        }
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
        }

        val rawBytes = pcmOut.toByteArray()
        if (rawBytes.isEmpty()) {
            throw IllegalStateException("Hasil dekode audio kosong.")
        }
        val interleaved = PcmAudioProcessor.bytesLeToShorts(rawBytes)
        val mono = PcmAudioProcessor.downmixToMono(interleaved, channelCount)
        return PcmAudioProcessor.resampleMonoLinear(mono, sampleRate, PcmAudioProcessor.SAMPLE_RATE)
    }
}
