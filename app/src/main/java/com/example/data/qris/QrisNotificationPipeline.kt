package com.example.data.qris

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettings
import com.example.data.local.QrisNotificationParser
import com.example.data.local.QrisParseRules
import com.example.data.local.QrisReasonCode
import com.example.data.local.QrisSoundDefaults
import com.example.data.local.QrisVoiceSource
import com.example.data.local.SettingsRepository
import com.example.data.local.Terbilang
import com.example.data.local.entity.QrisNotificationEntity
import com.example.data.local.entity.QrisNotificationStatus
import com.example.util.formatDateTimeShort
import com.example.util.formatRupiah
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class QrisIncomingBanner(
    val id: Long,
    val amount: Long,
    val isSimulation: Boolean,
    val timestampMillis: Long
) {
    val message: String
        get() = if (isSimulation) {
            "SIMULASI • QRIS masuk ${formatRupiah(amount)}"
        } else {
            "QRIS masuk ${formatRupiah(amount)}"
        }
}

data class LiveQrisPaymentEvent(
    val notificationId: Long,
    val amount: Long,
    val receivedAt: Long,
    val packageName: String
)

data class AppNotificationStats(
    val lastSeenAtMillis: Long,
    val count: Int
)

data class QrisDiagnosaEntry(
    val timestampMillis: Long,
    val packageName: String,
    val appLabel: String?,
    val status: String,
    val reasonCode: String,
    val detail: String,
    val amount: Long?
)

/**
 * Coordinates NotificationListenerService state, local-only per-app notification stats (timestamps/counts only),
 * active hours, parsing with reason codes, deduplication, last-30 diagnosa ring buffer, TTS queue,
 * foreground banners, local 30-day log cleanup, and one-shot matching with open QRIS payment sheets.
 */
class QrisNotificationPipeline(
    private val appContext: Context,
    private val database: AppDatabase,
    private val settingsRepository: SettingsRepository,
    val ttsManager: QrisTtsManager,
    val pcmAudioEngine: PcmAudioEngine = PcmAudioEngine(appContext),
    val voicePackManager: VoicePackManager = VoicePackManager(appContext, database),
    val voicePackRecorder: VoicePackRecorder = VoicePackRecorder()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val statsPrefs by lazy {
        appContext.getSharedPreferences(PREFS_APP_STATS, Context.MODE_PRIVATE)
    }

    private val _isListenerConnected = MutableStateFlow(false)
    val isListenerConnected: StateFlow<Boolean> = _isListenerConnected.asStateFlow()

    // Local-only per-app timestamp/count telemetry for selected source apps. NEVER stores notification content.
    private val _appStats = MutableStateFlow<Map<String, AppNotificationStats>>(emptyMap())
    val appStats: StateFlow<Map<String, AppNotificationStats>> = _appStats.asStateFlow()

    private val _diagnosaEntries = MutableStateFlow<List<QrisDiagnosaEntry>>(emptyList())
    val diagnosaEntries: StateFlow<List<QrisDiagnosaEntry>> = _diagnosaEntries.asStateFlow()

    private val _bannerEvents = MutableSharedFlow<QrisIncomingBanner>(extraBufferCapacity = 16)
    val bannerEvents: SharedFlow<QrisIncomingBanner> = _bannerEvents.asSharedFlow()

    private val _livePayments = MutableSharedFlow<LiveQrisPaymentEvent>(extraBufferCapacity = 16)
    val livePayments: SharedFlow<LiveQrisPaymentEvent> = _livePayments.asSharedFlow()

    private val _voiceWarnings = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val voiceWarnings: SharedFlow<String> = _voiceWarnings.asSharedFlow()

    private val claimedNotificationIds = mutableSetOf<Long>()

    @Volatile
    var isAppInForeground: Boolean = false

    init {
        loadAppStatsFromPrefs()
        ttsManager.fallbackBeepHandler = { minVol ->
            pcmAudioEngine.playFallbackBeepAsync(minVolumeEnabled = minVol)
        }
        ttsManager.onSpeechFailure = { errorMessage ->
            appendDiagnosa(
                QrisDiagnosaEntry(
                    timestampMillis = System.currentTimeMillis(),
                    packageName = appContext.packageName,
                    appLabel = "Suara QRIS",
                    status = "SUARA_GAGAL",
                    reasonCode = QrisReasonCode.SUARA_GAGAL,
                    detail = errorMessage,
                    amount = null
                )
            )
            _voiceWarnings.tryEmit(errorMessage)
        }
    }

    fun onListenerConnected() {
        _isListenerConnected.value = true
    }

    fun onListenerDisconnected() {
        _isListenerConnected.value = false
    }

    fun isNotificationAccessGranted(): Boolean {
        val enabledListeners = Settings.Secure.getString(
            appContext.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        val expected = ComponentName(appContext, QrisNotificationListenerService::class.java)
        return enabledListeners.split(':').any { entry ->
            val cn = ComponentName.unflattenFromString(entry)
            cn == expected
        }
    }

    fun requestRebindIfGranted() {
        if (!isNotificationAccessGranted()) {
            _isListenerConnected.value = false
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                NotificationListenerService.requestRebind(
                    ComponentName(appContext, QrisNotificationListenerService::class.java)
                )
            }
        } catch (_: Exception) {
            // Ignore OS rebind restriction
        }
    }

    fun resolveAppLabel(pkgName: String): String? {
        return try {
            val pm = appContext.packageManager
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(pkgName, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(pkgName, 0)
            }
            pm.getApplicationLabel(appInfo).toString().takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    fun runAutoCleanup() {
        scope.launch {
            val cutoff = System.currentTimeMillis() - QrisSoundDefaults.RETENTION_MILLIS
            runCatching {
                database.qrisNotificationDao().deleteOlderThan(cutoff)
            }
        }
    }

    fun recordDiagnosaExternal(entry: QrisDiagnosaEntry) {
        appendDiagnosa(entry)
    }

    fun formatDiagnosaReport(): String {
        val entries = _diagnosaEntries.value
        if (entries.isEmpty()) return "Diagnosa Suara QRIS: belum ada catatan sesi ini."
        return buildString {
            appendLine("=== Diagnosa Suara QRIS (${entries.size}) ===")
            for (e in entries) {
                val app = e.appLabel?.takeIf { it.isNotBlank() } ?: e.packageName
                val amt = e.amount?.let { " | ${formatRupiah(it)}" } ?: ""
                appendLine("[${formatDateTimeShort(e.timestampMillis)}] ${e.status} (${e.reasonCode}) • $app$amt")
                if (e.detail.isNotBlank()) {
                    appendLine("  -> ${e.detail}")
                }
            }
        }.trim()
    }

    suspend fun processPostedNotification(
        packageName: String,
        combinedText: String,
        receivedAtMillis: Long = System.currentTimeMillis()
    ) {
        val settings = settingsRepository.getSnapshot()
        if (!settings.qrisSoundEnabled) return
        if (packageName !in settings.qrisSoundPackages) return

        // Update local-only per-app telemetry (timestamp & count only — never content)
        recordLocalAppSeen(packageName, receivedAtMillis)

        val dao = database.qrisNotificationDao()
        val appLabel = resolveAppLabel(packageName)
        val truncatedRaw = QrisNotificationParser.truncateRawText(combinedText)

        // Cleanup old entries opportunistically
        dao.deleteOlderThan(receivedAtMillis - QrisSoundDefaults.RETENTION_MILLIS)

        // Check active hours first if enabled
        if (settings.qrisActiveHoursEnabled) {
            val minuteOfDay = QrisNotificationParser.minuteOfDayForTimestamp(receivedAtMillis)
            if (!QrisNotificationParser.isWithinActiveHours(
                    minuteOfDay = minuteOfDay,
                    startMinute = settings.qrisActiveStartMinute,
                    endMinute = settings.qrisActiveEndMinute
                )
            ) {
                val rangeStr = "${QrisNotificationParser.formatMinuteOfDay(settings.qrisActiveStartMinute)}–${QrisNotificationParser.formatMinuteOfDay(settings.qrisActiveEndMinute)}"
                val reason = "${QrisReasonCode.DILUAR_JAM_AKTIF}: Di luar jam aktif ($rangeStr)"
                dao.insert(
                    QrisNotificationEntity(
                        packageName = packageName,
                        appLabel = appLabel,
                        receivedAt = receivedAtMillis,
                        rawText = truncatedRaw,
                        parsedAmount = null,
                        status = QrisNotificationStatus.DIABAIKAN,
                        reason = reason,
                        matchedOrderId = null,
                        isSimulation = false
                    )
                )
                appendDiagnosa(
                    QrisDiagnosaEntry(
                        timestampMillis = receivedAtMillis,
                        packageName = packageName,
                        appLabel = appLabel,
                        status = QrisNotificationStatus.DIABAIKAN,
                        reasonCode = QrisReasonCode.DILUAR_JAM_AKTIF,
                        detail = "Di luar jam aktif ($rangeStr)",
                        amount = null
                    )
                )
                return
            }
        }

        val rules = QrisParseRules(
            paymentKeywords = settings.qrisPaymentKeywords,
            ignoreKeywords = settings.qrisIgnoreKeywords,
            balanceMarkers = settings.qrisBalanceMarkers,
            prefix = settings.qrisSoundPrefix
        )
        val parsed = QrisNotificationParser.parse(combinedText, rules)

        if (parsed.status != QrisNotificationStatus.DIUMUMKAN || parsed.parsedAmount == null) {
            val code = parsed.reasonCode ?: QrisReasonCode.TANPA_NOMINAL
            val reasonText = parsed.reason ?: code
            dao.insert(
                QrisNotificationEntity(
                    packageName = packageName,
                    appLabel = appLabel,
                    receivedAt = receivedAtMillis,
                    rawText = truncatedRaw,
                    parsedAmount = parsed.parsedAmount,
                    status = QrisNotificationStatus.DIABAIKAN,
                    reason = "$code: $reasonText",
                    matchedOrderId = null,
                    isSimulation = false
                )
            )
            appendDiagnosa(
                QrisDiagnosaEntry(
                    timestampMillis = receivedAtMillis,
                    packageName = packageName,
                    appLabel = appLabel,
                    status = QrisNotificationStatus.DIABAIKAN,
                    reasonCode = code,
                    detail = reasonText,
                    amount = parsed.parsedAmount
                )
            )
            return
        }

        val amount = parsed.parsedAmount
        val dedupSince = receivedAtMillis - QrisSoundDefaults.DEDUP_WINDOW_MILLIS
        val recentCandidates = dao.getRecentAnnouncedCandidates(packageName, amount, dedupSince)
        val isDup = recentCandidates.any { prev ->
            QrisNotificationParser.isDuplicate(
                incomingPackage = packageName,
                incomingAmount = amount,
                incomingRawText = truncatedRaw,
                incomingTimeMillis = receivedAtMillis,
                recentPackage = prev.packageName,
                recentAmount = prev.parsedAmount,
                recentRawText = prev.rawText,
                recentTimeMillis = prev.receivedAt
            )
        }

        if (isDup) {
            dao.insert(
                QrisNotificationEntity(
                    packageName = packageName,
                    appLabel = appLabel,
                    receivedAt = receivedAtMillis,
                    rawText = truncatedRaw,
                    parsedAmount = amount,
                    status = QrisNotificationStatus.DUPLIKAT,
                    reason = "${QrisReasonCode.DUPLIKAT}: Notifikasi sama dalam 120 detik",
                    matchedOrderId = null,
                    isSimulation = false
                )
            )
            appendDiagnosa(
                QrisDiagnosaEntry(
                    timestampMillis = receivedAtMillis,
                    packageName = packageName,
                    appLabel = appLabel,
                    status = QrisNotificationStatus.DUPLIKAT,
                    reasonCode = QrisReasonCode.DUPLIKAT,
                    detail = "Notifikasi sama dalam 120 detik",
                    amount = amount
                )
            )
            return
        }

        val insertedId = dao.insert(
            QrisNotificationEntity(
                packageName = packageName,
                appLabel = appLabel,
                receivedAt = receivedAtMillis,
                rawText = truncatedRaw,
                parsedAmount = amount,
                status = QrisNotificationStatus.DIUMUMKAN,
                reason = null,
                matchedOrderId = null,
                isSimulation = false
            )
        )
        appendDiagnosa(
            QrisDiagnosaEntry(
                timestampMillis = receivedAtMillis,
                packageName = packageName,
                appLabel = appLabel,
                status = QrisNotificationStatus.DIUMUMKAN,
                reasonCode = QrisReasonCode.DIUMUMKAN,
                detail = "Pembayaran terdeteksi & diumumkan",
                amount = amount
            )
        )

        scope.launch {
            announceAmount(
                amount = amount,
                settings = settings,
                parsedSpeechText = parsed.speechText,
                vibrate = true
            )
        }

        if (isAppInForeground) {
            _bannerEvents.tryEmit(
                QrisIncomingBanner(
                    id = insertedId,
                    amount = amount,
                    isSimulation = false,
                    timestampMillis = receivedAtMillis
                )
            )
        }

        // Emit for open QRIS payment sheets (non-simulated ONLY)
        _livePayments.tryEmit(
            LiveQrisPaymentEvent(
                notificationId = insertedId,
                amount = amount,
                receivedAt = receivedAtMillis,
                packageName = packageName
            )
        )
    }

    /**
     * Runs sound, vibration, banner, and log for a simulated payment.
     * NEVER emits to livePayments so it can NEVER match or confirm any order.
     */
    suspend fun simulateNotification(amount: Long) {
        if (amount <= 0L) return
        val settings = settingsRepository.getSnapshot()
        val now = System.currentTimeMillis()
        val fakeText = "SIMULASI: Pembayaran QRIS diterima ${formatRupiah(amount)}"
        val insertedId = database.qrisNotificationDao().insert(
            QrisNotificationEntity(
                packageName = appContext.packageName,
                appLabel = "SIMULASI",
                receivedAt = now,
                rawText = QrisNotificationParser.truncateRawText(fakeText),
                parsedAmount = amount,
                status = QrisNotificationStatus.DIUMUMKAN,
                reason = "SIMULASI",
                matchedOrderId = null,
                isSimulation = true
            )
        )
        appendDiagnosa(
            QrisDiagnosaEntry(
                timestampMillis = now,
                packageName = appContext.packageName,
                appLabel = "SIMULASI",
                status = QrisNotificationStatus.DIUMUMKAN,
                reasonCode = QrisReasonCode.DIUMUMKAN,
                detail = "Simulasi nominal (tidak mencocokkan pesanan)",
                amount = amount
            )
        )
        scope.launch {
            announceAmount(
                amount = amount,
                settings = settings,
                parsedSpeechText = null,
                vibrate = true
            )
        }
        _bannerEvents.tryEmit(
            QrisIncomingBanner(
                id = insertedId,
                amount = amount,
                isSimulation = true,
                timestampMillis = now
            )
        )
    }

    /** Tests current voice configuration (or a specific pack) on an amount without logging or matching orders. */
    fun testAmountAnnouncement(
        amount: Long = 15_000L,
        overrideSource: String? = null,
        overridePackId: String? = null
    ) {
        if (amount <= 0L) return
        scope.launch {
            val base = settingsRepository.getSnapshot()
            val effective = base.copy(
                qrisVoiceSource = overrideSource ?: base.qrisVoiceSource,
                qrisActiveVoicePackId = overridePackId ?: base.qrisActiveVoicePackId
            )
            announceAmount(
                amount = amount,
                settings = effective,
                parsedSpeechText = null,
                vibrate = false
            )
        }
    }

    private suspend fun announceAmount(
        amount: Long,
        settings: AppSettings,
        parsedSpeechText: String?,
        vibrate: Boolean
    ) {
        if (vibrate) {
            ttsManager.vibrateShort()
        }

        if (settings.qrisVoiceSource == QrisVoiceSource.PACK) {
            val packId = settings.qrisActiveVoicePackId
            if (!packId.isNullOrBlank()) {
                val resolved = voicePackManager.resolvePlaybackForAmount(
                    packId = packId,
                    amount = amount,
                    includePrefix = settings.qrisPrefixEnabled,
                    requireRightsConfirmed = true
                )
                if (resolved != null) {
                    val result = pcmAudioEngine.playClipFilesBlocking(
                        clipFiles = resolved.clipFiles,
                        repeatCount = settings.qrisSoundRepeatCount,
                        includeChime = settings.qrisChimeEnabled,
                        gapMs = settings.qrisGapMs,
                        gain = settings.qrisVoiceGain,
                        minVolumeEnabled = settings.qrisMinVolumeEnabled,
                        effectPreset = resolved.effectPreset,
                        effectPitchSemitones = resolved.effectPitchSemitones,
                        chimeVariant = settings.qrisChimeVariant,
                        chimeVolume = settings.qrisChimeVolume
                    )
                    if (result.isSuccess) return
                    val errMsg = "Paket suara gagal diputar (${result.exceptionOrNull()?.message ?: "kesalahan audio"}); beralih ke TTS sistem."
                    appendDiagnosa(
                        QrisDiagnosaEntry(
                            timestampMillis = System.currentTimeMillis(),
                            packageName = appContext.packageName,
                            appLabel = "Suara QRIS",
                            status = "SUARA_GAGAL",
                            reasonCode = QrisReasonCode.SUARA_GAGAL,
                            detail = errMsg,
                            amount = amount
                        )
                    )
                    _voiceWarnings.tryEmit(errMsg)
                } else {
                    val errMsg = "Paket suara aktif tidak ditemukan, belum lengkap (21 klip), atau hak suara belum dikonfirmasi; beralih ke TTS sistem."
                    appendDiagnosa(
                        QrisDiagnosaEntry(
                            timestampMillis = System.currentTimeMillis(),
                            packageName = appContext.packageName,
                            appLabel = "Suara QRIS",
                            status = "SUARA_GAGAL",
                            reasonCode = QrisReasonCode.SUARA_GAGAL,
                            detail = errMsg,
                            amount = amount
                        )
                    )
                    _voiceWarnings.tryEmit(errMsg)
                }
            } else {
                val errMsg = "Belum ada paket suara yang dipilih; beralih ke TTS sistem."
                appendDiagnosa(
                    QrisDiagnosaEntry(
                        timestampMillis = System.currentTimeMillis(),
                        packageName = appContext.packageName,
                        appLabel = "Suara QRIS",
                        status = "SUARA_GAGAL",
                        reasonCode = QrisReasonCode.SUARA_GAGAL,
                        detail = errMsg,
                        amount = amount
                    )
                )
                _voiceWarnings.tryEmit(errMsg)
            }
        }

        // System TTS path (primary or automatic fallback from pack)
        if (settings.qrisChimeEnabled && settings.qrisChimeVariant != QrisChimeSynthesizer.VARIANT_NONE) {
            pcmAudioEngine.playChimeBlocking(
                minVolumeEnabled = settings.qrisMinVolumeEnabled,
                chimeVariant = settings.qrisChimeVariant,
                chimeVolume = settings.qrisChimeVolume
            )
            val gap = settings.qrisGapMs.coerceIn(0, 200).toLong()
            if (gap > 0L) kotlinx.coroutines.delay(gap)
        }
        val speechText = if (settings.qrisPrefixEnabled) {
            parsedSpeechText ?: QrisNotificationParser.buildSpeechText(settings.qrisSoundPrefix, amount)
        } else {
            "${Terbilang.toWords(amount)} rupiah"
        }
        ttsManager.enqueueSystemAnnouncement(
            text = speechText,
            repeatCount = settings.qrisSoundRepeatCount,
            voiceName = settings.qrisSystemVoiceName,
            pitch = settings.qrisVoicePitch,
            speed = settings.qrisVoiceSpeed,
            minVolumeEnabled = settings.qrisMinVolumeEnabled,
            vibrate = false
        )
    }

    fun tryClaimNotificationForSheet(notificationId: Long): Boolean {
        synchronized(claimedNotificationIds) {
            if (claimedNotificationIds.contains(notificationId)) return false
            claimedNotificationIds.add(notificationId)
            return true
        }
    }

    fun releaseClaimedNotification(notificationId: Long) {
        synchronized(claimedNotificationIds) {
            claimedNotificationIds.remove(notificationId)
        }
    }

    fun markNotificationMatchedOrder(notificationId: Long, orderId: Long) {
        scope.launch {
            runCatching {
                database.qrisNotificationDao().markMatchedOrder(notificationId, orderId)
            }
        }
    }

    private fun recordLocalAppSeen(packageName: String, timestampMillis: Long) {
        synchronized(statsPrefs) {
            val prev = _appStats.value[packageName]
            val nextCount = (prev?.count ?: 0) + 1
            val nextLast = maxOf(prev?.lastSeenAtMillis ?: 0L, timestampMillis)
            val entry = AppNotificationStats(lastSeenAtMillis = nextLast, count = nextCount)
            statsPrefs.edit().putString(packageName, "$nextLast|$nextCount").apply()
            _appStats.value = _appStats.value + (packageName to entry)
        }
    }

    private fun loadAppStatsFromPrefs() {
        val loaded = linkedMapOf<String, AppNotificationStats>()
        statsPrefs.all.forEach { (pkg, raw) ->
            val str = raw as? String ?: return@forEach
            val parts = str.split('|')
            if (parts.size == 2) {
                val ts = parts[0].toLongOrNull() ?: return@forEach
                val cnt = parts[1].toIntOrNull() ?: return@forEach
                loaded[pkg] = AppNotificationStats(lastSeenAtMillis = ts, count = cnt)
            }
        }
        _appStats.value = loaded
    }

    private fun appendDiagnosa(entry: QrisDiagnosaEntry) {
        synchronized(_diagnosaEntries) {
            val next = (listOf(entry) + _diagnosaEntries.value).take(MAX_DIAGNOSA_ENTRIES)
            _diagnosaEntries.value = next
        }
    }

    companion object {
        const val MAX_DIAGNOSA_ENTRIES = 30
        private const val PREFS_APP_STATS = "qris_app_telemetry_local"
    }
}
