package com.veylco.chatmate.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.veylco.chatmate.data.ChatRepository
import com.veylco.chatmate.data.PartnerPresence
import com.veylco.chatmate.data.model.ChatMessage
import com.veylco.chatmate.data.model.MessageType
import com.veylco.chatmate.media.MediaProcessor
import com.veylco.chatmate.media.VoiceRecorder
import com.veylco.chatmate.security.AppLockManager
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
    val viewerFile: File? = null
)

class MainViewModel(
    private val appContext: Context,
    val repository: ChatRepository,
    val lockManager: AppLockManager
) : ViewModel() {

    private val voiceRecorder = VoiceRecorder(appContext)
    private var recordingTimerJob: Job? = null
    private var typingStopJob: Job? = null

    val currentUid: StateFlow<String?> = repository.currentUid
    val isLocked: StateFlow<Boolean> = lockManager.isLocked
    val isOnline: StateFlow<Boolean> = repository.isOnline
    val partnerPresence: StateFlow<PartnerPresence> = repository.partnerPresence

    private val _loginState = MutableStateFlow(LoginUiState())
    val loginState: StateFlow<LoginUiState> = _loginState.asStateFlow()

    private val _chatState = MutableStateFlow(ChatUiState())
    val chatState: StateFlow<ChatUiState> = _chatState.asStateFlow()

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
            isLocked.collect { locked ->
                if (locked) {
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
                // Require fingerprint unlock immediately after signing in.
                lockManager.lock()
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
        viewModelScope.launch {
            repository.refreshNetworkState()
            repository.expireAndRetryPending()
            repository.markIncomingSeen()
        }
    }

    fun signOut() {
        repository.signOut()
        lockManager.lock()
        _loginState.value = LoginUiState()
        _chatState.value = ChatUiState()
    }

    fun onDraftChanged(text: String) {
        _chatState.value = _chatState.value.copy(draft = text, bannerError = null)
        typingStopJob?.cancel()
        if (text.isNotBlank()) {
            repository.setPresence(online = true, typing = true)
            typingStopJob = viewModelScope.launch {
                delay(2500)
                repository.setPresence(online = true, typing = false)
            }
        } else {
            repository.setPresence(online = true, typing = false)
        }
    }

    fun sendText() {
        val text = _chatState.value.draft
        if (text.isBlank()) return
        _chatState.value = _chatState.value.copy(draft = "")
        repository.setPresence(online = true, typing = false)
        viewModelScope.launch {
            repository.sendTextMessage(text)
        }
    }

    fun sendImageUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            _chatState.value = _chatState.value.copy(isUploadingLocal = true, bannerError = null)
            val prepared = MediaProcessor.prepareImage(appContext, uri)
            if (prepared.isSuccess) {
                repository.sendMediaMessage(MessageType.PHOTO, prepared.getOrThrow())
            } else {
                showError(prepared.exceptionOrNull()?.message ?: "Could not process image.")
            }
            _chatState.value = _chatState.value.copy(isUploadingLocal = false)
        }
    }

    fun sendVideoUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            _chatState.value = _chatState.value.copy(isUploadingLocal = true, bannerError = null)
            val prepared = MediaProcessor.prepareVideo(appContext, uri)
            if (prepared.isSuccess) {
                repository.sendMediaMessage(MessageType.VIDEO, prepared.getOrThrow())
            } else {
                showError(prepared.exceptionOrNull()?.message ?: "Could not process video.")
            }
            _chatState.value = _chatState.value.copy(isUploadingLocal = false)
        }
    }

    fun sendFileUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            _chatState.value = _chatState.value.copy(isUploadingLocal = true, bannerError = null)
            val prepared = MediaProcessor.prepareFile(appContext, uri)
            if (prepared.isSuccess) {
                repository.sendMediaMessage(MessageType.FILE, prepared.getOrThrow())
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
            }
        }
    }

    fun stopAndSendVoiceRecording() {
        recordingTimerJob?.cancel()
        _chatState.value = _chatState.value.copy(isRecording = false, recordingSeconds = 0)
        viewModelScope.launch(Dispatchers.IO) {
            val prepared = voiceRecorder.stop()
            if (prepared.isSuccess) {
                repository.sendMediaMessage(MessageType.VOICE, prepared.getOrThrow())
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
        _chatState.value = _chatState.value.copy(
            safetyCodeDialogVisible = true,
            safetyCode = repository.getSafetyCode()
        )
    }

    fun dismissSafetyCode() {
        _chatState.value = _chatState.value.copy(safetyCodeDialogVisible = false)
    }

    fun clearBannerError() {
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
