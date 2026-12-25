package com.veylco.chatmate.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.veylco.chatmate.data.ChatRepository
import com.veylco.chatmate.data.InstagramImporter
import com.veylco.chatmate.data.MyProfile
import com.veylco.chatmate.data.PartnerPresence
import com.veylco.chatmate.data.SyncDiagnostics
import com.veylco.chatmate.data.model.ChatMessage
import com.veylco.chatmate.data.model.MessageType
import com.veylco.chatmate.data.model.ReplyReference
import com.veylco.chatmate.media.MediaProcessor
import com.veylco.chatmate.media.VoiceRecorder
import com.veylco.chatmate.security.AppLockManager
import com.veylco.chatmate.security.SecuritySettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import java.io.File

data class LoginUiState(
    val isLoading: Boolean = false,
    val error: String? = null
)

data class ChatUiState(
    val draft: String = "",
    val isRecording: Boolean = false,
    val recordingSeconds: Int = 0,
    val isUploadingLocal: Boolean = false,
    val bannerError: String? = null,
    val safetyCodeDialogVisible: Boolean = false,
    val safetyCode: String? = null,
    val viewerMessage: ChatMessage? = null,
    val viewerFile: File? = null,
    val hasPendingImport: Boolean = false,
    val isImporting: Boolean = false,
    val importDone: Int = 0,
    val importTotal: Int = 0,
    val importStatus: String? = null,
    val replyingTo: ReplyReference? = null
)

data class SettingsUiState(
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val isError: Boolean = false
)

data class RestorePromptUiState(
    val visible: Boolean = false,
    val isBusy: Boolean = false,
    val progress: String? = null,
    val error: String? = null
)

class MainViewModel(
    private val appContext: Context,
    val repository: ChatRepository,
    val lockManager: AppLockManager
) : ViewModel() {

    private val app = appContext as com.veylco.chatmate.ChatMateApp
    private val voiceRecorder = VoiceRecorder(appContext)
    private val securityPreferences = app.securityPreferences
    private val backupManager = app.backupManager
    private val instagramImporter = InstagramImporter(
        context = appContext,
        messageDao = app.database.messageDao(),
        cryptoManager = app.cryptoManager,
        mediaStore = repository.mediaStore
    )
    private var recordingTimerJob: Job? = null
    private var typingStopJob: Job? = null
    private var isTypingActive: Boolean = false
    private var lastTypingSentAtMs: Long = 0L

    val currentUid: StateFlow<String?> = repository.currentUid
    val isLocked: StateFlow<Boolean> = lockManager.isLocked
    val lockEpoch: StateFlow<Long> = lockManager.lockEpoch
    val isOnline: StateFlow<Boolean> = repository.isOnline
    val partnerPresence: StateFlow<PartnerPresence> = repository.partnerPresence
    val myProfile: StateFlow<MyProfile> = repository.myProfile
    val securitySettings: StateFlow<SecuritySettings> = securityPreferences.settings
    val historySyncEnabled: StateFlow<Boolean> = repository.historySyncEnabled

    private val _restorePromptState = MutableStateFlow(RestorePromptUiState())
    val restorePromptState: StateFlow<RestorePromptUiState> = _restorePromptState.asStateFlow()
    private var restorePromptDismissedSession = false

    fun checkAutoRestorePrompt() {
        if (repository.historySyncEnabled.value || restorePromptDismissedSession) return
        if (_restorePromptState.value.visible) return
        viewModelScope.launch(Dispatchers.IO) {
            if (repository.isRelayModeActive() || repository.isCloudflareD1Ready()) {
                // WhatsApp relay mode needs NO passphrase popup to send/receive!
                return@launch
            }
            val shouldPrompt = repository.hasCloudHistoryCanary()
            if (shouldPrompt && !repository.historySyncEnabled.value && !restorePromptDismissedSession) {
                _restorePromptState.value = RestorePromptUiState(visible = true)
            }
        }
    }

    fun dismissAutoRestorePrompt() {
        restorePromptDismissedSession = true
        _restorePromptState.value = RestorePromptUiState(visible = false)
    }

    fun confirmAutoRestorePrompt(passphrase: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _restorePromptState.value = RestorePromptUiState(
                visible = true,
                isBusy = true,
                progress = "Verifying passphrase…"
            )
            val enableRes = repository.enableHistorySync(passphrase)
            if (enableRes.isFailure) {
                _restorePromptState.value = RestorePromptUiState(
                    visible = true,
                    isBusy = false,
                    error = enableRes.exceptionOrNull()?.message ?: "Wrong Sync Passphrase."
                )
                return@launch
            }
            val restored = repository.restoreHistoryFromR2(allowMissing = true) { label ->
                _restorePromptState.value = RestorePromptUiState(
                    visible = true,
                    isBusy = true,
                    progress = label
                )
            }.getOrDefault(0)
            _restorePromptState.value = RestorePromptUiState(visible = false)
            _settingsState.value = SettingsUiState(
                statusMessage = if (restored > 0) {
                    "Restored $restored message(s) — auto-sync active!"
                } else {
                    "Cloud History Sync enabled — auto-sync active!"
                }
            )
        }
    }

    private val _isSettingsOpen = MutableStateFlow(false)

    private val _isGalleryOpen = MutableStateFlow(false)
    val isGalleryOpen: StateFlow<Boolean> = _isGalleryOpen.asStateFlow()

    private val _galleryMedia = MutableStateFlow<List<ChatMessage>>(emptyList())
    val galleryMedia: StateFlow<List<ChatMessage>> = _galleryMedia.asStateFlow()

    private val _galleryLinkMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val galleryLinkMessages: StateFlow<List<ChatMessage>> = _galleryLinkMessages.asStateFlow()

    private val _isGalleryLoading = MutableStateFlow(false)
    val isGalleryLoading: StateFlow<Boolean> = _isGalleryLoading.asStateFlow()

    fun openMediaGallery() {
        _isGalleryOpen.value = true
        _isGalleryLoading.value = true
        viewModelScope.launch(Dispatchers.IO) {
            _galleryMedia.value = repository.loadGalleryMediaMessages()
            _galleryLinkMessages.value = repository.loadGalleryLinkMessages()
            _isGalleryLoading.value = false
        }
    }

    fun closeMediaGallery() {
        _isGalleryOpen.value = false
    }

    private val _isLinkedDevicesOpen = MutableStateFlow(false)
    val isLinkedDevicesOpen: StateFlow<Boolean> = _isLinkedDevicesOpen.asStateFlow()

    private val _linkedStatusMessage = MutableStateFlow<String?>(null)
    val linkedStatusMessage: StateFlow<String?> = _linkedStatusMessage.asStateFlow()

    private val _linkedStatusIsError = MutableStateFlow(false)
    val linkedStatusIsError: StateFlow<Boolean> = _linkedStatusIsError.asStateFlow()

    private val _isLinkingBrowser = MutableStateFlow(false)
    val isLinkingBrowser: StateFlow<Boolean> = _isLinkingBrowser.asStateFlow()

    fun openLinkedDevices() {
        _linkedStatusMessage.value = null
        _linkedStatusIsError.value = false
        _isLinkedDevicesOpen.value = true
    }

    fun closeLinkedDevices() {
        _isLinkedDevicesOpen.value = false
    }
    val isSettingsOpen: StateFlow<Boolean> = _isSettingsOpen.asStateFlow()

    private val _settingsState = MutableStateFlow(SettingsUiState())
    val settingsState: StateFlow<SettingsUiState> = _settingsState.asStateFlow()

    private val _loginState = MutableStateFlow(LoginUiState())
    val loginState: StateFlow<LoginUiState> = _loginState.asStateFlow()

    private val _chatState = MutableStateFlow(ChatUiState())
    val chatState: StateFlow<ChatUiState> = _chatState.asStateFlow()

    private val _syncDiagnostics = MutableStateFlow<SyncDiagnostics?>(null)
    val syncDiagnostics: StateFlow<SyncDiagnostics?> = _syncDiagnostics.asStateFlow()

    private val _checkingDiagnostics = MutableStateFlow(false)
    val checkingDiagnostics: StateFlow<Boolean> = _checkingDiagnostics.asStateFlow()

    fun runSyncDiagnostics() {
        if (_checkingDiagnostics.value) return
        viewModelScope.launch {
            _checkingDiagnostics.value = true
            try {
                _syncDiagnostics.value = repository.runSyncDiagnostics()
            } finally {
                _checkingDiagnostics.value = false
            }
        }
    }

    fun enableHistorySync(passphrase: String) {
        viewModelScope.launch {
            _settingsState.value = SettingsUiState(isBusy = true, statusMessage = "Verifying Sync Passphrase…")
            val result = repository.enableHistorySync(passphrase)
            _settingsState.value = if (result.isSuccess) {
                val count = result.getOrDefault(0)
                SettingsUiState(statusMessage = "Cloud History Sync enabled! Syncing $count encrypted message(s).")
            } else {
                SettingsUiState(
                    statusMessage = result.exceptionOrNull()?.message ?: "Failed to enable Cloud Sync.",
                    isError = true
                )
            }
            runSyncDiagnostics()
        }
    }

    fun disableHistorySync() {
        repository.disableHistorySync()
        _settingsState.value = SettingsUiState(statusMessage = "Cloud History Sync disabled (local chats kept).")
        runSyncDiagnostics()
    }

    fun uploadLocalHistoryToCloud() {
        viewModelScope.launch(Dispatchers.IO) {
            _settingsState.value = SettingsUiState(isBusy = true, statusMessage = "Preparing upload…")
            val result = repository.uploadLocalHistoryToCloud { done, total ->
                _settingsState.value = SettingsUiState(isBusy = true, statusMessage = "Syncing $done / $total…")
            }
            _settingsState.value = if (result.isSuccess) {
                SettingsUiState(statusMessage = "Uploaded ${result.getOrDefault(0)} encrypted message(s) to Firestore!")
            } else {
                SettingsUiState(
                    statusMessage = result.exceptionOrNull()?.message ?: "Cloud upload failed.",
                    isError = true
                )
            }
            runSyncDiagnostics()
        }
    }

    fun archiveHistoryToR2() {
        viewModelScope.launch(Dispatchers.IO) {
            _settingsState.value = SettingsUiState(isBusy = true, statusMessage = "Preparing R2 archive…")
            val result = repository.archiveHistoryToR2 { label ->
                _settingsState.value = SettingsUiState(isBusy = true, statusMessage = label)
            }
            _settingsState.value = if (result.isSuccess) {
                val (count, bytes) = result.getOrDefault(0 to 0L)
                val mb = String.format(java.util.Locale.US, "%.2f", bytes / (1024.0 * 1024.0))
                SettingsUiState(statusMessage = "Archived $count msgs to Cloudflare R2 ($mb MB · 1 Firestore write)!")
            } else {
                SettingsUiState(
                    statusMessage = result.exceptionOrNull()?.message ?: "R2 archive failed.",
                    isError = true
                )
            }
            runSyncDiagnostics()
        }
    }

    fun restoreHistoryFromR2() {
        viewModelScope.launch(Dispatchers.IO) {
            _settingsState.value = SettingsUiState(isBusy = true, statusMessage = "Checking R2 archive…")
            val result = repository.restoreHistoryFromR2(allowMissing = false) { label ->
                _settingsState.value = SettingsUiState(isBusy = true, statusMessage = label)
            }
            _settingsState.value = if (result.isSuccess) {
                SettingsUiState(statusMessage = "Restored ${result.getOrDefault(0)} encrypted message(s) from Cloudflare R2!")
            } else {
                SettingsUiState(
                    statusMessage = result.exceptionOrNull()?.message ?: "R2 restore failed.",
                    isError = true
                )
            }
            runSyncDiagnostics()
        }
    }

    fun showLinkedError(message: String) {
        _linkedStatusIsError.value = true
        _linkedStatusMessage.value = message
    }

    fun approveQrLink(qrPayload: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _isLinkingBrowser.value = true
            _linkedStatusIsError.value = false
            _linkedStatusMessage.value = "Linking PC / Web browser…"
            val res = repository.approveQrLink(qrPayload)
            _isLinkingBrowser.value = false
            if (res.isSuccess) {
                _linkedStatusIsError.value = false
                _linkedStatusMessage.value = "Browser linked! Syncing all messages automatically."
            } else {
                _linkedStatusIsError.value = true
                _linkedStatusMessage.value = res.exceptionOrNull()?.message ?: "Failed to link browser."
            }
        }
    }

    fun cleanOldWebDevices() {
        viewModelScope.launch {
            val result = repository.cleanOldWebDevices()
            if (result.isSuccess) {
                val removed = result.getOrDefault(0)
                _settingsState.value = SettingsUiState(
                    statusMessage = "Cleared $removed old Web device(s). Open your browser once to re-link it."
                )
            } else {
                _settingsState.value = SettingsUiState(
                    statusMessage = result.exceptionOrNull()?.message ?: "Failed to clean old Web devices.",
                    isError = true
                )
            }
            runSyncDiagnostics()
        }
    }

    /**
     * Only exposes decrypted PagingData while the app is unlocked.
     * Whenever the app locks, lockEpoch increments and flatMapLatest swaps to emptyFlow(),
     * dropping all decrypted message objects from memory immediately.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val pagedMessages: Flow<PagingData<ChatMessage>> =
        combine(currentUid, isLocked, lockManager.lockEpoch) { uid, locked, _ ->
            !uid.isNullOrBlank() && !locked
        }.flatMapLatest { unlocked ->
            if (unlocked) {
                repository.pagedMessages().cachedIn(viewModelScope)
            } else {
                emptyFlow()
            }
        }

    init {
        if (repository.isLoggedIn()) {
            viewModelScope.launch {
                repository.publishDeviceProfileAndStartSync()
            }
        }
        viewModelScope.launch {
            repository.lastSendError.collect { err ->
                if (!err.isNullOrBlank()) {
                    _chatState.value = _chatState.value.copy(bannerError = err)
                }
            }
        }
        viewModelScope.launch {
            repository.quotaSnapshot.collect { q ->
                if (q.isWarning) {
                    _chatState.value = _chatState.value.copy(
                        bannerError = "Firestore free quota ≥70%: ${q.summaryLine}"
                    )
                }
            }
        }
        viewModelScope.launch {
            isLocked.collect { locked ->
                if (locked) {
                    repository.clearDecryptedMemoryCache()
                    _chatState.value = ChatUiState()
                    voiceRecorder.cancel()
                    recordingTimerJob?.cancel()
                } else if (repository.isLoggedIn()) {
                    repository.markIncomingSeen()
                }
            }
        }
    }

    fun signIn(email: String, password: String) {
        if (email.isBlank() || password.isBlank()) {
            _loginState.value = LoginUiState(error = "Enter both email and password.")
            return
        }
        viewModelScope.launch {
            _loginState.value = LoginUiState(isLoading = true, error = null)
            val result = repository.signIn(email, password)
            if (result.isSuccess) {
                _loginState.value = LoginUiState(isLoading = false, error = null)
                // Apply lock if fingerprint or PIN is enabled.
                lockManager.lockIfEnabled()
            } else {
                _loginState.value = LoginUiState(
                    isLoading = false,
                    error = result.exceptionOrNull()?.message ?: "Sign in failed."
                )
            }
        }
    }

    fun onUnlocked() {
        lockManager.unlock()
        checkPendingImport()
        viewModelScope.launch {
            repository.refreshNetworkState()
            repository.expireAndRetryPending()
            repository.markIncomingSeen()
        }
    }

    fun verifyPinAndUnlock(pin: String): Boolean {
        val valid = securityPreferences.verifyPin(pin)
        if (valid) onUnlocked()
        return valid
    }

    fun openSettings() {
        _settingsState.value = SettingsUiState()
        _isSettingsOpen.value = true
    }

    fun closeSettings() {
        _isSettingsOpen.value = false
    }

    fun updateProfilePhotoBytes(jpegBytes: ByteArray) {
        viewModelScope.launch(Dispatchers.IO) {
            _settingsState.value = SettingsUiState(isBusy = true, statusMessage = "Updating profile photo…")
            val result = repository.updateMyProfilePhotoBytes(jpegBytes)
            _settingsState.value = if (result.isSuccess) {
                SettingsUiState(statusMessage = "Profile photo updated!")
            } else {
                SettingsUiState(statusMessage = result.exceptionOrNull()?.message ?: "Failed to update photo.", isError = true)
            }
        }
    }

    fun updateProfilePhoto(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            _settingsState.value = SettingsUiState(isBusy = true, statusMessage = "Updating profile photo…")
            val result = repository.updateMyProfilePhoto(uri)
            _settingsState.value = if (result.isSuccess) {
                SettingsUiState(statusMessage = "Profile photo updated!")
            } else {
                SettingsUiState(statusMessage = result.exceptionOrNull()?.message ?: "Failed to update photo.", isError = true)
            }
        }
    }

    fun removeProfilePhoto() {
        viewModelScope.launch(Dispatchers.IO) {
            _settingsState.value = SettingsUiState(isBusy = true, statusMessage = "Removing photo…")
            val result = repository.removeMyProfilePhoto()
            _settingsState.value = if (result.isSuccess) {
                SettingsUiState(statusMessage = "Profile photo removed.")
            } else {
                SettingsUiState(statusMessage = result.exceptionOrNull()?.message ?: "Failed to remove photo.", isError = true)
            }
        }
    }

    fun updateDisplayName(name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _settingsState.value = SettingsUiState(isBusy = true, statusMessage = "Saving name…")
            val result = repository.updateMyDisplayName(name)
            _settingsState.value = if (result.isSuccess) {
                SettingsUiState(statusMessage = "Name updated!")
            } else {
                SettingsUiState(statusMessage = result.exceptionOrNull()?.message ?: "Failed to update name.", isError = true)
            }
        }
    }

    fun changeEmail(currentPassword: String, newEmail: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _settingsState.value = SettingsUiState(isBusy = true, statusMessage = "Updating email…")
            val result = repository.changeEmail(currentPassword, newEmail)
            _settingsState.value = if (result.isSuccess) {
                SettingsUiState(statusMessage = result.getOrThrow())
            } else {
                SettingsUiState(statusMessage = result.exceptionOrNull()?.message ?: "Email update failed.", isError = true)
            }
        }
    }

    fun changePassword(currentPassword: String, newPassword: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _settingsState.value = SettingsUiState(isBusy = true, statusMessage = "Changing password…")
            val result = repository.changePassword(currentPassword, newPassword)
            _settingsState.value = if (result.isSuccess) {
                SettingsUiState(statusMessage = result.getOrThrow())
            } else {
                SettingsUiState(statusMessage = result.exceptionOrNull()?.message ?: "Password change failed.", isError = true)
            }
        }
    }

    fun toggleFingerprint(enabled: Boolean) {
        securityPreferences.setFingerprintEnabled(enabled)
        if (!securityPreferences.current.isAnyLockEnabled) lockManager.unlock()
        _settingsState.value = SettingsUiState(
            statusMessage = if (enabled) "Fingerprint lock enabled." else "Fingerprint lock turned off."
        )
    }

    fun togglePin(enabled: Boolean) {
        securityPreferences.setPinEnabled(enabled)
        if (!securityPreferences.current.isAnyLockEnabled) lockManager.unlock()
        _settingsState.value = SettingsUiState(
            statusMessage = if (enabled) "App PIN lock enabled." else "App PIN lock turned off."
        )
    }

    fun savePin(pin: String) {
        runCatching { securityPreferences.saveNewPin(pin) }
            .onSuccess {
                _settingsState.value = SettingsUiState(
                    statusMessage = "PIN saved! Keypad numbers shuffle randomly on every lock."
                )
            }
            .onFailure {
                _settingsState.value = SettingsUiState(
                    statusMessage = it.message ?: "Could not save PIN.",
                    isError = true
                )
            }
    }

    fun removePin() {
        securityPreferences.clearPin()
        if (!securityPreferences.current.isAnyLockEnabled) lockManager.unlock()
        _settingsState.value = SettingsUiState(statusMessage = "App PIN removed.")
    }

    fun exportBackupToUri(targetUri: Uri, passphrase: String, includeMedia: Boolean) {
        viewModelScope.launch {
            _settingsState.value = SettingsUiState(isBusy = true, statusMessage = "Preparing encrypted backup…")
            val result = backupManager.exportEncryptedBackup(
                targetUri = targetUri,
                passphrase = passphrase,
                includeMedia = includeMedia,
                onProgress = { msg ->
                    _settingsState.value = SettingsUiState(isBusy = true, statusMessage = msg)
                }
            )
            _settingsState.value = if (result.isSuccess) {
                val info = result.getOrThrow()
                SettingsUiState(
                    statusMessage = "Encrypted backup saved (${info.messageCount} messages, ${info.mediaCount} media files)."
                )
            } else {
                SettingsUiState(
                    statusMessage = result.exceptionOrNull()?.message ?: "Backup failed.",
                    isError = true
                )
            }
        }
    }

    fun enableAutoBackup(folderUri: String, passphrase: String) {
        runCatching {
            securityPreferences.saveAutoBackupConfig(folderUri, passphrase)
            com.veylco.chatmate.service.AutoBackupWorker.schedule(appContext)
        }.onSuccess {
            _settingsState.value = SettingsUiState(statusMessage = "Auto daily backup enabled!")
        }.onFailure { err ->
            _settingsState.value = SettingsUiState(statusMessage = err.message ?: "Failed to enable auto backup.", isError = true)
        }
    }

    fun disableAutoBackup() {
        securityPreferences.disableAutoBackup()
        com.veylco.chatmate.service.AutoBackupWorker.cancel(appContext)
        _settingsState.value = SettingsUiState(statusMessage = "Auto daily backup turned off.")
    }

    fun restoreBackupFromUri(sourceUri: Uri, passphrase: String) {
        viewModelScope.launch {
            _settingsState.value = SettingsUiState(isBusy = true, statusMessage = "Reading encrypted backup…")
            val result = backupManager.restoreEncryptedBackup(
                sourceUri = sourceUri,
                passphrase = passphrase,
                onProgress = { msg ->
                    _settingsState.value = SettingsUiState(isBusy = true, statusMessage = msg)
                }
            )
            _settingsState.value = if (result.isSuccess) {
                val info = result.getOrThrow()
                SettingsUiState(
                    statusMessage = "Restored ${info.restoredMessages} messages & ${info.restoredMedia} media files!"
                )
            } else {
                SettingsUiState(
                    statusMessage = result.exceptionOrNull()?.message ?: "Restore failed.",
                    isError = true
                )
            }
        }
    }

    fun dismissSettingsStatus() {
        _settingsState.value = _settingsState.value.copy(statusMessage = null, isError = false)
    }

    fun checkPendingImport() {
        val pending = instagramImporter.hasPendingBundle()
        _chatState.value = _chatState.value.copy(hasPendingImport = pending)
    }

    fun startInstagramImport() {
        if (_chatState.value.isImporting) return
        if (!instagramImporter.hasPendingBundle()) {
            _chatState.value = _chatState.value.copy(
                hasPendingImport = false,
                bannerError = "No Instagram import bundle found on device."
            )
            return
        }
        viewModelScope.launch {
            _chatState.value = _chatState.value.copy(
                isImporting = true,
                importDone = 0,
                importTotal = 0,
                importStatus = "Preparing import…",
                bannerError = null
            )
            val result = instagramImporter.importPendingBundle { done, total ->
                _chatState.value = _chatState.value.copy(
                    importDone = done,
                    importTotal = total,
                    importStatus = "Encrypting & importing $done / $total"
                )
            }
            if (result.isSuccess) {
                val info = result.getOrThrow()
                _chatState.value = _chatState.value.copy(
                    isImporting = false,
                    hasPendingImport = false,
                    importStatus = "Imported ${info.importedCount} messages & ${info.mediaEncryptedCount} media files!"
                )
            } else {
                _chatState.value = _chatState.value.copy(
                    isImporting = false,
                    bannerError = result.exceptionOrNull()?.message ?: "Import failed.",
                    importStatus = null
                )
            }
        }
    }

    fun dismissImportStatus() {
        _chatState.value = _chatState.value.copy(importStatus = null)
    }

    fun signOut() {
        _isSettingsOpen.value = false
        repository.signOut()
        lockManager.lockIfEnabled()
        _loginState.value = LoginUiState()
        _chatState.value = ChatUiState()
    }

    fun onDraftChanged(text: String) {
        _chatState.value = _chatState.value.copy(draft = text, bannerError = null)
        typingStopJob?.cancel()
        if (text.isNotBlank()) {
            val now = System.currentTimeMillis()
            if (!isTypingActive || (now - lastTypingSentAtMs) > 8_000L) {
                isTypingActive = true
                lastTypingSentAtMs = now
                repository.setTyping(true)
            }
            typingStopJob = viewModelScope.launch {
                delay(7_000L)
                isTypingActive = false
            }
        } else if (isTypingActive) {
            isTypingActive = false
        }
    }

    fun startReply(message: ChatMessage, partnerName: String) {
        if (message.isDeleted) return
        val preview = when (message.type) {
            MessageType.PHOTO -> "Photo"
            MessageType.VIDEO -> "Video"
            MessageType.VOICE -> "Voice message"
            MessageType.FILE -> message.fileName ?: "File"
            MessageType.TEXT -> message.text.take(120)
        }
        val senderName = if (message.isMine) {
            myProfile.value.displayName.ifBlank { "You" }
        } else {
            partnerName
        }
        _chatState.value = _chatState.value.copy(
            replyingTo = ReplyReference(
                id = message.id,
                senderUid = message.senderUid,
                senderName = senderName,
                preview = preview,
                type = message.type
            )
        )
    }

    fun cancelReply() {
        _chatState.value = _chatState.value.copy(replyingTo = null)
    }

    fun sendText() {
        val text = _chatState.value.draft
        if (text.isBlank()) return
        val replyRef = _chatState.value.replyingTo
        typingStopJob?.cancel()
        isTypingActive = false
        _chatState.value = _chatState.value.copy(draft = "", replyingTo = null)
        // Don't write typing:false on send — receiver clears typing automatically when message arrives (saves 50% writes!)
        viewModelScope.launch(Dispatchers.IO) {
            repository.sendTextMessage(text, replyRef)
        }
    }

    fun sendImageUri(uri: Uri) {
        val replyRef = _chatState.value.replyingTo
        _chatState.value = _chatState.value.copy(replyingTo = null)
        viewModelScope.launch(Dispatchers.IO) {
            _chatState.value = _chatState.value.copy(isUploadingLocal = true, bannerError = null)
            val prepared = MediaProcessor.prepareImage(appContext, uri)
            if (prepared.isSuccess) {
                repository.sendMediaMessage(MessageType.PHOTO, prepared.getOrThrow(), replyRef)
            } else {
                showError(prepared.exceptionOrNull()?.message ?: "Could not process image.")
            }
            _chatState.value = _chatState.value.copy(isUploadingLocal = false)
        }
    }

    fun sendVideoUri(uri: Uri) {
        val replyRef = _chatState.value.replyingTo
        _chatState.value = _chatState.value.copy(replyingTo = null)
        viewModelScope.launch(Dispatchers.IO) {
            _chatState.value = _chatState.value.copy(isUploadingLocal = true, bannerError = null)
            val prepared = MediaProcessor.prepareVideo(appContext, uri)
            if (prepared.isSuccess) {
                repository.sendMediaMessage(MessageType.VIDEO, prepared.getOrThrow(), replyRef)
            } else {
                showError(prepared.exceptionOrNull()?.message ?: "Could not process video.")
            }
            _chatState.value = _chatState.value.copy(isUploadingLocal = false)
        }
    }

    fun sendFileUri(uri: Uri) {
        val replyRef = _chatState.value.replyingTo
        _chatState.value = _chatState.value.copy(replyingTo = null)
        viewModelScope.launch(Dispatchers.IO) {
            _chatState.value = _chatState.value.copy(isUploadingLocal = true, bannerError = null)
            val prepared = MediaProcessor.prepareFile(appContext, uri)
            if (prepared.isSuccess) {
                repository.sendMediaMessage(MessageType.FILE, prepared.getOrThrow(), replyRef)
            } else {
                showError(prepared.exceptionOrNull()?.message ?: "Could not attach file.")
            }
            _chatState.value = _chatState.value.copy(isUploadingLocal = false)
        }
    }

    fun startVoiceRecording() {
        val result = voiceRecorder.start()
        if (result.isFailure) {
            showError(result.exceptionOrNull()?.message ?: "Microphone unavailable.")
            return
        }
        _chatState.value = _chatState.value.copy(isRecording = true, recordingSeconds = 0, bannerError = null)
        recordingTimerJob?.cancel()
        recordingTimerJob = viewModelScope.launch {
            var sec = 0
            while (_chatState.value.isRecording) {
                delay(1000)
                sec++
                _chatState.value = _chatState.value.copy(recordingSeconds = sec)
                if (sec >= com.veylco.chatmate.media.VoiceRecorder.MAX_VOICE_DURATION_SEC) {
                    stopAndSendVoiceRecording()
                    break
                }
            }
        }
    }

    fun stopAndSendVoiceRecording() {
        val replyRef = _chatState.value.replyingTo
        recordingTimerJob?.cancel()
        _chatState.value = _chatState.value.copy(isRecording = false, recordingSeconds = 0, replyingTo = null)
        viewModelScope.launch(Dispatchers.IO) {
            val prepared = voiceRecorder.stop()
            if (prepared.isSuccess) {
                repository.sendMediaMessage(MessageType.VOICE, prepared.getOrThrow(), replyRef)
            } else {
                showError(prepared.exceptionOrNull()?.message ?: "Recording failed.")
            }
        }
    }

    fun cancelVoiceRecording() {
        recordingTimerJob?.cancel()
        voiceRecorder.cancel()
        _chatState.value = _chatState.value.copy(isRecording = false, recordingSeconds = 0)
    }

    fun retryMessage(messageId: String) {
        viewModelScope.launch {
            repository.retryMessage(messageId)
        }
    }

    fun deleteMessageForBoth(messageId: String) {
        viewModelScope.launch {
            repository.deleteForBoth(messageId)
        }
    }

    fun openMediaViewer(message: ChatMessage) {
        viewModelScope.launch(Dispatchers.IO) {
            val file = repository.decryptMediaForViewing(message)
            if (file == null) {
                showError("Media file is not available locally.")
            } else {
                _chatState.value = _chatState.value.copy(viewerMessage = message, viewerFile = file)
            }
        }
    }

    fun closeMediaViewer() {
        _chatState.value = _chatState.value.copy(viewerMessage = null, viewerFile = null)
    }

    fun decryptVoiceFile(message: ChatMessage): File? = repository.decryptMediaForViewing(message)

    fun showSafetyCode() {
        val cached = repository.getSafetyCode()
        _chatState.value = _chatState.value.copy(
            safetyCodeDialogVisible = true,
            safetyCode = cached
        )
        if (cached == null) {
            viewModelScope.launch(Dispatchers.IO) {
                repository.refreshDevicesForSafetyCode()
                val updated = repository.getSafetyCode()
                if (updated != null) {
                    _chatState.value = _chatState.value.copy(safetyCode = updated)
                }
            }
        }
    }

    fun dismissSafetyCode() {
        _chatState.value = _chatState.value.copy(safetyCodeDialogVisible = false)
    }

    fun clearBannerError() {
        repository.clearLastSendError()
        _chatState.value = _chatState.value.copy(bannerError = null)
    }

    fun showError(message: String) {
        _chatState.value = _chatState.value.copy(bannerError = message)
    }

    fun markSeenNow() {
        if (!isLocked.value) {
            viewModelScope.launch { repository.markIncomingSeen() }
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceRecorder.cancel()
        recordingTimerJob?.cancel()
    }

    class Factory(
        private val context: Context,
        private val repository: ChatRepository,
        private val lockManager: AppLockManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(context.applicationContext, repository, lockManager) as T
        }
    }
}
