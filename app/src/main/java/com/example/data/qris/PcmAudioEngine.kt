package com.example.data.qris

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Plays 24kHz 16-bit mono PCM buffers sequentially over AudioTrack with multi-route fallback
 * (MODE_STREAM at 24k -> 44.1k -> 48k, USAGE_ASSISTANCE_ACCESSIBILITY -> USAGE_MEDIA),
 * MediaPlayer WAV fallback for chimes, transient ducking, minimum volume boost/restore,
 * inter-clip gap, and soft-limited software gain.
 */
class PcmAudioEngine(private val appContext: Context) {

    private data class PlaybackCandidate(
        val sampleRate: Int,
        val usage: Int,
        val contentType: Int,
        val transferMode: Int,
        val label: String
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val playbackMutex = Mutex()
    private val chimePcm by lazy { PcmAudioProcessor.generateChimePcm24k() }
    private val fallbackBeepPcm by lazy { PcmAudioProcessor.generateFallbackBeepPcm24k() }

    private val audioManager: AudioManager?
        get() = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val legacyFocusListener = AudioManager.OnAudioFocusChangeListener { }

    @Volatile
    private var currentFocusRequest: AudioFocusRequest? = null

    fun playClipFilesAsync(
        clipFiles: List<File>,
        repeatCount: Int,
        includeChime: Boolean,
        gapMs: Int,
        gain: Float,
        minVolumeEnabled: Boolean,
        effectPreset: String = com.example.data.local.entity.VoiceEffectPreset.NORMAL,
        effectPitchSemitones: Int = 0,
        chimeVariant: String = QrisChimeSynthesizer.DEFAULT_VARIANT_ID,
        chimeVolume: Float = 0.85f,
        onError: ((String) -> Unit)? = null
    ) {
        scope.launch {
            playClipFilesBlocking(
                clipFiles = clipFiles,
                repeatCount = repeatCount,
                includeChime = includeChime,
                gapMs = gapMs,
                gain = gain,
                minVolumeEnabled = minVolumeEnabled,
                effectPreset = effectPreset,
                effectPitchSemitones = effectPitchSemitones,
                chimeVariant = chimeVariant,
                chimeVolume = chimeVolume
            ).onFailure { err ->
                onError?.invoke(err.message ?: "Gagal memutar paket suara")
            }
        }
    }

    suspend fun playClipFilesBlocking(
        clipFiles: List<File>,
        repeatCount: Int,
        includeChime: Boolean,
        gapMs: Int,
        gain: Float,
        minVolumeEnabled: Boolean,
        effectPreset: String = com.example.data.local.entity.VoiceEffectPreset.NORMAL,
        effectPitchSemitones: Int = 0,
        chimeVariant: String = QrisChimeSynthesizer.DEFAULT_VARIANT_ID,
        chimeVolume: Float = 0.85f
    ): Result<Unit> = playbackMutex.withLock {
        runCatching {
            val loadedClips = clipFiles.map { file ->
                if (!file.exists() || !file.isFile || file.length() == 0L) {
                    throw IllegalStateException("File klip tidak ditemukan: ${file.name}")
                }
                val raw = PcmAudioProcessor.bytesLeToShorts(file.readBytes())
                val effected = VoiceEffectsProcessor.applyEffect(
                    samples = raw,
                    preset = effectPreset,
                    pitchSemitones = effectPitchSemitones,
                    sampleRate = PcmAudioProcessor.SAMPLE_RATE
                )
                PcmAudioProcessor.applyGainAndSoftLimiter(effected, gain)
            }
            val gapSamples = PcmAudioProcessor.generateSilenceSamples(gapMs.coerceIn(0, 200))
            val repeats = repeatCount.coerceIn(1, 3)

            val combinedStream = ByteArrayOutputStream()
            if (includeChime && chimeVariant != QrisChimeSynthesizer.VARIANT_NONE) {
                val synthesizedChime = QrisChimeSynthesizer.generatePcm24k(chimeVariant, chimeVolume)
                if (synthesizedChime.isNotEmpty()) {
                    combinedStream.write(PcmAudioProcessor.shortsToBytesLe(synthesizedChime))
                    combinedStream.write(PcmAudioProcessor.shortsToBytesLe(PcmAudioProcessor.generateSilenceSamples(80)))
                }
            }
            for (r in 0 until repeats) {
                loadedClips.forEachIndexed { idx, clip ->
                    combinedStream.write(PcmAudioProcessor.shortsToBytesLe(clip))
                    if (idx < loadedClips.lastIndex && gapSamples.isNotEmpty()) {
                        combinedStream.write(PcmAudioProcessor.shortsToBytesLe(gapSamples))
                    }
                }
                if (r < repeats - 1) {
                    combinedStream.write(PcmAudioProcessor.shortsToBytesLe(PcmAudioProcessor.generateSilenceSamples(260)))
                }
            }
            playPcmBytesLocked(combinedStream.toByteArray(), minVolumeEnabled = minVolumeEnabled)
        }
    }

    suspend fun playRawPcm24kBlocking(
        samples: ShortArray,
        gain: Float = 1.0f,
        minVolumeEnabled: Boolean = false,
        effectPreset: String = com.example.data.local.entity.VoiceEffectPreset.NORMAL,
        effectPitchSemitones: Int = 0
    ): Result<Unit> = playbackMutex.withLock {
        runCatching {
            val effected = VoiceEffectsProcessor.applyEffect(
                samples = samples,
                preset = effectPreset,
                pitchSemitones = effectPitchSemitones,
                sampleRate = PcmAudioProcessor.SAMPLE_RATE
            )
            val shaped = PcmAudioProcessor.applyGainAndSoftLimiter(effected, gain)
            playPcmBytesLocked(PcmAudioProcessor.shortsToBytesLe(shaped), minVolumeEnabled = minVolumeEnabled)
        }
    }

    suspend fun playChimeBlocking(
        minVolumeEnabled: Boolean = false,
        chimeVariant: String = QrisChimeSynthesizer.DEFAULT_VARIANT_ID,
        chimeVolume: Float = 0.85f
    ): Result<Unit> = playbackMutex.withLock {
        runCatching {
            if (chimeVariant == QrisChimeSynthesizer.VARIANT_NONE) return@runCatching
            val generated = QrisChimeSynthesizer.generatePcm24k(chimeVariant, chimeVolume)
            val samples = if (generated.isEmpty()) chimePcm else generated
            val pcmBytes = PcmAudioProcessor.shortsToBytesLe(samples)
            val trackResult = runCatching {
                playPcmBytesLocked(pcmBytes, minVolumeEnabled = minVolumeEnabled)
            }
            if (trackResult.isFailure) {
                Log.w(TAG, "AudioTrack chime gagal, beralih ke MediaPlayer WAV: ${trackResult.exceptionOrNull()?.message}")
                val mpOk = playChimeViaMediaPlayerLocked(chimeVariant, chimeVolume, minVolumeEnabled)
                if (!mpOk) {
                    throw trackResult.exceptionOrNull()
                        ?: IllegalStateException("AudioTrack dan MediaPlayer gagal memutar chime")
                }
            }
        }
    }

    fun playChimeOnlyAsync(
        minVolumeEnabled: Boolean = false,
        chimeVariant: String = QrisChimeSynthesizer.DEFAULT_VARIANT_ID,
        chimeVolume: Float = 0.85f
    ) {
        scope.launch {
            playChimeBlocking(minVolumeEnabled, chimeVariant, chimeVolume)
        }
    }

    fun playFallbackBeepAsync(minVolumeEnabled: Boolean = false) {
        scope.launch {
            playbackMutex.withLock {
                runCatching {
                    playPcmBytesLocked(
                        PcmAudioProcessor.shortsToBytesLe(fallbackBeepPcm),
                        minVolumeEnabled = minVolumeEnabled
                    )
                }
            }
        }
    }

    private fun playChimeViaMediaPlayerLocked(
        chimeVariant: String,
        chimeVolume: Float,
        minVolumeEnabled: Boolean
    ): Boolean {
        val wavFile = QrisChimeSynthesizer.getOrCreateWavFile(appContext, chimeVariant, volume = 1.0f)
            ?: return false
        val previousVolume = maybeRaiseVolumeForAnnouncement(minVolumeEnabled)
        requestTransientDuckFocus()
        val done = CountDownLatch(1)
        var succeeded = false
        var mp: MediaPlayer? = null
        try {
            val vol = QrisChimeSynthesizer.clampVolume(chimeVolume)
            mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(wavFile.absolutePath)
                setVolume(vol, vol)
                setOnCompletionListener {
                    succeeded = true
                    done.countDown()
                }
                setOnErrorListener { _, _, _ ->
                    succeeded = false
                    done.countDown()
                    true
                }
                prepare()
                start()
            }
            done.await(2_500L, TimeUnit.MILLISECONDS)
            return succeeded
        } catch (e: Exception) {
            Log.w(TAG, "MediaPlayer chime fallback gagal: ${e.message}")
            return false
        } finally {
            runCatching { mp?.stop() }
            runCatching { mp?.release() }
            abandonAudioFocus()
            restoreVolumeIfRaised(previousVolume)
        }
    }

    private fun playPcmBytesLocked(pcmBytes24k: ByteArray, minVolumeEnabled: Boolean) {
        val alignedLen = pcmBytes24k.size - (pcmBytes24k.size and 1)
        if (alignedLen <= 0) return
        val alignedBytes24k = if (alignedLen == pcmBytes24k.size) pcmBytes24k else pcmBytes24k.copyOf(alignedLen)

        val previousVolume = maybeRaiseVolumeForAnnouncement(minVolumeEnabled)
        requestTransientDuckFocus()

        var openedTrack: AudioTrack? = null
        var openedCandidate: PlaybackCandidate? = null
        var playbackBytes: ByteArray = alignedBytes24k
        var lastError: Exception? = null

        try {
            val sourceShorts24k by lazy { PcmAudioProcessor.bytesLeToShorts(alignedBytes24k) }
            val resampledCache = HashMap<Int, ByteArray>()

            for (candidate in PLAYBACK_CANDIDATES) {
                val candidateBytes = resampledCache.getOrPut(candidate.sampleRate) {
                    if (candidate.sampleRate == PcmAudioProcessor.SAMPLE_RATE) {
                        alignedBytes24k
                    } else {
                        val resampled = PcmAudioProcessor.resampleMonoLinear(
                            samples = sourceShorts24k,
                            srcRate = PcmAudioProcessor.SAMPLE_RATE,
                            dstRate = candidate.sampleRate
                        )
                        PcmAudioProcessor.shortsToBytesLe(resampled)
                    }
                }
                val evenCandidateLen = candidateBytes.size - (candidateBytes.size and 1)
                if (evenCandidateLen <= 0) continue

                val minBuf = AudioTrack.getMinBufferSize(
                    candidate.sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBuf <= 0) {
                    lastError = IllegalStateException("Buffer tidak didukung untuk ${candidate.label} (minBuf=$minBuf)")
                    continue
                }
                val bufSize = when (candidate.transferMode) {
                    AudioTrack.MODE_STATIC -> maxOf(minBuf, evenCandidateLen)
                    else -> maxOf(minBuf * 2, 8192)
                }

                var candidateTrack: AudioTrack? = null
                try {
                    candidateTrack = AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(candidate.usage)
                                .setContentType(candidate.contentType)
                                .build()
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(candidate.sampleRate)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build()
                        )
                        .setTransferMode(candidate.transferMode)
                        .setBufferSizeInBytes(bufSize)
                        .build()

                    if (candidateTrack.state == AudioTrack.STATE_INITIALIZED) {
                        openedTrack = candidateTrack
                        openedCandidate = candidate
                        playbackBytes = if (evenCandidateLen == candidateBytes.size) candidateBytes else candidateBytes.copyOf(evenCandidateLen)
                        break
                    } else {
                        lastError = IllegalStateException("AudioTrack STATE_UNINITIALIZED pada ${candidate.label}")
                        runCatching { candidateTrack.release() }
                    }
                } catch (e: Exception) {
                    lastError = e
                    runCatching { candidateTrack?.release() }
                }
            }

            val track = openedTrack
            val candidate = openedCandidate
            if (track == null || candidate == null) {
                throw lastError ?: IllegalStateException("AudioTrack gagal diinisialisasi pada semua konfigurasi")
            }

            val totalFrames = playbackBytes.size / 2
            val durationMs = ((totalFrames.toLong() * 1000L) / candidate.sampleRate).coerceAtLeast(50L)

            if (candidate.transferMode == AudioTrack.MODE_STATIC) {
                val written = track.write(playbackBytes, 0, playbackBytes.size)
                if (written <= 0) {
                    throw IllegalStateException("Gagal menulis data audio ke AudioTrack (kode $written)")
                }
                track.play()
                val deadline = System.currentTimeMillis() + durationMs + 400L
                while (System.currentTimeMillis() < deadline) {
                    if (track.playState != AudioTrack.PLAYSTATE_PLAYING) break
                    if (track.playbackHeadPosition >= written / 2) break
                    Thread.sleep(25L)
                }
            } else {
                track.play()
                var offset = 0
                val chunkSize = 4096
                while (offset < playbackBytes.size) {
                    val toWrite = minOf(chunkSize, playbackBytes.size - offset)
                    val written = track.write(playbackBytes, offset, toWrite, AudioTrack.WRITE_BLOCKING)
                    if (written < 0) {
                        throw IllegalStateException("Gagal menulis stream audio ke AudioTrack (kode $written)")
                    }
                    if (written == 0) break
                    offset += written
                }
                val deadline = System.currentTimeMillis() + durationMs + 300L
                while (System.currentTimeMillis() < deadline) {
                    if (track.playState != AudioTrack.PLAYSTATE_PLAYING) break
                    if (track.playbackHeadPosition >= totalFrames) break
                    Thread.sleep(25L)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "AudioTrack playback failed: ${e.message}")
            throw e
        } finally {
            try {
                openedTrack?.pause()
                openedTrack?.flush()
                openedTrack?.release()
            } catch (_: Exception) {
            }
            abandonAudioFocus()
            restoreVolumeIfRaised(previousVolume)
        }
    }

    fun maybeRaiseVolumeForAnnouncement(minVolumeEnabled: Boolean): Int? {
        if (!minVolumeEnabled) return null
        val am = audioManager ?: return null
        return try {
            val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val targetMin = ((max * 0.75f).toInt()).coerceIn(1, max)
            if (current < targetMin) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, targetMin, 0)
                current
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun restoreVolumeIfRaised(previousVolume: Int?) {
        val prev = previousVolume ?: return
        val am = audioManager ?: return
        try {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, prev, 0)
        } catch (_: Exception) {
        }
    }

    fun requestTransientDuckFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (currentFocusRequest == null) {
                    currentFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(speechAudioAttributes())
                        .setAcceptsDelayedFocusGain(false)
                        .build()
                }
                currentFocusRequest?.let { am.requestAudioFocus(it) }
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    legacyFocusListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        } catch (_: Exception) {
        }
    }

    fun abandonAudioFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                currentFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(legacyFocusListener)
            }
        } catch (_: Exception) {
        }
    }

    fun speechAudioAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

    companion object {
        private const val TAG = "PcmAudioEngine"

        private val PLAYBACK_CANDIDATES = listOf(
            PlaybackCandidate(
                sampleRate = PcmAudioProcessor.SAMPLE_RATE,
                usage = AudioAttributes.USAGE_MEDIA,
                contentType = AudioAttributes.CONTENT_TYPE_SPEECH,
                transferMode = AudioTrack.MODE_STREAM,
                label = "STREAM/MEDIA/24k"
            ),
            PlaybackCandidate(
                sampleRate = 44_100,
                usage = AudioAttributes.USAGE_MEDIA,
                contentType = AudioAttributes.CONTENT_TYPE_MUSIC,
                transferMode = AudioTrack.MODE_STREAM,
                label = "STREAM/MEDIA/44.1k"
            ),
            PlaybackCandidate(
                sampleRate = 48_000,
                usage = AudioAttributes.USAGE_MEDIA,
                contentType = AudioAttributes.CONTENT_TYPE_MUSIC,
                transferMode = AudioTrack.MODE_STREAM,
                label = "STREAM/MEDIA/48k"
            ),
            PlaybackCandidate(
                sampleRate = PcmAudioProcessor.SAMPLE_RATE,
                usage = AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY,
                contentType = AudioAttributes.CONTENT_TYPE_SPEECH,
                transferMode = AudioTrack.MODE_STREAM,
                label = "STREAM/ACCESSIBILITY/24k"
            ),
            PlaybackCandidate(
                sampleRate = 22_050,
                usage = AudioAttributes.USAGE_MEDIA,
                contentType = AudioAttributes.CONTENT_TYPE_SONIFICATION,
                transferMode = AudioTrack.MODE_STATIC,
                label = "STATIC/MEDIA/22.05k"
            )
        )
    }
}
