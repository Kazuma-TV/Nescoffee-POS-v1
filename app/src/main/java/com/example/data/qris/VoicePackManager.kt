package com.example.data.qris

import android.content.Context
import android.net.Uri
import com.example.data.local.AppDatabase
import com.example.data.local.entity.VoiceClipEntity
import com.example.data.local.entity.VoicePackEntity
import com.example.data.local.entity.VoicePackWithClips
import com.example.data.local.entity.VoiceSourceType
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@JsonClass(generateAdapter = true)
data class VoicePackZipManifest(
    val formatVersion: Int = 2,
    val name: String,
    val sourceType: String,
    val voiceName: String? = null,
    val stylePrompt: String? = null,
    val modelId: String? = null,
    val rightsConfirmed: Boolean = false,
    val confirmedAt: Long? = null,
    val effectPreset: String = "NORMAL",
    val effectPitchSemitones: Int = 0,
    val clips: List<VoicePackZipClipMeta> = emptyList()
)

@JsonClass(generateAdapter = true)
data class VoicePackZipClipMeta(
    val clipKey: String,
    val durationMs: Int,
    val sampleRate: Int = 24_000,
    val rmsDbfs: Double = -20.0
)

data class PackIntegrityReport(
    val packId: String,
    val packName: String,
    val validKeys: Set<String>,
    val missingOrCorruptKeys: List<String>
) {
    val isComplete: Boolean get() = VoicePackComposer.allRequiredPresent(validKeys) && missingOrCorruptKeys.isEmpty()
}

data class SavedClipResult(
    val pack: VoicePackEntity,
    val clip: VoiceClipEntity
)

data class ResolvedVoicePackPlayback(
    val pack: VoicePackEntity,
    val clipFiles: List<File>,
    val effectPreset: String,
    val effectPitchSemitones: Int
)

/**
 * Manages local-only voice packs under `<filesDir>/voices/<packId>/<clipKey>.pcm`
 * and Room metadata (`voice_packs` / `voice_clips`), plus standalone pack ZIP export/import.
 *
 * Clip persistence runs in an application-scoped `Dispatchers.IO` scope (never cancelled by
 * composable/dialog dismissal) using strict order:
 * write file -> flush + fd.sync() -> re-read & verify length -> upsert Room row.
 */
class VoicePackManager(
    private val appContext: Context,
    private val database: AppDatabase
) {
    private val dao = database.voicePackDao()
    private val moshi = Moshi.Builder().build()
    private val manifestAdapter = moshi.adapter(VoicePackZipManifest::class.java)
    private val persistenceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _integrityIssues = MutableStateFlow<Map<String, PackIntegrityReport>>(emptyMap())
    val integrityIssues: StateFlow<Map<String, PackIntegrityReport>> = _integrityIssues.asStateFlow()

    val voicesRootDir: File
        get() = File(appContext.filesDir, "voices").apply { mkdirs() }

    fun observeAllPacksWithClips(): Flow<List<VoicePackWithClips>> =
        dao.observeAllPacksWithClips()

    fun packDir(packId: String): File =
        File(voicesRootDir, packId).apply { mkdirs() }

    fun clipFile(packId: String, clipKey: String): File =
        File(packDir(packId), "$clipKey.pcm")

    suspend fun getPackWithClips(packId: String): VoicePackWithClips? =
        dao.getPackWithClips(packId)

    suspend fun createOrUpdatePack(
        id: String = newPackId(),
        name: String,
        sourceType: String,
        voiceName: String? = null,
        stylePrompt: String? = null,
        modelId: String? = null,
        rightsConfirmed: Boolean? = null,
        confirmedAt: Long? = null,
        effectPreset: String? = null,
        effectPitchSemitones: Int? = null
    ): VoicePackEntity = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val existing = dao.getPackWithClips(id)?.pack
        val resolvedRights = rightsConfirmed
            ?: existing?.rightsConfirmed
            ?: !VoiceSourceType.isImportedCustom(sourceType)
        val resolvedConfirmedAt = when {
            !resolvedRights -> null
            confirmedAt != null -> confirmedAt
            existing?.confirmedAt != null -> existing.confirmedAt
            else -> now
        }
        val entity = VoicePackEntity(
            id = id,
            name = name.trim().ifEmpty { "Paket Suara" },
            sourceType = sourceType,
            voiceName = voiceName ?: existing?.voiceName,
            stylePrompt = stylePrompt ?: existing?.stylePrompt,
            modelId = modelId ?: existing?.modelId,
            createdAtMillis = existing?.createdAtMillis ?: now,
            updatedAtMillis = now,
            rightsConfirmed = resolvedRights,
            confirmedAt = resolvedConfirmedAt,
            effectPreset = effectPreset ?: existing?.effectPreset ?: com.example.data.local.entity.VoiceEffectPreset.NORMAL,
            effectPitchSemitones = effectPitchSemitones ?: existing?.effectPitchSemitones ?: 0
        )
        dao.upsertPack(entity)
        packDir(id)
        entity
    }

    suspend fun setRightsConfirmed(packId: String, confirmed: Boolean) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        dao.updateRightsConfirmed(
            packId = packId,
            confirmed = confirmed,
            confirmedAt = if (confirmed) now else null,
            updatedAt = now
        )
    }

    suspend fun setEffects(packId: String, preset: String, semitones: Int) = withContext(Dispatchers.IO) {
        dao.updateEffects(
            packId = packId,
            preset = preset,
            semitones = semitones.coerceIn(VoiceEffectsProcessor.MIN_PITCH_SEMITONES, 7),
            updatedAt = System.currentTimeMillis()
        )
    }

    /**
     * Persists a single clip safely in the application-scoped IO coroutine:
     * 1) ensures draft pack exists
     * 2) writes 24 kHz mono PCM16 bytes
     * 3) flushes and calls fd.sync()
     * 4) re-reads file length to verify write integrity
     * 5) upserts voice_clips row & touches pack timestamp
     */
    suspend fun saveClipVerified(
        packId: String?,
        packName: String,
        sourceType: String,
        clipKey: String,
        samples24k: ShortArray,
        rmsDbfs: Double,
        rightsConfirmed: Boolean? = null
    ): Result<SavedClipResult> {
        val deferred = persistenceScope.async {
            runCatching {
                val targetPack = if (!packId.isNullOrBlank()) {
                    createOrUpdatePack(
                        id = packId,
                        name = packName,
                        sourceType = sourceType,
                        rightsConfirmed = rightsConfirmed
                    )
                } else {
                    createOrUpdatePack(
                        name = packName,
                        sourceType = sourceType,
                        rightsConfirmed = rightsConfirmed
                    )
                }
                val clip = saveClipPcmInternal(targetPack.id, clipKey, samples24k, rmsDbfs)
                SavedClipResult(pack = targetPack, clip = clip)
            }
        }
        return deferred.await()
    }

    suspend fun saveClipPcm(
        packId: String,
        clipKey: String,
        samples24k: ShortArray,
        rmsDbfs: Double
    ): VoiceClipEntity {
        val deferred = persistenceScope.async {
            saveClipPcmInternal(packId, clipKey, samples24k, rmsDbfs)
        }
        return deferred.await()
    }

    private suspend fun saveClipPcmInternal(
        packId: String,
        clipKey: String,
        samples24k: ShortArray,
        rmsDbfs: Double
    ): VoiceClipEntity {
        val pcmBytes = PcmAudioProcessor.shortsToBytesLe(samples24k)
        require(pcmBytes.isNotEmpty()) { "Data audio kosong, klip tidak disimpan." }

        val file = clipFile(packId, clipKey)
        file.parentFile?.mkdirs()
        writeBytesSyncedAndVerify(file, pcmBytes)

        val durationMs = ((samples24k.size.toLong() * 1000L) / PcmAudioProcessor.SAMPLE_RATE)
            .toInt()
            .coerceAtLeast(1)
        val now = System.currentTimeMillis()
        val entity = VoiceClipEntity(
            packId = packId,
            clipKey = clipKey,
            filePath = file.absolutePath,
            durationMs = durationMs,
            sampleRate = PcmAudioProcessor.SAMPLE_RATE,
            rmsDbfs = rmsDbfs,
            createdAtMillis = now
        )
        dao.upsertClip(entity)
        dao.touchPack(packId, now)
        return entity
    }

    suspend fun renamePack(packId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        dao.renamePack(packId, clean, System.currentTimeMillis())
    }

    suspend fun deletePack(packId: String) = withContext(Dispatchers.IO) {
        dao.deletePack(packId)
        val dir = File(voicesRootDir, packId)
        if (dir.exists()) {
            dir.deleteRecursively()
        }
        _integrityIssues.value = _integrityIssues.value - packId
    }

    /**
     * Verifies every clip file for [packId] exists and is non-empty on disk.
     * Removes broken clip rows if missing? No — keeps record visible and reports missing keys
     * cleanly so the user can re-record/repair them.
     */
    suspend fun checkPackIntegrity(packId: String): PackIntegrityReport? = withContext(Dispatchers.IO) {
        val withClips = dao.getPackWithClips(packId) ?: return@withContext null
        val validKeys = mutableSetOf<String>()
        val missingOrCorrupt = mutableListOf<String>()

        val clipByKey = withClips.clips.associateBy { it.clipKey }
        for ((key, clip) in clipByKey) {
            val f = resolveActualFile(packId, clip)
            if (f.exists() && f.isFile && f.length() > 0L) {
                validKeys.add(key)
            } else {
                missingOrCorrupt.add(key)
            }
        }
        for (reqKey in VoicePackComposer.REQUIRED_KEYS_ORDERED) {
            if (reqKey !in validKeys && reqKey !in missingOrCorrupt) {
                missingOrCorrupt.add(reqKey)
            }
        }
        val report = PackIntegrityReport(
            packId = packId,
            packName = withClips.pack.name,
            validKeys = validKeys,
            missingOrCorruptKeys = missingOrCorrupt
        )
        _integrityIssues.value = if (report.missingOrCorruptKeys.isNotEmpty()) {
            _integrityIssues.value + (packId to report)
        } else {
            _integrityIssues.value - packId
        }
        report
    }

    /**
     * Startup check: repairs canonical clip paths after restore AND checks every pack's files.
     */
    suspend fun runStartupIntegrityCheck(): List<PackIntegrityReport> = withContext(Dispatchers.IO) {
        repairClipPathsIfNeeded()
        val packs = dao.getAllPacksOnce()
        val reports = mutableListOf<PackIntegrityReport>()
        val issuesMap = linkedMapOf<String, PackIntegrityReport>()
        for (pack in packs) {
            val report = checkPackIntegrity(pack.id) ?: continue
            reports.add(report)
            if (report.missingOrCorruptKeys.isNotEmpty()) {
                issuesMap[pack.id] = report
            }
        }
        _integrityIssues.value = issuesMap
        reports
    }

    /**
     * Resolves ordered PCM files and non-destructive playback effects for [amount] from [packId].
     * Returns null when the pack is missing, incomplete, has missing/empty files, or (if
     * [requireRightsConfirmed] is true) is an imported custom pack without confirmed rights.
     */
    suspend fun resolvePlaybackForAmount(
        packId: String,
        amount: Long,
        includePrefix: Boolean,
        requireRightsConfirmed: Boolean = true
    ): ResolvedVoicePackPlayback? = withContext(Dispatchers.IO) {
        val withClips = dao.getPackWithClips(packId) ?: return@withContext null
        val pack = withClips.pack
        if (requireRightsConfirmed && VoiceSourceType.isImportedCustom(pack.sourceType) && !pack.rightsConfirmed) {
            return@withContext null
        }
        val files = resolveClipFilesForAmount(packId, amount, includePrefix) ?: return@withContext null
        ResolvedVoicePackPlayback(
            pack = pack,
            clipFiles = files,
            effectPreset = pack.effectPreset,
            effectPitchSemitones = pack.effectPitchSemitones
        )
    }

    /**
     * Resolves ordered PCM files for [amount] from [packId], or null if pack/clips are incomplete
     * so callers fall back seamlessly to System TTS.
     */
    suspend fun resolveClipFilesForAmount(
        packId: String,
        amount: Long,
        includePrefix: Boolean
    ): List<File>? = withContext(Dispatchers.IO) {
        val withClips = dao.getPackWithClips(packId) ?: return@withContext null
        val usableMap = withClips.clips
            .associateBy { it.clipKey }
            .filterValues { clip ->
                val f = resolveActualFile(packId, clip)
                f.exists() && f.isFile && f.length() > 0L
            }
        val sequence = VoicePackComposer.composeClipSequence(
            amount = amount,
            availableKeys = usableMap.keys,
            includePrefix = includePrefix
        ) ?: return@withContext null

        val files = sequence.mapNotNull { key ->
            usableMap[key]?.let { resolveActualFile(packId, it) }?.takeIf { it.exists() && it.length() > 0L }
        }
        if (files.size == sequence.size) files else null
    }

    /** Reconciles stored DB paths after a local snapshot restore if needed. */
    suspend fun repairClipPathsIfNeeded() = withContext(Dispatchers.IO) {
        val allClips = dao.getAllClipsOnce()
        for (clip in allClips) {
            val canonical = clipFile(clip.packId, clip.clipKey)
            if (clip.filePath != canonical.absolutePath && canonical.exists()) {
                dao.updateClipPath(clip.packId, clip.clipKey, canonical.absolutePath)
            }
        }
    }

    suspend fun exportPackToZipUri(packId: String, uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val withClips = dao.getPackWithClips(packId)
                ?: throw IllegalStateException("Paket suara tidak ditemukan.")
            val validClips = withClips.clips.filter { clip ->
                val f = resolveActualFile(packId, clip)
                f.exists() && f.isFile && f.length() > 0L
            }
            if (!VoicePackComposer.allRequiredPresent(validClips.map { it.clipKey }.toSet())) {
                throw IllegalStateException("Paket suara belum lengkap (minimal 21 klip wajib).")
            }
            val manifest = VoicePackZipManifest(
                formatVersion = 2,
                name = withClips.pack.name,
                sourceType = withClips.pack.sourceType,
                voiceName = withClips.pack.voiceName,
                stylePrompt = withClips.pack.stylePrompt,
                modelId = withClips.pack.modelId,
                rightsConfirmed = withClips.pack.rightsConfirmed,
                confirmedAt = withClips.pack.confirmedAt,
                effectPreset = withClips.pack.effectPreset,
                effectPitchSemitones = withClips.pack.effectPitchSemitones,
                clips = validClips.map {
                    VoicePackZipClipMeta(
                        clipKey = it.clipKey,
                        durationMs = it.durationMs,
                        sampleRate = it.sampleRate,
                        rmsDbfs = it.rmsDbfs
                    )
                }
            )
            val os = appContext.contentResolver.openOutputStream(uri)
                ?: throw IllegalStateException("Tidak dapat membuka tujuan file ZIP.")
            ZipOutputStream(os).use { zos ->
                zos.putNextEntry(ZipEntry("manifest.json"))
                zos.write(manifestAdapter.toJson(manifest).toByteArray(Charsets.UTF_8))
                zos.closeEntry()
                for (clip in validClips) {
                    val f = resolveActualFile(packId, clip)
                    zos.putNextEntry(ZipEntry("clips/${clip.clipKey}.pcm"))
                    FileInputStream(f).use { input -> input.copyTo(zos) }
                    zos.closeEntry()
                }
            }
        }
    }

    suspend fun importPackFromZipUri(uri: Uri): Result<VoicePackEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val tempZip = File(appContext.cacheDir, "vp_import_${System.currentTimeMillis()}.zip")
            try {
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tempZip).use { out -> input.copyTo(out) }
                } ?: throw IllegalStateException("Tidak dapat membaca file ZIP.")

                var manifest: VoicePackZipManifest? = null
                val clipBytes = linkedMapOf<String, ByteArray>()
                ZipInputStream(FileInputStream(tempZip)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            when {
                                entry.name == "manifest.json" -> {
                                    val json = zis.readBytes().toString(Charsets.UTF_8)
                                    manifest = manifestAdapter.fromJson(json)
                                }
                                entry.name.startsWith("clips/") && entry.name.endsWith(".pcm") -> {
                                    val key = entry.name.removePrefix("clips/").removeSuffix(".pcm")
                                    if (key.isNotBlank() && !key.contains("..") && !key.contains("/")) {
                                        clipBytes[key] = zis.readBytes()
                                    }
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }

                val parsedManifest = manifest
                    ?: throw IllegalStateException("manifest.json tidak ditemukan atau rusak di dalam ZIP.")
                val validKeys = clipBytes.filterValues { it.isNotEmpty() }.keys
                if (!VoicePackComposer.allRequiredPresent(validKeys)) {
                    val missing = VoicePackComposer.missingRequiredKeys(validKeys)
                    throw IllegalStateException("Klip wajib belum lengkap (${missing.size} kurang: ${missing.joinToString(", ")}).")
                }

                val newPack = createOrUpdatePack(
                    name = parsedManifest.name.ifBlank { "Paket Impor" },
                    sourceType = VoiceSourceType.IMPOR_FILE,
                    voiceName = parsedManifest.voiceName,
                    stylePrompt = parsedManifest.stylePrompt,
                    modelId = parsedManifest.modelId,
                    rightsConfirmed = parsedManifest.rightsConfirmed,
                    confirmedAt = parsedManifest.confirmedAt,
                    effectPreset = parsedManifest.effectPreset,
                    effectPitchSemitones = parsedManifest.effectPitchSemitones
                )
                val metaByKey = parsedManifest.clips.associateBy { it.clipKey }
                val now = System.currentTimeMillis()
                val clipEntities = clipBytes.mapNotNull { (key, bytes) ->
                    if (bytes.isEmpty()) return@mapNotNull null
                    val dest = clipFile(newPack.id, key)
                    dest.parentFile?.mkdirs()
                    writeBytesSyncedAndVerify(dest, bytes)
                    val meta = metaByKey[key]
                    val samples = PcmAudioProcessor.bytesLeToShorts(bytes)
                    val durationMs = meta?.durationMs
                        ?: ((samples.size.toLong() * 1000L) / PcmAudioProcessor.SAMPLE_RATE).toInt()
                    val rms = meta?.rmsDbfs ?: PcmAudioProcessor.computeRmsAndPeakDbfs(samples).first
                    VoiceClipEntity(
                        packId = newPack.id,
                        clipKey = key,
                        filePath = dest.absolutePath,
                        durationMs = durationMs,
                        sampleRate = PcmAudioProcessor.SAMPLE_RATE,
                        rmsDbfs = rms,
                        createdAtMillis = now
                    )
                }
                dao.upsertClips(clipEntities)
                dao.touchPack(newPack.id, now)
                newPack
            } finally {
                tempZip.delete()
            }
        }
    }

    private fun resolveActualFile(packId: String, clip: VoiceClipEntity): File {
        val direct = File(clip.filePath)
        return if (direct.exists()) direct else clipFile(packId, clip.clipKey)
    }

    companion object {
        fun newPackId(): String = "vp_${UUID.randomUUID().toString().replace("-", "").take(12)}"

        /**
         * Pure helper used by persistence & tests: writes PCM bytes, flushes + calls `fd.sync()`,
         * and re-reads file length & content header to verify durability on disk.
         */
        fun writeBytesSyncedAndVerify(file: File, bytes: ByteArray) {
            VoiceRecorderValidator.writeAtomicAndVerify(
                targetFile = file,
                bytes = bytes,
                enforceMinBytes = false
            )
        }
    }
}
