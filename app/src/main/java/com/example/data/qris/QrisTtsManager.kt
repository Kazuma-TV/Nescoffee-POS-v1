package com.example.data.qris

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

enum class TtsVoiceStatus {
    INITIALIZING,
    INDONESIAN_READY,
    MISSING_INDONESIAN_VOICE,
    UNAVAILABLE
}

data class SystemTtsVoiceInfo(
    val name: String,
    val displayLabel: String,
    val requiresNetwork: Boolean
)

/**
 * Queued offline TextToSpeech announcer with multi-engine fallback (default -> Google TTS ->
 * remaining discovered engines), Indonesian locale fallback chain (id-ID -> in-ID -> id -> default),
 * transient audio focus & ducking, min cashier volume raise/restore, repeat count (1-3),
 * short vibration, diagnostics, and beep fallback.
 */
class QrisTtsManager(private val appContext: Context) : TextToSpeech.OnInitListener {

    private data class QueuedSpeech(
        val text: String,
        val repeatCount: Int,
        val voiceName: String?,
        val pitch: Float,
        val speed: Float,
        val minVolumeEnabled: Boolean,
        val vibrate: Boolean
    )

    private val _voiceStatus = MutableStateFlow(TtsVoiceStatus.INITIALIZING)
    val voiceStatus: StateFlow<TtsVoiceStatus> = _voiceStatus.asStateFlow()

    private val _indonesianVoices = MutableStateFlow<List<SystemTtsVoiceInfo>>(emptyList())
    val indonesianVoices: StateFlow<List<SystemTtsVoiceInfo>> = _indonesianVoices.asStateFlow()

    private val _activeEnginePackage = MutableStateFlow<String?>(null)
    val activeEnginePackage: StateFlow<String?> = _activeEnginePackage.asStateFlow()

    private val _activeLocaleTag = MutableStateFlow<String?>(null)
    val activeLocaleTag: StateFlow<String?> = _activeLocaleTag.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    @Volatile
    private var tts: TextToSpeech? = null

    @Volatile
    private var initialized = false

    @Volatile
    private var fallbackLocaleReady = false

    @Volatile
    private var selectedLocale: Locale? = null

    @Volatile
    private var engineCandidates: List<String?> = TtsLocaleFallbackPolicy.buildEngineFallbackOrder(emptyList())

    @Volatile
    private var currentEngineIndex: Int = 0

    @Volatile
    private var tryingEnginePackage: String? = null

    @Volatile
    var onSpeechFailure: ((String) -> Unit)? = null

    @Volatile
    var fallbackBeepHandler: ((Boolean) -> Unit)? = null

    private val pendingQueue = ConcurrentLinkedQueue<QueuedSpeech>()
    private val activeUtterances = AtomicInteger(0)

    @Volatile
    private var raisedFromStreamVolume: Int? = null

    private val audioManager: AudioManager?
        get() = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val legacyFocusListener = AudioManager.OnAudioFocusChangeListener { }

    @Volatile
    private var currentFocusRequest: AudioFocusRequest? = null

    // TextToSpeech initializes lazily on first announcement or voice-settings access
    // to avoid blocking MainActivity cold-start frames with TTS service binding IPC.

    fun ensureInitialized() {
        if (tts != null) return
        currentEngineIndex = 0
        _voiceStatus.value = TtsVoiceStatus.INITIALIZING
        _lastError.value = null
        tryNextEngine()
    }

    /** Cleanly shuts down the active engine and restarts the full engine/locale fallback chain. */
    fun reloadEngine() {
        shutdown()
        engineCandidates = TtsLocaleFallbackPolicy.buildEngineFallbackOrder(emptyList())
        currentEngineIndex = 0
        _voiceStatus.value = TtsVoiceStatus.INITIALIZING
        _activeEnginePackage.value = null
        _activeLocaleTag.value = null
        _lastError.value = null
        fallbackLocaleReady = false
        selectedLocale = null
        tryNextEngine()
    }

    private fun tryNextEngine() {
        while (currentEngineIndex < engineCandidates.size) {
            val candidatePkg = engineCandidates[currentEngineIndex]
            currentEngineIndex++
            tryingEnginePackage = candidatePkg
            try {
                val created = if (candidatePkg == null) {
                    TextToSpeech(appContext, this)
                } else {
                    TextToSpeech(appContext, this, candidatePkg)
                }
                tts = created
                return
            } catch (e: Exception) {
                _lastError.value = "Mesin ${candidatePkg ?: "default"} gagal dibuka: ${e.message ?: "error"}"
            }
        }
        initialized = false
        fallbackLocaleReady = false
        _voiceStatus.value = TtsVoiceStatus.UNAVAILABLE
        _indonesianVoices.value = emptyList()
        val msg = _lastError.value ?: "Tidak ada mesin TTS yang dapat diinisialisasi"
        onSpeechFailure?.invoke(msg)
        drainFallbackQueue()
    }

    override fun onInit(status: Int) {
        val engine = tts
        if (status != TextToSpeech.SUCCESS || engine == null) {
            val failedPkg = tryingEnginePackage ?: "default"
            // Expand candidate list once with discovered engines if available
            val discovered = runCatching { engine?.engines?.mapNotNull { it.name } }.getOrNull().orEmpty()
            if (discovered.isNotEmpty()) {
                val expanded = TtsLocaleFallbackPolicy.buildEngineFallbackOrder(discovered)
                val alreadyTried = engineCandidates.take(currentEngineIndex).toSet()
                engineCandidates = expanded
                val nextIdx = engineCandidates.indexOfFirst { it !in alreadyTried }
                currentEngineIndex = if (nextIdx >= 0) nextIdx else engineCandidates.size
            }
            runCatching { engine?.shutdown() }
            tts = null
            initialized = false
            _lastError.value = "Inisialisasi mesin TTS '$failedPkg' gagal (kode $status)"
            if (currentEngineIndex < engineCandidates.size) {
                tryNextEngine()
                return
            }
            _voiceStatus.value = TtsVoiceStatus.UNAVAILABLE
            _indonesianVoices.value = emptyList()
            onSpeechFailure?.invoke("TTS sistem tidak tersedia setelah mencoba semua mesin (kode $status)")
            drainFallbackQueue()
            return
        }

        engine.setAudioAttributes(speechAudioAttributes())
        val activePkg = runCatching { engine.defaultEngine }.getOrNull()
            ?: tryingEnginePackage
            ?: "default"
        _activeEnginePackage.value = activePkg

        val (resolvedStatus, resolvedLocale, usedFallback) = applyLocaleFallbackChain(engine)
        initialized = true
        fallbackLocaleReady = usedFallback
        selectedLocale = resolvedLocale
        _activeLocaleTag.value = resolvedLocale?.toLanguageTag()
        _voiceStatus.value = resolvedStatus
        if (resolvedStatus == TtsVoiceStatus.INDONESIAN_READY) {
            _lastError.value = null
        } else {
            _lastError.value = if (usedFallback) {
                "Suara Indonesia belum terpasang; sementara memakai locale ${resolvedLocale?.toLanguageTag() ?: "default"}"
            } else {
                "Suara Bahasa Indonesia tidak terpasang pada mesin $activePkg"
            }
        }

        refreshIndonesianVoices()
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                if (activeUtterances.decrementAndGet() <= 0) {
                    activeUtterances.set(0)
                    abandonAudioFocus()
                    restoreVolumeIfRaised()
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (activeUtterances.decrementAndGet() <= 0) {
                    activeUtterances.set(0)
                    abandonAudioFocus()
                    restoreVolumeIfRaised()
                }
                val msg = "Pemutaran suara TTS sistem gagal"
                _lastError.value = msg
                onSpeechFailure?.invoke(msg)
                triggerFallbackBeep(false)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                if (activeUtterances.decrementAndGet() <= 0) {
                    activeUtterances.set(0)
                    abandonAudioFocus()
                    restoreVolumeIfRaised()
                }
                val msg = "Pemutaran suara TTS sistem gagal (kode $errorCode)"
                _lastError.value = msg
                onSpeechFailure?.invoke(msg)
                triggerFallbackBeep(false)
            }
        })

        while (true) {
            val next = pendingQueue.poll() ?: break
            speakNowOrFallback(next)
        }
    }

    private fun applyLocaleFallbackChain(engine: TextToSpeech): Triple<TtsVoiceStatus, Locale?, Boolean> {
        val chain = TtsLocaleFallbackPolicy.buildLocaleFallbackChain(Locale.getDefault())
        for (locale in chain) {
            val code = runCatching { engine.setLanguage(locale) }.getOrElse { TextToSpeech.LANG_NOT_SUPPORTED }
            if (TtsLocaleFallbackPolicy.isLanguageSupported(code)) {
                return if (TtsLocaleFallbackPolicy.isIndonesianLocale(locale)) {
                    Triple(TtsVoiceStatus.INDONESIAN_READY, locale, false)
                } else {
                    Triple(TtsVoiceStatus.MISSING_INDONESIAN_VOICE, locale, true)
                }
            }
        }
        return Triple(TtsVoiceStatus.MISSING_INDONESIAN_VOICE, null, false)
    }

    fun refreshIndonesianVoices(): List<SystemTtsVoiceInfo> {
        val engine = tts
        if (engine == null || !initialized) return emptyList()
        val rawVoices: Set<Voice> = runCatching { engine.voices }.getOrNull().orEmpty()
        val filtered = rawVoices
            .filter { v -> TtsLocaleFallbackPolicy.isIndonesianLocale(v.locale) }
            .sortedWith(
                compareBy<Voice> { it.isNetworkConnectionRequired }
                    .thenBy { it.name.lowercase(Locale.ROOT) }
            )
            .mapIndexed { idx, v ->
                val shortTag = formatVoiceDisplayLabel(v.name, idx + 1, v.isNetworkConnectionRequired)
                SystemTtsVoiceInfo(
                    name = v.name,
                    displayLabel = shortTag,
                    requiresNetwork = v.isNetworkConnectionRequired
                )
            }
        _indonesianVoices.value = filtered
        return filtered
    }

    private fun formatVoiceDisplayLabel(rawName: String, index: Int, requiresNetwork: Boolean): String {
        val tail = rawName.substringAfterLast('-').ifBlank { rawName }
        val clean = tail.replace("_", " ").uppercase(Locale.ROOT)
        val tag = if (requiresNetwork) "Online" else "Offline"
        return "Suara $index ($clean • $tag)"
    }

    fun recheckIndonesianVoice() {
        val engine = tts
        if (engine == null) {
            ensureInitialized()
            return
        }
        if (!initialized) return
        val (resolvedStatus, resolvedLocale, usedFallback) = applyLocaleFallbackChain(engine)
        fallbackLocaleReady = usedFallback
        selectedLocale = resolvedLocale
        _activeLocaleTag.value = resolvedLocale?.toLanguageTag()
        _voiceStatus.value = resolvedStatus
        if (resolvedStatus == TtsVoiceStatus.INDONESIAN_READY) {
            _lastError.value = null
        }
        refreshIndonesianVoices()
    }

    fun enqueueAnnouncement(text: String, repeatCount: Int) {
        enqueueSystemAnnouncement(
            text = text,
            repeatCount = repeatCount,
            voiceName = null,
            pitch = 1.0f,
            speed = 1.0f,
            minVolumeEnabled = false,
            vibrate = true
        )
    }

    fun enqueueSystemAnnouncement(
        text: String,
        repeatCount: Int,
        voiceName: String?,
        pitch: Float,
        speed: Float,
        minVolumeEnabled: Boolean,
        vibrate: Boolean = true
    ) {
        val req = QueuedSpeech(
            text = text,
            repeatCount = repeatCount.coerceIn(1, 3),
            voiceName = voiceName,
            pitch = pitch.coerceIn(0.7f, 1.4f),
            speed = speed.coerceIn(0.7f, 1.3f),
            minVolumeEnabled = minVolumeEnabled,
            vibrate = vibrate
        )
        if (req.vibrate) vibrateShort()
        if (tts == null && _voiceStatus.value == TtsVoiceStatus.INITIALIZING) {
            pendingQueue.add(req)
            ensureInitialized()
            return
        }
        if (!initialized && _voiceStatus.value == TtsVoiceStatus.INITIALIZING) {
            pendingQueue.add(req)
            return
        }
        speakNowOrFallback(req)
    }

    fun testSystemVoice(
        voiceName: String?,
        pitch: Float,
        speed: Float,
        sampleText: String,
        minVolumeEnabled: Boolean = false
    ) {
        enqueueSystemAnnouncement(
            text = sampleText,
            repeatCount = 1,
            voiceName = voiceName,
            pitch = pitch,
            speed = speed,
            minVolumeEnabled = minVolumeEnabled,
            vibrate = false
        )
    }

    private fun speakNowOrFallback(req: QueuedSpeech) {
        val engine = tts
        val canSpeak = engine != null && initialized &&
            (_voiceStatus.value == TtsVoiceStatus.INDONESIAN_READY || fallbackLocaleReady)
        if (!canSpeak) {
            val msg = if (_voiceStatus.value == TtsVoiceStatus.MISSING_INDONESIAN_VOICE) {
                "Suara Bahasa Indonesia tidak terpasang, memakai nada beep"
            } else {
                "TTS sistem tidak tersedia, memakai nada beep"
            }
            _lastError.value = msg
            onSpeechFailure?.invoke(msg)
            repeat(req.repeatCount) { triggerFallbackBeep(req.minVolumeEnabled) }
            return
        }

        // Apply selected Indonesian voice if still installed; otherwise resolved fallback locale.
        val targetVoice = if (!req.voiceName.isNullOrBlank()) {
            runCatching { engine.voices }.getOrNull()?.firstOrNull {
                it.name == req.voiceName && TtsLocaleFallbackPolicy.isIndonesianLocale(it.locale)
            }
        } else {
            null
        }
        if (targetVoice != null) {
            runCatching { engine.setVoice(targetVoice) }
        } else {
            val loc = selectedLocale ?: Locale("id", "ID")
            runCatching { engine.setLanguage(loc) }
        }
        engine.setPitch(req.pitch)
        engine.setSpeechRate(req.speed)

        maybeRaiseVolume(req.minVolumeEnabled)
        requestTransientDuckFocus()
        repeat(req.repeatCount) {
            val id = "qris_${UUID.randomUUID()}"
            activeUtterances.incrementAndGet()
            val code = engine.speak(req.text, TextToSpeech.QUEUE_ADD, null, id)
            if (code != TextToSpeech.SUCCESS) {
                if (activeUtterances.decrementAndGet() <= 0) {
                    activeUtterances.set(0)
                    abandonAudioFocus()
                    restoreVolumeIfRaised()
                }
                val msg = "Gagal mengantrekan suara TTS sistem (kode $code)"
                _lastError.value = msg
                onSpeechFailure?.invoke(msg)
                triggerFallbackBeep(req.minVolumeEnabled)
            }
        }
    }

    private fun drainFallbackQueue() {
        while (true) {
            val next = pendingQueue.poll() ?: break
            repeat(next.repeatCount) { triggerFallbackBeep(next.minVolumeEnabled) }
        }
    }

    private fun triggerFallbackBeep(minVolumeEnabled: Boolean) {
        val customHandler = fallbackBeepHandler
        if (customHandler != null) {
            customHandler.invoke(minVolumeEnabled)
        } else {
            playFallbackBeep()
        }
    }

    fun playFallbackBeep() {
        var tone: ToneGenerator? = null
        try {
            requestTransientDuckFocus()
            tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 220)
        } catch (_: Exception) {
            // Audio unavailable
        } finally {
            tone?.let { tg ->
                runCatching {
                    Thread.sleep(240L)
                    tg.release()
                }
            }
            if (activeUtterances.get() <= 0) {
                abandonAudioFocus()
            }
        }
    }

    private fun maybeRaiseVolume(minVolumeEnabled: Boolean) {
        if (!minVolumeEnabled) return
        val am = audioManager ?: return
        if (raisedFromStreamVolume != null) return
        try {
            val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val targetMin = ((max * 0.75f).toInt()).coerceIn(1, max)
            if (current < targetMin) {
                raisedFromStreamVolume = current
                am.setStreamVolume(AudioManager.STREAM_MUSIC, targetMin, 0)
            }
        } catch (_: Exception) {
        }
    }

    private fun restoreVolumeIfRaised() {
        val prev = raisedFromStreamVolume ?: return
        raisedFromStreamVolume = null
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
            // Ignore audio focus exceptions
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
            // Ignore
        }
    }

    fun vibrateShort() {
        try {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(180L, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(180L)
                }
            }
        } catch (_: Exception) {
            // Ignore vibration failures
        }
    }

    private fun speechAudioAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

    fun shutdown() {
        activeUtterances.set(0)
        abandonAudioFocus()
        restoreVolumeIfRaised()
        tts?.stop()
        tts?.shutdown()
        tts = null
        initialized = false
        fallbackLocaleReady = false
    }
}
