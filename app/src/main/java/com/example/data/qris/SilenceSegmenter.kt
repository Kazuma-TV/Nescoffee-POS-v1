package com.example.data.qris

import kotlin.math.abs

data class AudioSegment(
    val id: Int,
    val startSample: Int,
    val endSampleExclusive: Int,
    val sampleRate: Int = PcmAudioProcessor.SAMPLE_RATE
) {
    val lengthSamples: Int get() = (endSampleExclusive - startSample).coerceAtLeast(0)
    val durationMs: Int get() = ((lengthSamples.toLong() * 1000L) / sampleRate).toInt().coerceAtLeast(1)

    fun extract(source: ShortArray): ShortArray {
        val s = startSample.coerceIn(0, source.size)
        val e = endSampleExclusive.coerceIn(s, source.size)
        return source.copyOfRange(s, e)
    }
}

/**
 * Pure Kotlin silence-based segmenter for "Satu rekaman panjang" (21 ordered voice clips).
 * Supports adjustable threshold (-60..-30 dBFS, default -45) and minimum pause (150..800 ms, default 400),
 * merging with previous segment, deleting stray segments, and live Indonesian hints.
 */
object SilenceSegmenter {
    const val MIN_THRESHOLD_DBFS = -60f
    const val MAX_THRESHOLD_DBFS = -30f
    const val DEFAULT_THRESHOLD_DBFS = -45f

    const val MIN_PAUSE_MS = 150
    const val MAX_PAUSE_MS = 800
    const val DEFAULT_PAUSE_MS = 400

    private const val MIN_SEGMENT_MS = 60
    private const val EDGE_PAD_MS = 20

    fun segmentBySilence(
        samples: ShortArray,
        sampleRate: Int = PcmAudioProcessor.SAMPLE_RATE,
        thresholdDbfs: Float = DEFAULT_THRESHOLD_DBFS,
        minPauseMs: Int = DEFAULT_PAUSE_MS
    ): List<AudioSegment> {
        if (samples.isEmpty()) return emptyList()
        val threshold = PcmAudioProcessor.amplitudeForDbfs(
            thresholdDbfs.coerceIn(MIN_THRESHOLD_DBFS, MAX_THRESHOLD_DBFS).toDouble()
        )
        val minPauseSamples = (sampleRate * minPauseMs.coerceIn(MIN_PAUSE_MS, MAX_PAUSE_MS)) / 1000
        val minSegmentSamples = (sampleRate * MIN_SEGMENT_MS) / 1000
        val padSamples = (sampleRate * EDGE_PAD_MS) / 1000

        // Find active speech runs separated by >= minPauseSamples of silence
        val rawRanges = mutableListOf<IntRange>()
        var inSpeech = false
        var speechStart = 0
        var lastActive = 0
        var silentRun = 0

        for (i in samples.indices) {
            val active = abs(samples[i].toInt()) >= threshold
            if (active) {
                if (!inSpeech) {
                    inSpeech = true
                    speechStart = i
                }
                lastActive = i
                silentRun = 0
            } else if (inSpeech) {
                silentRun++
                if (silentRun >= minPauseSamples) {
                    val endIncl = lastActive
                    if (endIncl - speechStart + 1 >= minSegmentSamples) {
                        rawRanges.add(speechStart..endIncl)
                    }
                    inSpeech = false
                    silentRun = 0
                }
            }
        }
        if (inSpeech && (lastActive - speechStart + 1 >= minSegmentSamples)) {
            rawRanges.add(speechStart..lastActive)
        }

        return rawRanges.mapIndexed { idx, range ->
            AudioSegment(
                id = idx + 1,
                startSample = (range.first - padSamples).coerceAtLeast(0),
                endSampleExclusive = (range.last + 1 + padSamples).coerceAtMost(samples.size),
                sampleRate = sampleRate
            )
        }
    }

    fun mergeWithPrevious(segments: List<AudioSegment>, index: Int): List<AudioSegment> {
        if (index <= 0 || index >= segments.size) return segments
        val prev = segments[index - 1]
        val curr = segments[index]
        val merged = AudioSegment(
            id = prev.id,
            startSample = prev.startSample,
            endSampleExclusive = maxOf(prev.endSampleExclusive, curr.endSampleExclusive),
            sampleRate = prev.sampleRate
        )
        return segments.toMutableList().apply {
            set(index - 1, merged)
            removeAt(index)
        }
    }

    fun removeAt(segments: List<AudioSegment>, index: Int): List<AudioSegment> {
        if (index !in segments.indices) return segments
        return segments.toMutableList().apply { removeAt(index) }
    }

    fun hintForCount(detectedCount: Int, targetCount: Int = VoicePackComposer.REQUIRED_SPECS.size): String =
        when {
            detectedCount == targetCount -> "Pas! $detectedCount dari $targetCount potongan siap disimpan."
            detectedCount > targetCount -> "Terlalu banyak potongan ($detectedCount/$targetCount) — naikkan jeda minimal atau gabungkan/hapus."
            else -> "Kurang potongan ($detectedCount/$targetCount) — turunkan jeda minimal atau cek ambang hening."
        }
}
