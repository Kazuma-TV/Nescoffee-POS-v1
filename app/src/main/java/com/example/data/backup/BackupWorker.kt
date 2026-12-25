package com.example.data.backup

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.WorkerParameters
import com.example.NescaffeeApp
import java.util.concurrent.TimeUnit

class BackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? NescaffeeApp ?: return Result.failure()

        // Must check currentUser before uploading and report "Perlu login" instead of failing silently
        if (app.firebaseAuthHelper.currentUser == null) {
            app.settingsRepository.setLastBackupStatus(FirestoreErrorHandler.MSG_NEED_LOGIN)
            return Result.success()
        }
        if (!app.firebaseAuthHelper.isNetworkAvailable()) {
            app.settingsRepository.setLastBackupStatus(FirestoreErrorHandler.MSG_UNAVAILABLE)
            return if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.failure()
        }

        return when (
            val outcome = app.firestoreBackupRepository.uploadDirtyDaysAndConfig(
                forceOverwrite = false,
                confirmAccountMismatch = false
            )
        ) {
            is BackupUploadOutcome.Success -> Result.success()
            is BackupUploadOutcome.NeedsLogin -> {
                app.settingsRepository.setLastBackupStatus(FirestoreErrorHandler.MSG_NEED_LOGIN)
                Result.success()
            }
            is BackupUploadOutcome.AccountMismatchConfirmationNeeded -> {
                app.settingsRepository.setLastBackupStatus(FirestoreErrorHandler.MSG_ACCOUNT_MISMATCH)
                Result.success()
            }
            is BackupUploadOutcome.OverwriteConfirmationNeeded -> {
                app.settingsRepository.setLastBackupStatus("Konfirmasi backup dibutuhkan")
                Result.success()
            }
            is BackupUploadOutcome.Error -> {
                if (outcome.retryable && runAttemptCount < MAX_RETRY_ATTEMPTS) {
                    Result.retry()
                } else {
                    Result.failure()
                }
            }
        }
    }

    companion object {
        private const val MAX_RETRY_ATTEMPTS = 5
    }
}

object BackupScheduler {
    private const val DAILY_WORK_NAME = "nescaffee_daily_firestore_backup"
    private const val IMMEDIATE_WORK_NAME = "nescaffee_close_firestore_backup"

    fun ensureDailyPeriodicBackup(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<BackupWorker>(24, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS
            )
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            DAILY_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun enqueueImmediateBackup(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<BackupWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS
            )
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }
}
