package com.example.ui.pengaturan

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.backup.BackupDiagnosticEntry
import com.example.data.backup.BackupDiagnosticsStore
import com.example.data.backup.BackupUploadCoordinator
import com.example.data.backup.BackupUploadOutcome
import com.example.data.backup.CloudSyncCheckOutcome
import com.example.data.backup.FirebaseAuthHelper
import com.example.data.backup.FirebaseSignInOutcome
import com.example.data.backup.FirestoreBackupRepository
import com.example.data.backup.FirestoreErrorHandler
import com.example.data.local.AppSettings
import com.example.data.local.SettingsRepository
import com.example.data.repository.PosRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface BackupDialogState {
    data object ConfirmRestoreFromCloud : BackupDialogState
    data object OfferRestoreOnFirstSignIn : BackupDialogState
    data object ResolveBothHaveDataOnSignIn : BackupDialogState
    data class ConfirmOverwriteRemoteDays(val days: List<String>) : BackupDialogState
    data class ConfirmAccountMismatchForUpload(val lastBackupUid: String, val forceOverwrite: Boolean) : BackupDialogState
    data class ConfirmAccountMismatchForRestore(val lastBackupUid: String) : BackupDialogState
}

data class BackupUiState(
    val settings: AppSettings = AppSettings(),
    val dirtyDayCount: Int = 0,
    val latestAckedAtMillis: Long? = null,
    val isSignedIn: Boolean = false,
    val currentUid: String? = null,
    val hasAccountMismatch: Boolean = false,
    val isBusy: Boolean = false,
    val isPinging: Boolean = false,
    val pingResult: String? = null,
    val diagnosticEntries: List<BackupDiagnosticEntry> = emptyList(),
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val dialogState: BackupDialogState? = null
)

sealed interface BackupEvent {
    data class SnackbarMessage(val text: String) : BackupEvent
}

class BackupViewModel(
    private val posRepository: PosRepository,
    private val settingsRepository: SettingsRepository,
    private val firebaseAuthHelper: FirebaseAuthHelper,
    private val firestoreBackupRepository: FirestoreBackupRepository,
    private val diagnosticsStore: BackupDiagnosticsStore
) : ViewModel() {

    private val isBusy = MutableStateFlow(false)
    private val isPinging = MutableStateFlow(false)
    private val pingResult = MutableStateFlow<String?>(null)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val errorMessage = MutableStateFlow<String?>(null)
    private val dialogState = MutableStateFlow<BackupDialogState?>(null)

    private val _events = MutableStateFlow<BackupEvent?>(null)
    val events: StateFlow<BackupEvent?> = _events

    init {
        viewModelScope.launch {
            val user = firebaseAuthHelper.currentUser
            val currentSettings = settingsRepository.getSnapshot()
            if (user != null) {
                if (currentSettings.googleAccountEmail != user.email) {
                    settingsRepository.setGoogleAccount(user.email, user.displayName)
                }
            } else {
                if (!currentSettings.googleAccountEmail.isNullOrBlank()) {
                    settingsRepository.setGoogleAccount(null, null)
                }
                if (currentSettings.lastBackupStatus.isNullOrBlank()) {
                    settingsRepository.setLastBackupStatus(FirestoreErrorHandler.MSG_NEED_LOGIN)
                }
            }
        }
    }

    private data class DiagState(
        val isPinging: Boolean,
        val pingResult: String?,
        val entries: List<BackupDiagnosticEntry>
    )

    private val diagFlow = combine(
        isPinging,
        pingResult,
        diagnosticsStore.entriesFlow
    ) { pinging, pingMsg, entries ->
        DiagState(pinging, pingMsg, entries)
    }

    val uiState: StateFlow<BackupUiState> = combine(
        settingsRepository.settingsFlow,
        posRepository.observeDirtyDayCount(),
        posRepository.observeLatestAckedAt(),
        isBusy,
        statusMessage,
        errorMessage,
        dialogState,
        diagFlow
    ) { values ->
        val settings = values[0] as AppSettings
        val dirtyCount = values[1] as Int
        val latestAcked = values[2] as Long?
        val diag = values[7] as DiagState
        val liveUser = firebaseAuthHelper.currentUser
        val liveUid = liveUser?.uid
        val signedIn = liveUser != null && !settings.googleAccountEmail.isNullOrBlank()
        BackupUiState(
            settings = settings,
            dirtyDayCount = dirtyCount,
            latestAckedAtMillis = listOfNotNull(settings.lastBackupAtMillis, latestAcked).maxOrNull(),
            isSignedIn = signedIn,
            currentUid = liveUid,
            hasAccountMismatch = BackupUploadCoordinator.isAccountMismatch(liveUid, settings.lastBackupUid),
            isBusy = values[3] as Boolean,
            isPinging = diag.isPinging,
            pingResult = diag.pingResult,
            diagnosticEntries = diag.entries,
            statusMessage = values[4] as String?,
            errorMessage = values[5] as String?,
            dialogState = values[6] as BackupDialogState?
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = BackupUiState()
    )

    fun signInWithGoogle(activityContext: Context) {
        if (isBusy.value) return
        if (!firebaseAuthHelper.isNetworkAvailable()) {
            errorMessage.value = FirestoreErrorHandler.MSG_UNAVAILABLE
            return
        }
        viewModelScope.launch {
            isBusy.value = true
            errorMessage.value = null
            statusMessage.value = "Masuk dengan akun Google..."
            try {
                when (val outcome = firebaseAuthHelper.signInWithGoogle(activityContext)) {
                    is FirebaseSignInOutcome.Success -> {
                        val user = outcome.user
                        settingsRepository.setGoogleAccount(
                            email = user.email ?: user.displayName ?: "Akun Google",
                            name = user.displayName
                        )
                        statusMessage.value = "Memeriksa backup cloud..."
                        when (val syncCheck = firestoreBackupRepository.inspectCloudStateOnSignIn()) {
                            CloudSyncCheckOutcome.OfferRestoreEmptyLocal -> {
                                statusMessage.value = null
                                dialogState.value = BackupDialogState.OfferRestoreOnFirstSignIn
                            }
                            CloudSyncCheckOutcome.OfferConflictBothHaveData -> {
                                statusMessage.value = null
                                dialogState.value = BackupDialogState.ResolveBothHaveDataOnSignIn
                            }
                            CloudSyncCheckOutcome.ReadyNormal -> {
                                statusMessage.value = "Akun terhubung. Siap untuk backup."
                            }
                            is CloudSyncCheckOutcome.Error -> {
                                statusMessage.value = null
                                errorMessage.value = syncCheck.message
                            }
                        }
                    }
                    FirebaseSignInOutcome.Cancelled -> {
                        statusMessage.value = null
                    }
                    is FirebaseSignInOutcome.Error -> {
                        statusMessage.value = null
                        errorMessage.value = outcome.message
                    }
                }
            } finally {
                isBusy.value = false
            }
        }
    }

    fun signOut() {
        if (isBusy.value) return
        viewModelScope.launch {
            isBusy.value = true
            try {
                firebaseAuthHelper.signOut()
                settingsRepository.setGoogleAccount(null, null)
                settingsRepository.setLastBackupStatus(FirestoreErrorHandler.MSG_NEED_LOGIN)
                statusMessage.value = "Keluar dari akun Google"
                errorMessage.value = null
            } finally {
                isBusy.value = false
            }
        }
    }

    fun backupNow(forceOverwrite: Boolean = false, confirmAccountMismatch: Boolean = false) {
        if (isBusy.value) return
        val liveUser = firebaseAuthHelper.currentUser
        if (liveUser == null) {
            viewModelScope.launch {
                settingsRepository.setLastBackupStatus(FirestoreErrorHandler.MSG_NEED_LOGIN)
            }
            errorMessage.value = FirestoreErrorHandler.MSG_PERMISSION_SIGNED_OUT
            return
        }
        val lastUid = uiState.value.settings.lastBackupUid
        if (BackupUploadCoordinator.isAccountMismatch(liveUser.uid, lastUid) && !confirmAccountMismatch) {
            dialogState.value = BackupDialogState.ConfirmAccountMismatchForUpload(
                lastBackupUid = lastUid!!,
                forceOverwrite = forceOverwrite
            )
            return
        }
        if (!firebaseAuthHelper.isNetworkAvailable()) {
            errorMessage.value = FirestoreErrorHandler.MSG_UNAVAILABLE
            return
        }
        viewModelScope.launch {
            isBusy.value = true
            errorMessage.value = null
            dialogState.value = null
            statusMessage.value = "Menyiapkan backup..."
            try {
                when (
                    val res = firestoreBackupRepository.uploadDirtyDaysAndConfig(
                        forceOverwrite = forceOverwrite,
                        confirmAccountMismatch = confirmAccountMismatch,
                        onProgress = { progress -> statusMessage.value = progress }
                    )
                ) {
                    is BackupUploadOutcome.Success -> {
                        statusMessage.value = null
                        val suffix = if (res.qrisSkippedTooLarge) " (QRIS >500 KB dilewati)" else ""
                        val msg = if (res.uploadedDays > 0) {
                            "Backup ${res.uploadedDays} hari selesai$suffix"
                        } else {
                            "Pengaturan & menu berhasil dibackup$suffix"
                        }
                        _events.value = BackupEvent.SnackbarMessage(msg)
                    }
                    is BackupUploadOutcome.NeedsLogin -> {
                        statusMessage.value = null
                        errorMessage.value = FirestoreErrorHandler.MSG_PERMISSION_SIGNED_OUT
                    }
                    is BackupUploadOutcome.AccountMismatchConfirmationNeeded -> {
                        statusMessage.value = null
                        dialogState.value = BackupDialogState.ConfirmAccountMismatchForUpload(
                            lastBackupUid = res.lastBackupUid,
                            forceOverwrite = forceOverwrite
                        )
                    }
                    is BackupUploadOutcome.OverwriteConfirmationNeeded -> {
                        statusMessage.value = null
                        dialogState.value = BackupDialogState.ConfirmOverwriteRemoteDays(res.conflictingDays)
                    }
                    is BackupUploadOutcome.Error -> {
                        statusMessage.value = null
                        errorMessage.value = res.message
                    }
                }
            } finally {
                isBusy.value = false
            }
        }
    }

    fun requestRestoreFromCloud() {
        val liveUser = firebaseAuthHelper.currentUser
        if (liveUser == null) {
            errorMessage.value = FirestoreErrorHandler.MSG_PERMISSION_SIGNED_OUT
            return
        }
        val lastUid = uiState.value.settings.lastBackupUid
        if (BackupUploadCoordinator.isAccountMismatch(liveUser.uid, lastUid)) {
            dialogState.value = BackupDialogState.ConfirmAccountMismatchForRestore(lastUid!!)
        } else {
            dialogState.value = BackupDialogState.ConfirmRestoreFromCloud
        }
    }

    fun dismissDialog() {
        dialogState.value = null
    }

    fun confirmRestoreFromCloud(confirmAccountMismatch: Boolean = false) {
        if (isBusy.value) return
        val liveUser = firebaseAuthHelper.currentUser
        if (liveUser == null) {
            errorMessage.value = FirestoreErrorHandler.MSG_PERMISSION_SIGNED_OUT
            return
        }
        val lastUid = uiState.value.settings.lastBackupUid
        if (BackupUploadCoordinator.isAccountMismatch(liveUser.uid, lastUid) && !confirmAccountMismatch) {
            dialogState.value = BackupDialogState.ConfirmAccountMismatchForRestore(lastUid!!)
            return
        }
        if (!firebaseAuthHelper.isNetworkAvailable()) {
            errorMessage.value = FirestoreErrorHandler.MSG_UNAVAILABLE
            return
        }
        viewModelScope.launch {
            isBusy.value = true
            dialogState.value = null
            errorMessage.value = null
            statusMessage.value = "Memulihkan data dari cloud..."
            try {
                val res = firestoreBackupRepository.restoreFromCloud(
                    confirmAccountMismatch = confirmAccountMismatch
                ) { progress ->
                    statusMessage.value = progress
                }
                res.fold(
                    onSuccess = { dayCount ->
                        statusMessage.value = null
                        _events.value = BackupEvent.SnackbarMessage("Berhasil memulihkan $dayCount hari dari cloud")
                    },
                    onFailure = { err ->
                        statusMessage.value = null
                        val signedIn = firebaseAuthHelper.currentUser != null
                        errorMessage.value = FirestoreErrorHandler.mapToIndonesianMessage(err, isSignedIn = signedIn)
                    }
                )
            } finally {
                isBusy.value = false
            }
        }
    }

    fun runDiagnosticPing() {
        if (isPinging.value) return
        viewModelScope.launch {
            isPinging.value = true
            pingResult.value = "Menulis & membaca ulang users/{uid}/diagnostics/ping..."
            try {
                val res = firestoreBackupRepository.runDiagnosticPing()
                pingResult.value = res.fold(
                    onSuccess = { msg -> "SUKSES: $msg" },
                    onFailure = { err ->
                        val signedIn = firebaseAuthHelper.currentUser != null
                        "GAGAL: ${FirestoreErrorHandler.mapToIndonesianMessage(err, isSignedIn = signedIn)}"
                    }
                )
            } finally {
                isPinging.value = false
            }
        }
    }

    fun buildDiagnosticsClipboardText(): String {
        val state = uiState.value
        val liveUser = firebaseAuthHelper.currentUser
        return BackupDiagnosticsStore.formatForClipboard(
            isSignedIn = liveUser != null,
            email = liveUser?.email ?: state.settings.googleAccountEmail,
            uid = liveUser?.uid,
            lastBackupUid = state.settings.lastBackupUid,
            pingResult = state.pingResult,
            entries = state.diagnosticEntries
        )
    }

    fun consumeEvent() {
        _events.value = null
    }

    class Factory(
        private val posRepository: PosRepository,
        private val settingsRepository: SettingsRepository,
        private val firebaseAuthHelper: FirebaseAuthHelper,
        private val firestoreBackupRepository: FirestoreBackupRepository,
        private val diagnosticsStore: BackupDiagnosticsStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BackupViewModel(
                posRepository = posRepository,
                settingsRepository = settingsRepository,
                firebaseAuthHelper = firebaseAuthHelper,
                firestoreBackupRepository = firestoreBackupRepository,
                diagnosticsStore = diagnosticsStore
            ) as T
        }
    }
}
