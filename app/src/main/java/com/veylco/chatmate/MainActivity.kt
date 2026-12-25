package com.veylco.chatmate

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.veylco.chatmate.ui.theme.ChatMateColors
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import androidx.paging.compose.collectAsLazyPagingItems
import com.veylco.chatmate.config.AppConfig
import com.veylco.chatmate.security.BiometricAuthHelper
import com.veylco.chatmate.service.NotificationHelper
import com.veylco.chatmate.ui.MainViewModel
import com.veylco.chatmate.ui.screens.ChatScreen
import com.veylco.chatmate.ui.screens.LockScreen
import com.veylco.chatmate.ui.screens.LoginScreen
import com.veylco.chatmate.ui.screens.ProfilePhotoCropDialog
import com.veylco.chatmate.ui.screens.SettingsScreen
import com.veylco.chatmate.ui.theme.ChatMateTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : FragmentActivity() {

    private val app: ChatMateApp
        get() = application as ChatMateApp

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory(applicationContext, app.repository, app.lockManager)
    }

    private var lockErrorMessage by mutableStateOf<String?>(null)
    private var pendingCameraUri: Uri? = null
    private var pendingCropPhotoUri by mutableStateOf<Uri?>(null)
    private var pendingBackupPassphrase: String? = null
    private var pendingBackupIncludeMedia: Boolean = true
    private var pendingRestorePassphrase: String? = null

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            app.lockManager.clearExternalFlowFlag()
        }

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            app.lockManager.clearExternalFlowFlag()
            if (granted) launchCameraInternal()
            else viewModel.showError("Camera permission is required to take photos.")
        }

    private val micPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            app.lockManager.clearExternalFlowFlag()
            if (granted) viewModel.startVoiceRecording()
            else viewModel.showError("Microphone permission is required for voice messages.")
        }

    private val takePictureLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
            app.lockManager.clearExternalFlowFlag()
            val uri = pendingCameraUri
            pendingCameraUri = null
            if (saved && uri != null) {
                viewModel.sendImageUri(uri)
            }
        }

    private val pickMediaLauncher =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            app.lockManager.clearExternalFlowFlag()
            if (uri == null) return@registerForActivityResult
            val mime = contentResolver.getType(uri).orEmpty()
            if (mime.startsWith("video/")) {
                viewModel.sendVideoUri(uri)
            } else {
                viewModel.sendImageUri(uri)
            }
        }

    private val pickDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            app.lockManager.clearExternalFlowFlag()
            if (uri != null) {
                viewModel.sendFileUri(uri)
            }
        }

    private val pickProfilePhotoLauncher =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            app.lockManager.clearExternalFlowFlag()
            if (uri != null) {
                pendingCropPhotoUri = uri
            }
        }

    private val createBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            app.lockManager.clearExternalFlowFlag()
            val pass = pendingBackupPassphrase
            val includeMedia = pendingBackupIncludeMedia
            pendingBackupPassphrase = null
            if (uri != null && !pass.isNullOrBlank()) {
                viewModel.exportBackupToUri(uri, pass, includeMedia)
            }
        }

    private val restoreBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            app.lockManager.clearExternalFlowFlag()
            val pass = pendingRestorePassphrase
            pendingRestorePassphrase = null
            if (uri != null && !pass.isNullOrBlank()) {
                viewModel.restoreBackupFromUri(uri, pass)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Block screenshots, screen recordings, and recent-apps preview thumbnails.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        enableEdgeToEdge()

        if (intent?.getBooleanExtra(NotificationHelper.EXTRA_REQUIRE_LOCK, false) == true) {
            app.lockManager.lockIfEnabled()
        }

        requestNotificationPermissionIfNeeded()

        setContent {
            ChatMateTheme {
                val uid by viewModel.currentUid.collectAsState()
                val isLocked by viewModel.isLocked.collectAsState()
                val lockEpoch by viewModel.lockEpoch.collectAsState()
                val isSettingsOpen by viewModel.isSettingsOpen.collectAsState()
                val securitySettings by viewModel.securitySettings.collectAsState()
                val settingsState by viewModel.settingsState.collectAsState()
                val syncDiagnostics by viewModel.syncDiagnostics.collectAsState()
                val checkingDiagnostics by viewModel.checkingDiagnostics.collectAsState()
                val historySyncEnabled by viewModel.historySyncEnabled.collectAsState()
                val myProfile by viewModel.myProfile.collectAsState()
                val loginState by viewModel.loginState.collectAsState()
                val chatState by viewModel.chatState.collectAsState()
                val partnerPresence by viewModel.partnerPresence.collectAsState()
                val isOnline by viewModel.isOnline.collectAsState()
                val availableUpdate by app.updateManager.availableUpdate.collectAsState()
                val pagedMessages = viewModel.pagedMessages.collectAsLazyPagingItems()

                when {
                    uid.isNullOrBlank() -> {
                        LoginScreen(
                            uiState = loginState,
                            isFirebaseConfigured = app.repository.isFirebaseInitialized,
                            onLoginClick = { email, password ->
                                viewModel.signIn(email, password)
                            }
                        )
                    }

                    isLocked && securitySettings.isAnyLockEnabled -> {
                        LockScreen(
                            lockEpoch = lockEpoch,
                            fingerprintEnabled = securitySettings.fingerprintEnabled,
                            pinEnabled = securitySettings.pinEnabled && securitySettings.hasPinSet,
                            pinLength = securitySettings.pinLength,
                            errorMessage = lockErrorMessage,
                            onRequestFingerprint = { triggerBiometricUnlock() },
                            onSubmitPin = { pin -> viewModel.verifyPinAndUnlock(pin) }
                        )
                    }

                    isSettingsOpen -> {
                        SettingsScreen(
                            myProfile = myProfile,
                            securitySettings = securitySettings,
                            uiState = settingsState,
                            syncDiagnostics = syncDiagnostics,
                            checkingDiagnostics = checkingDiagnostics,
                            onRunDiagnostics = viewModel::runSyncDiagnostics,
                            onCleanOldDevices = viewModel::cleanOldWebDevices,
                            historySyncEnabled = historySyncEnabled,
                            onEnableHistorySync = viewModel::enableHistorySync,
                            onDisableHistorySync = viewModel::disableHistorySync,
                            onUploadLocalHistory = viewModel::uploadLocalHistoryToCloud,
                            onArchiveToR2 = viewModel::archiveHistoryToR2,
                            onRestoreFromR2 = viewModel::restoreHistoryFromR2,
                            onBack = viewModel::closeSettings,
                            onPickProfilePhoto = ::onProfilePhotoRequested,
                            onRemoveProfilePhoto = viewModel::removeProfilePhoto,
                            onUpdateDisplayName = viewModel::updateDisplayName,
                            onChangeEmail = viewModel::changeEmail,
                            onChangePassword = viewModel::changePassword,
                            onToggleFingerprint = viewModel::toggleFingerprint,
                            onTogglePin = viewModel::togglePin,
                            onSavePin = viewModel::savePin,
                            onRemovePin = viewModel::removePin,
                            onOpenSafetyCode = {
                                viewModel.closeSettings()
                                viewModel.showSafetyCode()
                            },
                            onRequestBackup = ::onBackupRequested,
                            onRequestRestore = ::onRestoreRequested,
                            hasPendingImport = chatState.hasPendingImport,
                            onImportInstagram = {
                                viewModel.closeSettings()
                                viewModel.startInstagramImport()
                            },
                            onDismissStatus = viewModel::dismissSettingsStatus,
                            onSignOut = viewModel::signOut
                        )

                        pendingCropPhotoUri?.let { cropUri ->
                            ProfilePhotoCropDialog(
                                imageUri = cropUri,
                                onDismiss = { pendingCropPhotoUri = null },
                                onConfirmCropped = { jpegBytes ->
                                    pendingCropPhotoUri = null
                                    viewModel.updateProfilePhotoBytes(jpegBytes)
                                }
                            )
                        }
                    }

                    else -> {
                        ChatScreen(
                            partnerName = partnerPresence.displayName ?: AppConfig.partnerNameFor(uid.orEmpty()),
                            messages = pagedMessages,
                            uiState = chatState,
                            partnerPresence = partnerPresence,
                            isOnline = isOnline,
                            onDraftChanged = viewModel::onDraftChanged,
                            onSendText = viewModel::sendText,
                            onCameraClick = ::onCameraRequested,
                            onGalleryClick = ::onGalleryRequested,
                            onAttachClick = ::onAttachRequested,
                            onStartRecording = ::onVoiceRecordRequested,
                            onStopAndSendRecording = viewModel::stopAndSendVoiceRecording,
                            onCancelRecording = viewModel::cancelVoiceRecording,
                            onDismissSafetyCode = viewModel::dismissSafetyCode,
                            onOpenSettingsClick = viewModel::openSettings,
                            onMessageMediaClick = viewModel::openMediaViewer,
                            onDismissMediaViewer = viewModel::closeMediaViewer,
                            onDecryptVoiceFile = viewModel::decryptVoiceFile,
                            onRetryMessage = viewModel::retryMessage,
                            onReplyToMessage = { msg ->
                                val pName = partnerPresence.displayName ?: AppConfig.partnerNameFor(uid.orEmpty())
                                viewModel.startReply(msg, pName)
                            },
                            onCancelReply = viewModel::cancelReply,
                            onDeleteForBoth = viewModel::deleteMessageForBoth,
                            onDismissBannerError = viewModel::clearBannerError,
                            onImportInstagramClick = viewModel::startInstagramImport,
                            onDismissImportStatus = viewModel::dismissImportStatus,
                            onChatVisible = {
                                viewModel.checkPendingImport()
                                viewModel.markSeenNow()
                            }
                        )
                    }
                }

                // Remote App Update Dialog (driven by Firestore appConfig/update)
                availableUpdate?.let { update ->
                    AlertDialog(
                        onDismissRequest = {
                            if (!update.forceUpdate) app.updateManager.dismissCurrentUpdate()
                        },
                        containerColor = ChatMateColors.Surface,
                        title = {
                            Text(
                                "Update available (v${update.latestVersionName})",
                                color = ChatMateColors.TextPrimary
                            )
                        },
                        text = {
                            Text(
                                update.releaseNotes,
                                color = ChatMateColors.TextSecondary
                            )
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    app.updateManager.startUpdateDownload(this@MainActivity, update)
                                    if (!update.forceUpdate) {
                                        app.updateManager.dismissCurrentUpdate()
                                    }
                                }
                            ) {
                                Text("Update now", color = ChatMateColors.AccentBright)
                            }
                        },
                        dismissButton = {
                            if (!update.forceUpdate) {
                                TextButton(onClick = { app.updateManager.dismissCurrentUpdate() }) {
                                    Text("Later", color = Color.Gray)
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(NotificationHelper.EXTRA_REQUIRE_LOCK, false)) {
            app.lockManager.lockIfEnabled()
        }
    }

    private fun triggerBiometricUnlock() {
        if (!BiometricAuthHelper.canAuthenticate(this)) {
            lockErrorMessage = "Set up a fingerprint or screen lock PIN on this device to unlock ChatMate."
            return
        }
        lockErrorMessage = null
        BiometricAuthHelper.showPrompt(
            activity = this,
            title = getString(R.string.lock_prompt_title),
            subtitle = getString(R.string.lock_prompt_subtitle),
            onSuccess = {
                lockErrorMessage = null
                viewModel.onUnlocked()
            },
            onError = { msg ->
                lockErrorMessage = msg
            }
        )
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                app.lockManager.markLaunchingExternalFlow()
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun onCameraRequested() {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            launchCameraInternal()
        } else {
            app.lockManager.markLaunchingExternalFlow()
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun launchCameraInternal() {
        val file = app.mediaStore.createTempCameraFile("photo", "jpg")
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
        pendingCameraUri = uri
        app.lockManager.markLaunchingExternalFlow()
        takePictureLauncher.launch(uri)
    }

    private fun onGalleryRequested() {
        app.lockManager.markLaunchingExternalFlow()
        pickMediaLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
        )
    }

    private fun onAttachRequested() {
        app.lockManager.markLaunchingExternalFlow()
        pickDocumentLauncher.launch(arrayOf("*/*"))
    }

    private fun onProfilePhotoRequested() {
        app.lockManager.markLaunchingExternalFlow()
        pickProfilePhotoLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    private fun onBackupRequested(passphrase: String, includeMedia: Boolean) {
        pendingBackupPassphrase = passphrase
        pendingBackupIncludeMedia = includeMedia
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        app.lockManager.markLaunchingExternalFlow()
        createBackupLauncher.launch("ChatMate-Backup-$stamp.cmbak")
    }

    private fun onRestoreRequested(passphrase: String) {
        pendingRestorePassphrase = passphrase
        app.lockManager.markLaunchingExternalFlow()
        restoreBackupLauncher.launch(arrayOf("*/*"))
    }

    private fun onVoiceRecordRequested() {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.startVoiceRecording()
        } else {
            app.lockManager.markLaunchingExternalFlow()
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}
