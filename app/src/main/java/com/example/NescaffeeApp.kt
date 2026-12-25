package com.example

import android.app.Application
import android.os.StrictMode
import com.example.data.backup.BackupScheduler
import com.example.data.backup.BackupSerializer
import com.example.data.backup.FirebaseAuthHelper
import com.example.data.backup.FirestoreBackupRepository
import com.example.data.local.AppDatabase
import com.example.data.local.SettingsRepository
import com.example.data.qris.QrisNotificationPipeline
import com.example.data.qris.QrisTtsManager
import com.example.data.repository.PosRepository

import com.example.data.reminder.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NescaffeeApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(this) }
    val posRepository: PosRepository by lazy { PosRepository(database, settingsRepository) }
    val backupSerializer: BackupSerializer by lazy { BackupSerializer(this) }
    val firebaseAuthHelper: FirebaseAuthHelper by lazy { FirebaseAuthHelper(this) }
    val backupDiagnosticsStore: com.example.data.backup.BackupDiagnosticsStore by lazy {
        com.example.data.backup.BackupDiagnosticsStore(this)
    }
    val firestoreBackupRepository: FirestoreBackupRepository by lazy {
        FirestoreBackupRepository(
            context = this,
            posRepository = posRepository,
            settingsRepository = settingsRepository,
            backupSerializer = backupSerializer,
            firebaseAuthHelper = firebaseAuthHelper,
            diagnosticsStore = backupDiagnosticsStore
        )
    }
    val qrisTtsManager: QrisTtsManager by lazy { QrisTtsManager(this) }
    val pcmAudioEngine: com.example.data.qris.PcmAudioEngine by lazy {
        com.example.data.qris.PcmAudioEngine(this)
    }
    val voicePackManager: com.example.data.qris.VoicePackManager by lazy {
        com.example.data.qris.VoicePackManager(this, database)
    }
    val voicePackRecorder: com.example.data.qris.VoicePackRecorder by lazy {
        com.example.data.qris.VoicePackRecorder()
    }
    val qrisNotificationPipeline: QrisNotificationPipeline by lazy {
        QrisNotificationPipeline(
            appContext = this,
            database = database,
            settingsRepository = settingsRepository,
            ttsManager = qrisTtsManager,
            pcmAudioEngine = pcmAudioEngine,
            voicePackManager = voicePackManager,
            voicePackRecorder = voicePackRecorder
        )
    }

    val snapshotManager: com.example.data.snapshot.SnapshotManager by lazy {
        com.example.data.snapshot.SnapshotManager(
            appContext = this,
            settingsRepository = settingsRepository
        )
    }

    override fun onCreate() {
        super.onCreate()
        com.example.util.LocalCrashLogger.install(this)
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()
                    .detectCustomSlowCalls()
                    .penaltyLog()
                    .build()
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedSqlLiteObjects()
                    .detectLeakedClosableObjects()
                    .penaltyLog()
                    .build()
            )
        }
        // CRITICAL: Must run BEFORE Room opens the database!
        snapshotManager.runPreMigrationSnapshotIfNeeded(AppDatabase.CURRENT_SCHEMA_VERSION)
        appScope.launch {
            runCatching { BackupScheduler.ensureDailyPeriodicBackup(this@NescaffeeApp) }
            runCatching { ReminderScheduler.ensureNotificationChannel(this@NescaffeeApp) }
            runCatching { voicePackManager.runStartupIntegrityCheck() }
            val settings = settingsRepository.getSnapshot()
            ReminderScheduler.rescheduleAll(this@NescaffeeApp, settings)
            com.example.data.qris.QrisKeepAliveService.syncState(
                this@NescaffeeApp,
                qrisSoundEnabled = settings.qrisSoundEnabled,
                reliableModeEnabled = settings.qrisReliableModeEnabled
            )
            runCatching { qrisNotificationPipeline.requestRebindIfGranted() }
        }
        qrisNotificationPipeline.runAutoCleanup()
    }
}
