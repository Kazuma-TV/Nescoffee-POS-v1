package com.example.data.qris

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.data.local.entity.VoicePackEntity
import com.example.data.local.entity.VoiceSourceType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

data class SystemPackBuildProgress(
    val completed: Int,
    val total: Int,
    val currentLabel: String,
    val failedClips: Map<String, String> = emptyMap()
)

data class SystemPackBuildResult(
    val pack: VoicePackEntity,
    val savedCount: Int,
    val failedClips: Map<String, String>
) {
    val isComplete: Boolean get() = savedCount == VoicePackComposer.REQUIRED_SPECS.size && failedClips.isEmpty()
}

/**
 * Offline voice-pack generator powered by Android `TextToSpeech.synthesizeToFile`.
 * Renders all 21 required Indonesian clips, decodes to 24 kHz mono PCM16, trims/normalizes per A5,
 * retries each failed clip once, and saves via `VoicePackManager.saveClipVerified`.
 * ZERO network quota, multiple packs supported, NO gender labels.
 */
class SystemVoicePackRenderer(
    private val appContext: Context,
    private val voicePackManager: VoicePackManager
) {
    suspend fun buildPack(
        packId: String? = null,
        packName: String,
        voiceName: String?,
        pitch: Float,
        speed: Float,
        prefixText: String,
        onProgress: (SystemPackBuildProgress) -> Unit = {}
    ): Result<SystemPackBuildResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanName = packName.trim().ifEmpty { "Suara HP" }
            val clampedPitch = pitch.coerceIn(0.7f, 1.4f)
            val clampedSpeed = speed.coerceIn(0.7f, 1.3f)

            val initDeferred = CompletableDeferred<Int>()
            var engineRef: TextToSpeech? = null
            val pendingUtterances = ConcurrentHashMap<String, CompletableDeferred<Unit>>()

            withContext(Dispatchers.Main) {
                engineRef = TextToSpeech(appContext) { status ->
                    initDeferred.complete(status)
                }
            }
            val tts = engineRef ?: throw IllegalStateException("Mesin TTS perangkat tidak tersedia.")
            try {
                val initStatus = withTimeout(12_000L) { initDeferred.await() }
                if (initStatus != TextToSpeech.SUCCESS) {
                    throw IllegalStateException("Inisialisasi TTS perangkat gagal (kode $initStatus).")
                }

                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) {
                        utteranceId?.let { pendingUtterances.remove(it)?.complete(Unit) }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        utteranceId?.let {
                            pendingUtterances.remove(it)
                                ?.completeExceptionally(IllegalStateException("TTS gagal mensintesis audio."))
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        utteranceId?.let {
                            pendingUtterances.remove(it)
                                ?.completeExceptionally(IllegalStateException("TTS gagal (kode $errorCode)."))
                        }
                    }
                })

                val targetVoice = if (!voiceName.isNullOrBlank()) {
                    runCatching { tts.voices }.getOrNull()?.firstOrNull {
                        it.name == voiceName && it.locale?.language?.equals("id", ignoreCase = true) == true
                    }
                } else {
                    null
                }
                if (targetVoice != null) {
                    tts.voice = targetVoice
                } else {
                    val langRes = tts.setLanguage(Locale.forLanguageTag("id-ID"))
                    if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                        throw IllegalStateException("Suara Bahasa Indonesia belum terpasang di TTS perangkat.")
                    }
                }
                tts.setPitch(clampedPitch)
                tts.setSpeechRate(clampedSpeed)

                val targetPack = voicePackManager.createOrUpdatePack(
                    id = packId ?: VoicePackManager.newPackId(),
                    name = cleanName,
                    sourceType = VoiceSourceType.SYSTEM_RENDERED,
                    voiceName = targetVoice?.name ?: voiceName,
                    stylePrompt = "pitch=${String.format(Locale.US, "%.2f", clampedPitch)},speed=${String.format(Locale.US, "%.2f", clampedSpeed)}"
                )

                val specs = VoicePackComposer.REQUIRED_SPECS
                val failed = linkedMapOf<String, String>()
                var savedCount = 0

                for ((index, spec) in specs.withIndex()) {
                    if (!coroutineContext.isActive) break
                    val spokenText = spokenTextForSpec(spec, prefixText)
                    onProgress(
                        SystemPackBuildProgress(
                            completed = index,
                            total = specs.size,
                            currentLabel = "${spec.clipKey} (\"$spokenText\")",
                            failedClips = failed.toMap()
                        )
                    )

                    val clipResult = synthesizeAndSaveWithRetry(
                        tts = tts,
                        pendingUtterances = pendingUtterances,
                        packId = targetPack.id,
                        packName = targetPack.name,
                        clipKey = spec.clipKey,
                        spokenText = spokenText
                    )
                    clipResult.onSuccess {
                        savedCount++
                    }.onFailure { err ->
                        failed[spec.clipKey] = err.message ?: "Gagal merender klip"
                    }
                }

                onProgress(
                    SystemPackBuildProgress(
                        completed = specs.size,
                        total = specs.size,
                        currentLabel = if (failed.isEmpty()) "Selesai (21/21)" else "Selesai dengan ${failed.size} klip gagal",
                        failedClips = failed.toMap()
                    )
                )

                SystemPackBuildResult(
                    pack = targetPack,
                    savedCount = savedCount,
                    failedClips = failed
                )
            } finally {
                pendingUtterances.values.forEach { it.cancel() }
                pendingUtterances.clear()
                runCatching { tts.stop() }
                runCatching { tts.shutdown() }
            }
        }
    }

    private suspend fun synthesizeAndSaveWithRetry(
        tts: TextToSpeech,
        pendingUtterances: ConcurrentHashMap<String, CompletableDeferred<Unit>>,
        packId: String,
        packName: String,
        clipKey: String,
        spokenText: String
    ): Result<Unit> {
        var lastError: Throwable? = null
        repeat(MAX_ATTEMPTS) {
            val tmpFile = File(appContext.cacheDir, "tts_synth_${clipKey}_${System.nanoTime()}.wav")
            try {
                val utteranceId = "sys_${clipKey}_${UUID.randomUUID()}"
                val done = CompletableDeferred<Unit>()
                pendingUtterances[utteranceId] = done
                val params = Bundle()
                val code = tts.synthesizeToFile(spokenText, params, tmpFile, utteranceId)
                if (code != TextToSpeech.SUCCESS) {
                    pendingUtterances.remove(utteranceId)
                    throw IllegalStateException("synthesizeToFile gagal (kode $code).")
                }
                withTimeout(SYNTH_TIMEOUT_MS) { done.await() }

                val decoded24k = AudioFileDecoder.decodeFileToPcm24k(tmpFile).getOrThrow()
                when (val processed = PcmAudioProcessor.trimSilenceAndNormalize(decoded24k, PcmAudioProcessor.SAMPLE_RATE)) {
                    RecordingProcessResult.SilentOrEmpty -> {
                        throw IllegalStateException("Output TTS hening atau kosong.")
                    }
                    is RecordingProcessResult.Accepted -> {
                        voicePackManager.saveClipVerified(
                            packId = packId,
                            packName = packName,
                            sourceType = VoiceSourceType.SYSTEM_RENDERED,
                            clipKey = clipKey,
                            samples24k = processed.samples,
                            rmsDbfs = processed.rmsDbfs
                        ).getOrThrow()
                        return Result.success(Unit)
                    }
                }
            } catch (e: Exception) {
                lastError = e
            } finally {
                tmpFile.delete()
            }
        }
        return Result.failure(lastError ?: IllegalStateException("Gagal membuat klip $clipKey."))
    }

    companion object {
        const val MAX_ATTEMPTS = 2 // 1 initial attempt + 1 automatic retry
        private const val SYNTH_TIMEOUT_MS = 12_000L

        fun spokenTextForSpec(spec: VoiceClipPromptSpec, prefixText: String): String =
            if (spec.clipKey == "PREFIX") {
                prefixText.trim().ifEmpty { com.example.data.local.QrisSoundDefaults.DEFAULT_PREFIX }
            } else {
                spec.spokenText
            }
    }
}
